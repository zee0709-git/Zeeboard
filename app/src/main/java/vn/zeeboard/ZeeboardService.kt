package vn.zeeboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import android.widget.FrameLayout
import android.widget.Toast
import vn.zeeboard.sticker.StickerImportActivity
import vn.zeeboard.sticker.StickerPanel
import vn.zeeboard.sticker.StickerStore
import vn.zeeboard.ui.SkinTone
import vn.zeeboard.engine.AutoCorrect
import vn.zeeboard.engine.EnglishDict
import vn.zeeboard.engine.EnglishWords
import vn.zeeboard.engine.Syllable
import vn.zeeboard.engine.VietChars
import vn.zeeboard.engine.VietEngine
import vn.zeeboard.engine.Shortcut
import vn.zeeboard.engine.Shortcuts
import vn.zeeboard.engine.PinyinDict
import vn.zeeboard.touch.TouchModel
import vn.zeeboard.ui.ClipPanel
import vn.zeeboard.ui.ClipStore
import vn.zeeboard.ui.EmojiData
import vn.zeeboard.ui.EmojiPanel
import vn.zeeboard.ui.KeyboardView
import vn.zeeboard.ui.Page
import vn.zeeboard.ui.PanelColors

class ZeeboardService : InputMethodService(), KeyboardView.Listener {

    private lateinit var prefs: Prefs
    private lateinit var clips: ClipStore
    private var root: FrameLayout? = null
    private var kv: KeyboardView? = null
    private var panel: View? = null

    private val engine = VietEngine()
    private var touchModel: TouchModel? = null
    private var touchModelKey = ""

    // từ đang gõ
    private val raw = StringBuilder()
    private var shown = ""
    private class Touch(val key: Char, val x: Float, val y: Float, val time: Long)
    private val wordTouches = ArrayList<Touch>()
    private var lastLetter: Touch? = null
    private var pendingCorrection: Touch? = null
    /** từ hiện tại gõ hoàn toàn bằng phím chữ, chưa xoá giữa chừng: mới đủ thông tin để tự sửa */
    private var wordClean = true

    /** lần tự sửa vừa rồi: bấm xoá ngay sau đó là trả lại chữ gốc */
    private class Correction(val original: String, val originalRaw: String, val corrected: String, val tail: String, val cursorAfter: Int, val restore: Boolean = false)
    private var lastCorrection: Correction? = null

    // theo dõi con trỏ để biết người dùng có tự di chuyển không
    private var cursor = -1
    private val expected = ArrayDeque<Int>()

    // trạng thái ô nhập
    private var vietActive = true
    private var password = false
    private var noLearning = false
    private var rawMode = false
    private var autoCapField = true
    /** cờ viết hoa ô nhập yêu cầu (CAP_SENTENCES / CAP_WORDS / CAP_CHARACTERS); 0 = không tự viết hoa */
    private var capFlags = InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    private var shiftManual = false
    private var lastSpaceTime = 0L

    // tìm emoji
    private var searchMode = false
    private val searchRaw = StringBuilder()

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { onClipChanged() }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        // ảnh chọn từ thư viện (Ảnh máy / Google Photos) đã chép xong: mở khung tạo sticker ngay
        StickerImportActivity.onPending = { android.os.Handler(android.os.Looper.getMainLooper()).post { onPendingReady() } }
        clips = ClipStore(prefs.sp)
        Thread {
            Syllable.warmUp()
            if (!EnglishDict.loaded) try { EnglishDict.load(assets.open("en/words.txt")) } catch (_: Exception) {}
        }.start()
        getSystemService(ClipboardManager::class.java)?.addPrimaryClipChangedListener(clipListener)
        prefs.sp.registerOnSharedPreferenceChangeListener(prefListener)
        // chỉ hiện emoji mà font của máy này vẽ được
        val glyph = android.graphics.Paint()
        EmojiData.glyphCheck = { glyph.hasGlyph(it) }
        vn.zeeboard.ui.EmojiCompat.level = prefs.emojiLevel
    }

    override fun onDestroy() {
        StickerImportActivity.onPending = null
        prefs.sp.unregisterOnSharedPreferenceChangeListener(prefListener)
        getSystemService(ClipboardManager::class.java)?.removePrimaryClipChangedListener(clipListener)
        touchModel?.save()
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val r = FrameLayout(this)
        val k = KeyboardView(this)
        k.listener = this
        r.addView(k, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root = r; kv = k
        // khung cũ (emoji, sticker...) thuộc cửa sổ trước khi xoay máy / đổi sáng tối
        panel = null; langPopup = null
        paintedBg = null
        return r
    }

    // ---------------- vào / ra ô nhập ----------------
    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        password = (cls == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
            (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        val email = cls == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)
        val uri = cls == InputType.TYPE_CLASS_TEXT && variation == InputType.TYPE_TEXT_VARIATION_URI
        // ô số, điện thoại, mã PIN, OTP / Smart OTP: bàn phím số lớn
        val otpText = cls == InputType.TYPE_CLASS_TEXT && (info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0 &&
            NumericField.looksNumeric(info.hintText, info.fieldName)
        val phone = cls == InputType.TYPE_CLASS_PHONE
        val pad = cls == InputType.TYPE_CLASS_NUMBER || phone || otpText
        noLearning = password || otpText || (info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
        rawMode = info.inputType == InputType.TYPE_NULL
        // ô "Gõ" của trang Gõ tắt trong app: nhận đúng phím bấm (không bỏ dấu, không gõ tắt)
        val priv = info.privateImeOptions ?: ""
        shortcutsOn = !password && !pad && prefs.language != "zh" && !priv.contains("vn.zeeboard.noShortcuts") && !priv.contains("vn.zeeboard.raw")
        shortcuts = if (shortcutsOn) Shortcuts.parse(prefs.sp.getString("shortcuts", "")) else emptyList()
        vietActive = prefs.language == "vi" && !pad && !password && !email && !priv.contains("vn.zeeboard.raw")
        // tiếng Trung: gõ pinyin, chọn chữ Hán trên thanh công cụ
        zhActive = prefs.language == "zh" && !pad && !password && !email && !uri && !rawMode && !priv.contains("vn.zeeboard.raw")
        if (zhActive) loadZh()
        autoCapField = cls == InputType.TYPE_CLASS_TEXT && !pad && !password && !email && !uri && prefs.language != "zh"
        // chỉ tự viết hoa khi ô nhập yêu cầu (ô chat: có; ô tìm kiếm, ô địa chỉ...: không), giống Gboard
        capFlags = info.inputType and (InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS)
        engine.method = if (prefs.method == "vni") VietEngine.Method.VNI else VietEngine.Method.TELEX
        engine.newToneStyle = prefs.newToneStyle
        // teencode và giữ từ tiếng Anh: có sẵn, luôn bật
        engine.teenZ = true
        keepEnglish = true
        enMem = prefs.words("enWords"); viMem = prefs.words("viWords")
        vn.zeeboard.ui.EmojiCompat.level = prefs.emojiLevel

        resetWord()
        cursor = info.initialSelStart
        expected.clear(); expected.addLast(cursor)
        searchMode = false
        showKeyboard()

        val k = kv ?: return
        k.endResize()
        val numeric = pad || cls == InputType.TYPE_CLASS_DATETIME
        val wasPad = k.options.numpad
        val opts = buildOptions(info)
        opts.numpad = pad; opts.phonePad = phone; opts.numericField = numeric
        k.applyOptions(opts)
        paintWindow(opts.dark, if (pad) opts.theme.padBg else opts.theme.bg)
        val orient = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) "landscape" else "portrait"
        if (touchModel == null || touchModelKey != orient) {
            touchModel?.save()
            touchModel = TouchModel(prefs.sp, orient)
            touchModelKey = orient
        }
        k.touchModel = touchModel
        // app nạp lại đúng ô đó khi đang gõ: giữ trang người dùng đã chọn (vd. đã bấm ABC)
        if (!(restarting && pad && wasPad)) k.setPage(if (pad) Page.NUMPAD else if (numeric) Page.NUMBERS else Page.LETTERS)
        if (!restarting) k.resetShift()
        shiftManual = false
        updateAutoShift()
        if (resizeRequestedAt > 0 && SystemClock.uptimeMillis() - resizeRequestedAt < 3000) k.startResize()
        resizeRequestedAt = 0
        val reMake = lastMake
        if (!isChatField(info)) {
            // màn hình chính, Google Photos, app khác...: không mở khung sticker ở đây, đợi về đúng ô chat
        } else if (reMake != null && SystemClock.uptimeMillis() - lastMakeAt < 3000 && StickerImportActivity.pendingMake == null) {
            // vừa mở khung tạo sticker thì app chat nạp lại ô nhập (showKeyboard ở trên đã đóng khung): mở lại
            showStickerMake(reMake)
        } else if (StickerImportActivity.pendingMake != null) {
            // lúc này isInputViewShown có thể vẫn false (cửa sổ bàn phím đang hiện ra): mở thẳng
            openPendingMake(force = true, editor = info)
        } else if (stickerReturnAt > 0 && !restarting) {
            val back = SystemClock.uptimeMillis() - stickerReturnAt < 10 * 60 * 1000L
            // đang chờ thư viện ảnh trả ảnh về: chưa mở gì, đợi ảnh (openPendingMake)
            if (back && StickerImportActivity.picking) return
            stickerReturnAt = 0
            if (back && prefs.on("stickers")) when (stickerReturnTo) {
                "pick" -> showPhotoPick()
                else -> showStickers()
            }
            stickerReturnTo = "stickers"
        }
    }

    /** vừa quay lại ô chat (bàn phím có thể đang ẩn): bật bàn phím lên nếu có ảnh chờ làm sticker */
    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        if (StickerImportActivity.pendingMake != null && isChatField(attribute) && !isInputViewShown && android.os.Build.VERSION.SDK_INT >= 30) {
            android.os.Handler(android.os.Looper.getMainLooper()).post { try { requestShowSelf(0) } catch (_: Exception) {} }
        }
    }

    /**
     * Ô nhập chữ thật của app đã mở bàn phím để chọn ảnh. Chọn ảnh từ bong bóng chat xong, Android có thể đưa về
     * màn hình chính (bong bóng thu nhỏ): lúc đó không có ô chat nào, bật bàn phím lên là nằm trơ trên màn hình chính.
     */
    private fun isChatField(info: EditorInfo?): Boolean = info != null && info.packageName != packageName &&
        (info.inputType and InputType.TYPE_MASK_CLASS) != 0 && StickerImportActivity.returnTo.let { it == null || it == info.packageName }

    /** ô chat đang thật sự nhận chữ (không phải thông tin cũ còn giữ lại của ô đã rời) */
    private fun chatReady() = currentInputStarted && isChatField(currentInputEditorInfo)

    /** bàn phím vừa hiện ra: còn ảnh chờ làm sticker thì mở luôn */
    override fun onWindowShown() {
        super.onWindowShown()
        if (StickerImportActivity.pendingMake != null && chatReady()) openPendingMake(force = true)
    }

    /** thư viện ảnh vừa trả ảnh về (Ảnh máy / Google Photos) */
    private fun onPendingReady() {
        if (StickerImportActivity.pendingMake == null) return
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        val photo = StickerImportActivity.pendingMake
        // đợi app chat lấy lại ô nhập (onStartInputView sẽ mở trước nếu có)
        h.postDelayed({
            if (StickerImportActivity.pendingMake === photo && chatReady()) {
                if (isInputViewShown) openPendingMake()
                else if (android.os.Build.VERSION.SDK_INT >= 30) try { requestShowSelf(0) } catch (_: Exception) {}
            }
        }, 600)
        // không có ô chat nào đang mở (bong bóng đã thu nhỏ): giữ ảnh, chỉ cách làm tiếp
        h.postDelayed({
            if (StickerImportActivity.pendingMake === photo && !chatReady())
                Toast.makeText(this, "Đã nhận ảnh. Mở lại khung chat rồi chạm ô nhập để tạo sticker.", Toast.LENGTH_LONG).show()
        }, 1500)
        // bỏ quên quá lâu thì thôi, không bất ngờ mở khung sticker khi đang chat chuyện khác
        h.postDelayed({ if (StickerImportActivity.pendingMake === photo) StickerImportActivity.pendingMake = null }, 10 * 60 * 1000L)
    }

    /** mở khung chọn kiểu sticker (Gốc / Viền / Đầy đủ) cho ảnh vừa chọn từ thư viện */
    private fun openPendingMake(force: Boolean = false, editor: EditorInfo? = currentInputEditorInfo) {
        val f = StickerImportActivity.pendingMake ?: return
        if (kv == null || (!force && !isInputViewShown)) return // chờ bàn phím hiện ra
        if (!isChatField(editor)) return
        StickerImportActivity.pendingMake = null
        stickerReturnAt = 0; stickerReturnTo = "stickers"
        val u = f
        lastMake = u; lastMakeAt = SystemClock.uptimeMillis()
        showStickerMake(u)
    }

    /**
     * Tô cùng màu xám nền bàn phím cho cả cửa sổ bàn phím: khung chứa, nền cửa sổ và vùng thanh điều hướng
     * bên dưới. Nếu không, phần trống khi nâng bàn phím lên / co hẹp có thể lộ màu trắng mặc định.
     */
    private var paintedBg: Int? = null

    @Suppress("DEPRECATION")
    private fun paintWindow(dark: Boolean, bg: Int) {
        // mỗi lần mở ô nhập đều gọi: chỉ tô lại khi đổi sáng / tối (đổi màu cửa sổ làm hệ thống vẽ lại cả cửa sổ bàn phím)
        if (paintedBg == bg) return
        paintedBg = bg
        root?.setBackgroundColor(bg)
        val w = window?.window ?: return
        w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(bg))
        w.navigationBarColor = bg
        if (Build.VERSION.SDK_INT >= 28) w.navigationBarDividerColor = bg
        val decor = w.decorView
        if (Build.VERSION.SDK_INT >= 30) {
            val light = android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            decor.windowInsetsController?.setSystemBarsAppearance(if (dark) 0 else light, light)
        } else {
            val flag = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            decor.systemUiVisibility = if (dark) decor.systemUiVisibility and flag.inv() else decor.systemUiVisibility or flag
        }
    }

    private fun buildOptions(info: EditorInfo): KeyboardView.Options {
        val o = KeyboardView.Options()
        o.bubble = prefs.on("bubble") && !password
        o.shadow = prefs.on("keyShadow")
        o.animations = prefs.on("animations")
        o.longPress = prefs.on("longPress")
        o.capsLock = prefs.on("capsLock")
        o.spaceCursor = prefs.on("spaceCursor")
        o.autoReturn = prefs.on("autoReturn")
        o.smartTouch = prefs.on("smartTouch")
        o.vibrate = prefs.on("vibrate")
        o.vibrateLevel = prefs.vibrateLevel
        o.sound = prefs.on("sound")
        o.heightPct = prefs.heightPercent
        o.bottomPadDp = prefs.bottomPadDp
        o.widthPct = prefs.widthPercent.coerceIn(KeyboardView.MIN_WIDTH, 100)
        o.shiftPct = prefs.shiftPercent.coerceIn(-100, 100)
        o.clipboardBtn = prefs.on("clipboard")
        o.punctKeys = prefs.on("punctKeys")
        o.gboardLayout = prefs.on("gboardLayout")
        o.stickerBtn = prefs.on("stickers") && prefs.on("stickerBtn")
        o.lang = prefs.language
        o.vnVariants = prefs.language != "en" && prefs.language != "zh"
        o.languageLabel = Langs.name(prefs.language)
        o.langShort = Langs.short(prefs.language)
        o.theme = theme()
        o.dark = o.theme.dark
        val cfg = resources.configuration
        o.autoSplit = cfg.smallestScreenWidthDp >= 600 && cfg.orientation == Configuration.ORIENTATION_LANDSCAPE
        o.splitMode = prefs.splitMode
        o.split = when (o.splitMode) {
            "on" -> true
            "off" -> false
            else -> o.autoSplit
        }
        val noEnterAction = (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        if (!noEnterAction) {
            o.enterLabel = when (action) {
                EditorInfo.IME_ACTION_GO -> "Đi"
                EditorInfo.IME_ACTION_SEARCH -> "Tìm"
                EditorInfo.IME_ACTION_SEND -> "Gửi"
                EditorInfo.IME_ACTION_NEXT -> "Tiếp"
                EditorInfo.IME_ACTION_DONE -> "Xong"
                EditorInfo.IME_ACTION_PREVIOUS -> "Trước"
                else -> null
            }
            o.enterAction = action
            o.enterAccent = action == EditorInfo.IME_ACTION_GO || action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_SEND
        }
        return o
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        closeLangPopup()
        resetWord()
        touchModel?.save()
        // đã rời ô mật khẩu: chữ sao chép sau đó lại được lưu vào lịch sử clipboard
        password = false
        super.onFinishInputView(finishingInput)
    }

    /**
     * Chạm vào ô nhập (vd. khay chat Messenger) khi đang ở emoji / sticker / clipboard / chọn ảnh:
     * quay về bàn phím chữ, như về trang chủ.
     */
    @Deprecated("InputMethodService API")
    override fun onViewClicked(focusChanged: Boolean) {
        @Suppress("DEPRECATION")
        super.onViewClicked(focusChanged)
        backToLetters()
    }

    private fun backToLetters() {
        // đang cân chỉnh bàn phím: lưu cỡ đang chọn rồi thoát
        kv?.endResize()
        if (panel == null && !searchMode) return
        searchMode = false
        kv?.searchMode = false
        showKeyboard()
        updateAutoShift()
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        // chạm vào giữa từ đang soạn: vị trí đó có thể trùng một vị trí vừa gõ qua, nhưng con trỏ không còn ở cuối từ
        val leftWord = composing && candidatesStart >= 0 && newSelStart != candidatesEnd && newSelStart != expected.lastOrNull()
        if (newSelStart != newSelEnd || newSelStart !in expected || leftWord) {
            // người dùng tự di chuyển con trỏ hoặc chọn chữ: bắt đầu từ mới
            resetWord()
            lastCorrection = null
            cursor = minOf(newSelStart, newSelEnd)
            expected.clear(); expected.addLast(cursor)
            // người dùng chạm vào ô chat làm con trỏ đổi chỗ (app không báo "chạm vào ô"): cũng về bàn phím chữ
            if (newSelStart != oldSelStart || newSelEnd != oldSelEnd) backToLetters()
            updateAutoShift()
        }
    }

    // ---------------- sửa văn bản ----------------
    private fun ic(): InputConnection? = currentInputConnection

    /** vừa tự xoá [n] chữ trước con trỏ: ghi nhận để không tưởng người dùng tự dời con trỏ (làm đóng khung emoji) */
    private fun deleted(n: Int) {
        if (cursor >= 0) { cursor = (cursor - n).coerceAtLeast(0); expect(cursor) }
    }

    private fun expect(pos: Int) {
        expected.addLast(pos)
        while (expected.size > 8) expected.removeFirst()
    }

    // giữ nguyên từ tiếng Anh
    private var keepEnglish = true
    private var enMem: Set<String> = emptySet()
    private var viMem: Set<String> = emptySet()

    /** số chữ đầu của [raw] là chữ đã hiện sẵn (sau khi xoá, hoặc có từ trước), không phải phím vừa bấm */
    private var lit = 0
    /** đang gõ nối vào một từ không phải tiếng Việt mà ô nhập không cho sửa lại: mọi phím là chữ thường */
    private var foreign = false

    private fun render(r: CharSequence, atEnd: Boolean = false): String {
        val s = r.toString()
        if (!vietActive || foreign) return s
        return if (keepEnglish) EnglishWords.display(engine, s, lit, enMem, viMem, atEnd) else engine.render(s, lit)
    }

    /**
     * Gõ tiếp ngay sau chữ có sẵn (vừa xoá bớt, hoặc chạm vào cuối từ cũ): nối vào từ đó.
     * Trước đây phần gõ thêm bị coi là từ mới: "mast" + "erise" ra "mastẻise", "viet" + "j" ra "vietj".
     */
    private fun adoptWord() {
        if (raw.isNotEmpty() || composing || !vietActive || rawMode || cursor == 0) return
        val ic = ic() ?: return
        if (!ic.getSelectedText(0).isNullOrEmpty()) return
        val (before, pos) = textBefore(ic, 32)
        val w = before?.takeLastWhile { it.isLetter() } ?: return
        if (w.isEmpty() || w.length >= 32) return
        wordClean = false
        if (pos >= w.length && ic.setComposingRegion(pos - w.length, pos)) {
            composing = true
            raw.append(w); shown = w; lit = w.length
            while (keyTimes.size < raw.length) keyTimes.add(0L)
            if (cursor != pos) { cursor = pos; expect(pos) }
        } else foreign = !Syllable.isPrefix(VietChars.stripTones(w).lowercase())
    }

    /** cách viết còn lại của từ đang gõ: đang hiện chữ Việt thì gợi ý phím gốc, đang hiện phím gốc thì gợi ý chữ Việt */
    private fun alternative(): String? {
        if (!vietActive || !keepEnglish || searchMode || raw.length < 2 || shown.isEmpty()) return null
        if (!prefs.on("suggestBar")) return null
        val r = raw.toString()
        if (!r.all { it.isLetter() }) return null
        val low = r.lowercase()
        if (shown != r) {
            // đang hiện chữ Việt: chỉ gợi ý phím gốc khi đó là từ tiếng Anh thật (không hiện "aj" khi gõ "ạ")
            val english = low in EnglishWords.COMMON || low in EnglishWords.BUILTIN || low in enMem ||
                (low.length >= 4 && EnglishDict.contains(low))
            return if (english) r else null
        }
        if (foreign || !(engine.isCompleteWord(r, lit) || engine.isStretchedWord(r, lit))) return null
        val alt = engine.render(r, lit)
        return if (alt == shown) null else alt
    }

    private fun updateSuggestion() { kv?.suggestion = alternative() }

    /** Chạm chữ gợi ý: dùng chữ đó, nhớ lựa chọn cho lần sau, rồi thêm dấu cách. */
    override fun onSuggestion() {
        val ic = ic() ?: return
        val alt = alternative() ?: run { updateSuggestion(); return }
        val r = raw.toString()
        val w = r.lowercase()
        if (!noLearning && lit == 0) {
            if (alt == r) prefs.addWord("enWords", w, removeFrom = "viWords")
            else prefs.addWord("viWords", w, removeFrom = "enWords")
        }
        enMem = prefs.words("enWords"); viMem = prefs.words("viWords")
        lastCorrection = null
        replaceWord(alt)
        finishWord(false)
        commit(ic, " ")
        updateSuggestion()
        shiftManual = false
        updateAutoShift()
    }

    override fun onStickerShortcut() { showStickers() }

    /**
     * Từ đang gõ nằm trong ô nhập ở dạng "đang soạn" (composing, như Gboard): mỗi phím thay cả từ
     * trong một lần sửa do chính ô nhập làm. Cách cũ (xoá vài chữ rồi ghi lại) làm Messenger lâu lâu
     * giữ lại chữ cũ: hook -> hoook, work -> wwork, merge -> merrrge.
     */
    private var composing = false

    // ---------------- tiếng Trung (pinyin) ----------------
    private var zhActive = false
    private var zhCands: List<PinyinDict.Cand> = emptyList()

    companion object {
        /** từ điển pinyin dùng chung, nạp một lần (khoảng 2 MB) */
        @Volatile private var zhDict: PinyinDict? = null
        @Volatile private var zhLoading = false
        private val ZH_PUNCT = mapOf(',' to "，", '.' to "。", '?' to "？", '!' to "！", ';' to "；", ':' to "：")
    }

    private fun loadZhNow() {
        if (zhDict != null) return
        synchronized(ZeeboardService::class.java) {
            if (zhDict == null) zhDict = try {
                PinyinDict(assets.open("zh/pinyin.txt").bufferedReader())
            } catch (_: Exception) { null }
        }
    }

    /** nạp từ điển ở luồng nền ngay khi chọn tiếng Trung, để gõ phím đầu đã có chữ */
    private fun loadZh() {
        if (zhDict != null || zhLoading) return
        zhLoading = true
        Thread {
            loadZhNow()
            zhLoading = false
            android.os.Handler(android.os.Looper.getMainLooper()).post { if (zhActive && raw.isNotEmpty()) updateZh() }
        }.start()
    }

    private fun updateZh() {
        val d = zhDict
        zhCands = if (d == null || raw.isEmpty()) emptyList() else d.candidates(raw.toString())
        kv?.candidates = zhCands.map { it.word }
    }

    /** chọn chữ thứ [i]: thay phần pinyin nó ứng với, phần còn lại gõ tiếp */
    private fun pickZh(i: Int) {
        val c = zhCands.getOrNull(i) ?: return
        val rest = raw.substring(c.consumed.coerceAtMost(raw.length))
        replaceWord(c.word)
        finishWord(false)
        if (rest.isNotEmpty()) {
            raw.append(rest)
            replaceWord(rest)
            updateZh()
        }
    }

    override fun onCandidate(index: Int) {
        if (zhActive) pickZh(index)
    }

    // gõ tắt do người dùng đặt (trang Gõ tắt)
    private var shortcuts: List<Shortcut> = emptyList()
    private var shortcutsOn = true
    /** thời điểm bấm từng phím của từ đang gõ (cùng độ dài với raw) để biết gõ nhanh hay chậm */
    private val keyTimes = ArrayList<Long>()

    /** Thay từ đang gõ trên màn hình bằng [next]. */
    private fun replaceWord(next: String) {
        val ic = ic() ?: return
        if (!rawMode) {
            ic.setComposingText(next, 1)
            composing = true
            if (cursor >= 0) { cursor += next.length - shown.length; expect(cursor) }
            shown = next
            return
        }
        // ô nhập không hỗ trợ soạn chữ (terminal...): xoá bằng phím rồi ghi
        var cp = 0
        while (cp < shown.length && cp < next.length && shown[cp] == next[cp]) cp++
        val del = shown.length - cp
        val add = next.substring(cp)
        var end = -1
        if (del > 0 && !rawMode) {
            // an toàn: chỉ xoá khi chữ trước con trỏ đúng là từ mình đang gõ
            val (before, pos) = textBefore(ic, shown.length)
            if (before != shown) {
                shown = ""; raw.clear(); wordTouches.clear()
                raw.append(next)
                commit(ic, next)
                shown = next
                return
            }
            end = pos
        }
        ic.beginBatchEdit()
        replaceBefore(ic, del, add, end)
        ic.endBatchEdit()
        if (cursor >= 0) { cursor += add.length - del; expect(cursor) }
        shown = next
    }

    /** chốt từ đang soạn thành chữ thường trong ô nhập (bỏ trạng thái đang soạn) */
    private fun endComposing() {
        if (!composing) return
        composing = false
        ic()?.finishComposingText()
    }

    private fun commit(ic: InputConnection, s: String) {
        if (composing) { composing = false; ic.finishComposingText() }
        ic.commitText(s, 1)
        if (cursor >= 0) { cursor += s.length; expect(cursor) }
    }

    /** [n] chữ ngay trước con trỏ và vị trí tuyệt đối của con trỏ (-1 nếu không biết) */
    private fun textBefore(ic: InputConnection, n: Int): Pair<String?, Int> {
        if (Build.VERSION.SDK_INT >= 31) {
            val st = try { ic.getSurroundingText(n, 0, 0) } catch (_: Exception) { null }
            if (st != null && st.selectionStart == st.selectionEnd && st.selectionStart >= 0 && st.offset >= 0) {
                return st.text.subSequence(0, st.selectionStart).toString() to (st.offset + st.selectionStart)
            }
        }
        // máy cũ: không chắc vị trí tuyệt đối thì không đánh dấu (tránh ghi đè nhầm chỗ)
        return ic.getTextBeforeCursor(n, 0)?.toString() to -1
    }

    /**
     * Thay [del] chữ trước con trỏ bằng [add] trong MỘT lần sửa (đánh dấu đoạn đó rồi ghi đè).
     * Xoá rồi mới ghi (2 lần sửa) làm một số ô chat như Messenger lâu lâu giữ lại chữ cũ:
     * hook -> hoook, work -> wwork. [end]: vị trí con trỏ, -1 nếu không biết (khi đó đành xoá rồi ghi).
     */
    private fun replaceBefore(ic: InputConnection, del: Int, add: String, end: Int) {
        if (del <= 0) { if (add.isNotEmpty()) ic.commitText(add, 1); return }
        if (!rawMode && end >= del && ic.setComposingRegion(end - del, end)) {
            ic.commitText(add, 1)
            return
        }
        deleteBefore(ic, del)
        if (add.isNotEmpty()) ic.commitText(add, 1)
    }

    private fun deleteBefore(ic: InputConnection, n: Int) {
        if (rawMode) repeat(n) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) }
        else ic.deleteSurroundingText(n, 0)
    }

    private fun resetWord() {
        endComposing()
        zhCands = emptyList(); kv?.candidates = emptyList()
        keyTimes.clear()
        raw.clear(); shown = ""; wordTouches.clear(); wordClean = true
        lit = 0; foreign = false
        kv?.suggestion = null
    }

    private fun userNever(): Set<String> =
        (prefs.sp.getString("acNever", "") ?: "").split(' ').filter { it.isNotEmpty() }.toSet()

    private fun addUserNever(w: String) {
        val list = (prefs.sp.getString("acNever", "") ?: "").split(' ').filter { it.isNotEmpty() && it != w }.toMutableList()
        list.add(0, w)
        prefs.sp.edit().putString("acNever", list.take(300).joinToString(" ")).apply()
    }

    /**
     * Thử tự sửa từ đang gõ (trước khi bấm cách / dấu câu). Trả về true nếu đã sửa;
     * khi đó không học cách chạm từ từ này.
     */
    private fun tryAutocorrect(): Correction? {
        if (!prefs.on("autocorrect") || !vietActive || password || rawMode) return null
        if (keepEnglish && raw.toString().lowercase() in enMem) return null
        if (!wordClean || raw.isEmpty() || wordTouches.size != raw.length) return null
        val k = kv ?: return null
        val r = raw.toString()
        for (i in r.indices) if (wordTouches[i].key != r[i].lowercaseChar()) return null
        val alts = wordTouches.map { k.altKeys(it.key, it.x, it.y) }
        val fixed = AutoCorrect.correct(engine, r, alts, userNever()) ?: return null
        val original = shown
        val next = engine.render(fixed)
        replaceWord(next)
        if (shown != next) return null
        return Correction(original, r, next, "", -1)
    }

    /**
     * Kết thúc từ bằng [tail] (dấu cách hoặc dấu câu): tự sửa nếu cần, học cách chạm nếu từ đúng,
     * rồi ghi [tail]. Nhớ lần sửa để bấm xoá ngay sau đó thì hoàn tác.
     */
    private fun endWordWith(ic: InputConnection, tail: String) {
        val corr = tryAutocorrect() ?: tryRestoreEnglish()
        finishWord(corr == null) // từ bị sửa thì không học cách chạm từ nó
        commit(ic, tail)
        lastCorrection = corr?.let { Correction(it.original, it.originalRaw, it.corrected, tail, cursor, it.restore) }
    }

    /**
     * Từ đã gõ xong mà chữ đang hiện không phải tiếng Việt (ủe <- user): trả lại chữ tiếng Anh.
     * Trả về null nếu không đổi gì, hoặc đổi sang từ tiếng Anh chắc chắn (khi đó bấm xoá chỉ xoá dấu cách, không hoàn tác).
     */
    private fun tryRestoreEnglish(): Correction? {
        if (!keepEnglish || !vietActive || password || rawMode || raw.isEmpty()) return null
        val r = raw.toString()
        val next = render(r, atEnd = true)
        if (next == shown) return null
        val original = shown
        replaceWord(next)
        if (shown != next || next != r || EnglishWords.known(r.lowercase(), enMem)) return null
        return Correction(original, r, r, "", -1, restore = true)
    }

    /** Bấm xoá ngay sau khi tự sửa: trả lại đúng chữ đã gõ và nhớ không sửa từ này nữa. */
    private fun undoCorrection(ic: InputConnection): Boolean {
        val c = lastCorrection ?: return false
        lastCorrection = null
        if (c.cursorAfter < 0 || cursor != c.cursorAfter) return false
        val n = c.corrected.length + c.tail.length
        val (before, end) = textBefore(ic, n)
        if (before != c.corrected + c.tail) return false
        ic.beginBatchEdit()
        replaceBefore(ic, n, c.original, end)
        ic.endBatchEdit()
        cursor += c.original.length - n; expect(cursor)
        if (noLearning) return true // ô ẩn danh: hoàn tác nhưng không ghi nhớ từ
        if (c.restore) {
            // bạn muốn chữ Việt: nhớ lại, lần sau không trả về phím gốc nữa
            prefs.addWord("viWords", c.originalRaw.lowercase(), removeFrom = "enWords")
            viMem = prefs.words("viWords"); enMem = prefs.words("enWords")
            return true
        }
        addUserNever(c.originalRaw.lowercase())
        if (c.original.lowercase() != c.originalRaw.lowercase()) addUserNever(c.original.lowercase())
        return true
    }

    /** Kết thúc từ. confirm = người dùng bấm cách / dấu câu: từ được coi là đúng, dùng để học cách chạm. */
    private fun finishWord(confirm: Boolean) {
        if (confirm && raw.isNotEmpty() && vietActive && !noLearning && prefs.on("learnTouch") &&
            engine.isCompleteWord(raw.toString(), lit)
        ) {
            val k = kv
            if (k != null) for (t in wordTouches) k.learn(t.key, t.x, t.y)
        }
        resetWord()
    }

    private fun updateAutoShift() {
        val k = kv ?: return
        if (shiftManual) return
        if (!prefs.on("autoCap") || !autoCapField || raw.isNotEmpty()) { k.setAutoShift(false); return }
        val caps = if (capFlags == 0) 0 else ic()?.getCursorCapsMode(capFlags) ?: 0
        k.setAutoShift(caps != 0)
    }

    // ---------------- sự kiện từ bàn phím ----------------
    override fun onLetter(c: Char, keyChar: Char, x: Float, y: Float) {
        if (searchMode) { searchRaw.append(c); updateSearch(); return }
        if (zhActive) {
            lastCorrection = null
            raw.append(c)
            replaceWord(raw.toString())
            updateZh()
            return
        }
        lastCorrection = null
        val now = SystemClock.uptimeMillis()
        // vừa xoá một chữ rồi gõ phím bên cạnh: lần chạm cũ thật ra là phím này
        val pc = pendingCorrection
        if (pc != null && now - pc.time < 5000 && pc.key != keyChar && !noLearning && prefs.on("learnTouch") &&
            kv?.areNeighbors(pc.key, keyChar) == true
        ) kv?.learn(keyChar, pc.x, pc.y)
        pendingCorrection = null
        adoptWord()
        val t = Touch(keyChar, x, y, now)
        raw.append(c)
        wordTouches.add(t)
        keyTimes.add(now)
        lastLetter = t
        // gõ tắt "thay ngay" (vd. ss gõ nhanh -> ß)
        if (shortcuts.isNotEmpty()) Shortcuts.matchInstant(shortcuts, raw, keyTimes, prefs.fastMs.toLong())?.let { s ->
            raw.setLength(raw.length - s.trigger.length)
            raw.append(s.replace)
            while (keyTimes.size > raw.length) keyTimes.removeAt(keyTimes.size - 1)
            while (keyTimes.size < raw.length) keyTimes.add(now)
            lit = raw.length // chữ thay vào là chữ thật, không phải phím dấu
            wordClean = false
        }
        replaceWord(render(raw))
        updateSuggestion()
        shiftManual = false
        updateAutoShift()
    }

    override fun onText(s: String) {
        if (searchMode) {
            if (s.length == 1 && s[0].isLetter()) { searchRaw.append(s); updateSearch() }
            return
        }
        val ic = ic() ?: return
        if (zhActive && s.length == 1 && s[0] in ZH_PUNCT) {
            // dấu câu tiếng Trung (，。？！): chọn chữ đầu cho phần pinyin đang gõ rồi thêm dấu
            while (raw.isNotEmpty()) { if (zhCands.isNotEmpty()) pickZh(0) else finishWord(false) }
            commit(ic, ZH_PUNCT.getValue(s[0]))
            updateAutoShift()
            return
        }
        lastCorrection = null
        if (s.length == 1 && s[0] in '0'..'9' && vniDigit(s[0])) return
        if (s.length == 1 && s[0].isLetter()) {
            adoptWord()
            raw.append(s)
            wordClean = false
            replaceWord(render(raw))
            updateSuggestion()
        } else if (s.length == 1 && s[0] in ".,!?;:" && raw.isNotEmpty()) {
            endWordWith(ic, s)
        } else {
            tryRestoreEnglish()
            finishWord(false)
            commit(ic, s)
        }
        shiftManual = false
        updateAutoShift()
    }

    /** VNI: phím số ngay sau chữ là phím dấu (a1 -> á, d9 -> đ). Trả về false nếu số này chỉ là chữ số thường. */
    private fun vniDigit(c: Char): Boolean {
        if (!vietActive || engine.method != VietEngine.Method.VNI || raw.isEmpty()) return false
        val next = render(raw.toString() + c)
        if (next == shown + c) return false
        raw.append(c)
        wordClean = false
        replaceWord(next)
        updateSuggestion()
        // số nằm ở trang 123: bỏ dấu xong thì về lại bàn chữ để gõ tiếp
        if (prefs.on("autoReturn")) kv?.setPage(Page.LETTERS)
        shiftManual = false
        updateAutoShift()
        return true
    }

    override fun onDelete() {
        if (searchMode) {
            if (searchRaw.isNotEmpty()) searchRaw.setLength(searchRaw.length - 1)
            updateSearch(); return
        }
        val ic = ic() ?: return
        if (shown.isEmpty() && lastCorrection != null && undoCorrection(ic)) { updateAutoShift(); return }
        lastCorrection = null
        if (shown.isNotEmpty()) {
            wordClean = false
            val next = shown.dropLast(1)
            val lt = lastLetter
            if (lt != null && wordTouches.isNotEmpty() && wordTouches.last() === lt) {
                pendingCorrection = lt
                wordTouches.removeAt(wordTouches.size - 1)
            } else {
                // xoá chữ thứ hai trở đi: phím gõ lại tiếp theo thay cho chữ khác, không phải chữ đã nhớ ở trên,
                // và các lần chạm còn lại không còn khớp với chữ trên màn hình -> từ này không dùng để học
                pendingCorrection = null
                wordTouches.clear()
            }
            raw.clear(); raw.append(next); lit = next.length
            while (keyTimes.size > raw.length) keyTimes.removeAt(keyTimes.size - 1)
            replaceWord(next)
            if (next.isEmpty()) resetWord() else { updateSuggestion(); if (zhActive) updateZh() }
        } else {
            val sel = ic.getSelectedText(0)
            if (sel != null && sel.isNotEmpty()) { ic.commitText("", 1); deleted(0) }
            else if (rawMode) sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            else {
                // xoá đúng một ký tự (kể cả emoji nhiều mã)
                // emoji gia đình, cờ vùng... dài hơn 8 mã: lấy dư để không cắt đôi
                val before = ic.getTextBeforeCursor(32, 0)?.toString() ?: ""
                val n = if (before.isEmpty()) 0 else lastGraphemeLength(before)
                if (n > 0) { ic.deleteSurroundingText(n, 0); deleted(n) } else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            }
        }
        updateAutoShift()
    }

    private fun lastGraphemeLength(s: String): Int {
        val it = android.icu.text.BreakIterator.getCharacterInstance()
        it.setText(s)
        val end = it.last()
        val start = it.previous()
        return if (start == android.icu.text.BreakIterator.DONE) 1 else end - start
    }

    override fun onDeleteWord() {
        if (searchMode) { searchRaw.clear(); updateSearch(); return }
        val ic = ic() ?: return
        resetWord()
        lastCorrection = null
        if (!ic.getSelectedText(0).isNullOrEmpty()) { ic.commitText("", 1); deleted(0); updateAutoShift(); return }
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return
        var i = before.length
        while (i > 0 && before[i - 1].isWhitespace()) i--
        while (i > 0 && !before[i - 1].isWhitespace()) i--
        // không cắt đôi một emoji ở đầu đoạn đọc được
        if (i == 0 && before.isNotEmpty() && before[0].isLowSurrogate()) i++
        val n = before.length - i
        if (n > 0) { deleteBefore(ic, n); deleted(n) }
        updateAutoShift()
    }

    override fun onSpace() {
        if (searchMode) { searchRaw.append(' '); updateSearch(); return }
        val ic = ic() ?: return
        if (zhActive && raw.isNotEmpty()) {
            // bấm cách: chọn chữ đầu trên thanh (chưa nạp xong từ điển thì nạp ngay)
            if (zhDict == null) { loadZhNow(); updateZh() }
            if (zhCands.isNotEmpty()) pickZh(0) else finishWord(false)
            return
        }
        lastCorrection = null
        val now = SystemClock.uptimeMillis()
        if (prefs.on("doubleSpace") && raw.isEmpty() && now - lastSpaceTime < 600 && autoCapField) {
            val before = ic.getTextBeforeCursor(2, 0)?.toString() ?: ""
            if (before.length == 2 && before[1] == ' ' && before[0].isLetterOrDigit()) {
                ic.beginBatchEdit()
                replaceBefore(ic, 1, ". ", textBefore(ic, 1).second)
                ic.endBatchEdit()
                if (cursor >= 0) { cursor += 1; expect(cursor) }
                lastSpaceTime = 0
                updateAutoShift()
                return
            }
        }
        val word = if (raw.isNotEmpty() && shortcuts.isNotEmpty()) Shortcuts.matchWord(shortcuts, raw) else null
        if (word != null) {
            // gõ tắt cả từ (vd. ko -> không): thay rồi thêm dấu cách
            replaceWord(word.replace)
            finishWord(false)
            commit(ic, " ")
        } else if (raw.isNotEmpty()) endWordWith(ic, " ") else { finishWord(true); commit(ic, " ") }
        lastSpaceTime = now
        shiftManual = false
        updateAutoShift()
    }

    override fun onEnter() {
        if (searchMode) { exitSearch(); return }
        val ic = ic() ?: return
        // tiếng Trung đang gõ pinyin: Enter giữ nguyên chữ Latin đã gõ
        if (zhActive && raw.isNotEmpty()) { finishWord(false); return }
        lastCorrection = null
        tryRestoreEnglish()
        finishWord(true)
        val info = currentInputEditorInfo
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val noEnter = ((info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        if (!noEnter && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
        } else if (rawMode || kv?.options?.numericField == true) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        } else {
            commit(ic, "\n")
        }
        updateAutoShift()
    }

    override fun onCursorMove(dx: Int, dy: Int) {
        if (searchMode) return // đang gõ ở ô tìm emoji, không phải ô của app
        resetWord()
        lastCorrection = null
        val hk = if (dx > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        // hết chữ mà vẫn gửi phím mũi tên thì Android chuyển tiêu điểm sang nút bên cạnh, bàn phím bị đóng
        val want = kotlin.math.abs(dx)
        val room = if (want == 0 || rawMode) want
            else (if (dx > 0) ic()?.getTextAfterCursor(want, 0) else ic()?.getTextBeforeCursor(want, 0))?.length ?: want
        repeat(minOf(want, room)) { sendDownUpKeyEvents(hk) }
        if (!rawMode && ((currentInputEditorInfo?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0) return
        val vk = if (dy > 0) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP
        repeat(kotlin.math.abs(dy)) { sendDownUpKeyEvents(vk) }
    }

    override fun onShiftManual() { shiftManual = true }

    override fun keyPriors(keys: List<Char>): DoubleArray? {
        if (!vietActive || password || searchMode) return null
        return engine.keyLogPriors(raw.toString(), keys, lit, if (keepEnglish) EnglishDict::hasPrefix else { _ -> false })
    }

    /** bảng chọn ngôn ngữ nổi trên bàn phím (chạm nút VI / EN…) */
    private var langPopup: View? = null

    override fun onLanguageToggle() {
        finishWord(false)
        if (langPopup != null) { closeLangPopup(); return }
        val langs = prefs.languages
        if (langs.size < 2) {
            android.widget.Toast.makeText(this, "Chọn thêm ngôn ngữ trong app Zeeboard › Ngôn ngữ", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val r = root ?: return
        val k = kv ?: return
        val c = colors()
        val d = resources.displayMetrics.density
        val shade = FrameLayout(this).apply { setOnClickListener { closeLangPopup() } }
        val card = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(c.key); cornerRadius = 14 * d; setStroke((1 * d).toInt(), c.func)
            }
            elevation = 10 * d
            setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt())
        }
        for (code in langs) {
            val cur = code == prefs.language
            card.addView(android.widget.TextView(this).apply {
                text = (if (cur) "✓   " else "      ") + Langs.name(code)
                textSize = 16f
                setTextColor(if (cur) 0xFF0A84FF.toInt() else c.text)
                setPadding((16 * d).toInt(), (11 * d).toInt(), (28 * d).toInt(), (11 * d).toInt())
                setOnClickListener { closeLangPopup(); setLanguage(code) }
            })
        }
        shade.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            leftMargin = (96 * d).toInt(); topMargin = (40 * d).toInt()
        })
        r.addView(shade, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, k.totalHeight()))
        langPopup = shade
    }

    private fun closeLangPopup() {
        langPopup?.let { root?.removeView(it) }
        langPopup = null
    }

    private fun setLanguage(code: String) {
        if (code == prefs.language) return
        prefs.language = code
        currentInputEditorInfo?.let { reload(it) }
    }

    /** nạp lại bàn phím cho ô đang gõ: EditorInfo chỉ biết vị trí con trỏ lúc mở ô, nên giữ vị trí hiện tại */
    private fun reload(info: EditorInfo) {
        val at = cursor
        onStartInputView(info, true)
        if (at >= 0) { cursor = at; expected.clear(); expected.addLast(at) }
    }

    /** nút bánh răng: chỉnh nhanh ngay trên bàn phím; "Cài đặt đầy đủ" mới mở app */
    override fun onSettings() {
        finishWord(false)
        showQuick()
    }

    private fun showQuick() {
        showPanel(vn.zeeboard.ui.QuickPanel(this, colors(), prefs,
            onChanged = { },
            onResize = { showKeyboard(); kv?.startResize() },
            onFullSettings = {
                showKeyboard()
                startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            onBack = { showKeyboard() },
        ))
    }

    override fun onLayoutChosen(heightPct: Int, widthPct: Int, shiftPct: Int, bottomPadDp: Int, splitMode: String) {
        writingPrefs = true
        prefs.splitMode = splitMode
        prefs.heightPercent = heightPct
        prefs.widthPercent = widthPct
        prefs.shiftPercent = shiftPct
        prefs.bottomPadDp = bottomPadDp
        writingPrefs = false
    }

    // ---------------- áp dụng ngay khi đổi cài đặt (ô gõ thử trong màn hình cài đặt) ----------------
    /** bàn phím tự ghi cài đặt (vd. sau khi kéo thả): không cần nạp lại */
    private var writingPrefs = false
    private var resizeRequestedAt = 0L

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> onPrefChanged(key) }

    private fun onPrefChanged(key: String?) {
        if (key == "resizeRequest") {
            // màn hình cài đặt bấm "Kéo thả để chỉnh": mở chế độ chỉnh trên bàn phím
            val k = kv
            if (isInputViewShown && k != null && panel == null) k.startResize()
            else resizeRequestedAt = SystemClock.uptimeMillis()
            return
        }
        if (key != null && key.startsWith("touch_") && !prefs.sp.contains(key)) {
            // vừa bấm "Xoá dữ liệu đã học": quên cả bản đang giữ trong bộ nhớ, nếu không lần lưu sau sẽ ghi lại
            if (touchModelKey.isNotEmpty()) { touchModel = TouchModel(prefs.sp, touchModelKey); kv?.touchModel = touchModel }
            return
        }
        if (writingPrefs || key == null || key !in prefs.liveKeys) return
        if (!isInputViewShown || kv?.resizeMode == true) return
        val info = currentInputEditorInfo ?: return
        finishWord(false)
        val quick = panel as? vn.zeeboard.ui.QuickPanel
        reload(info)
        // đang ở khung chỉnh nhanh: giữ nguyên khung (đổi giao diện thì dựng lại với màu mới)
        if (quick != null) { if (key == "kbTheme" || key.startsWith("theme")) showQuick() else showPanel(quick) }
    }

    override fun onHide() {
        finishWord(false)
        requestHideSelf(0)
    }

    // ---------------- emoji ----------------
    private fun colors() = PanelColors(kv?.options?.theme ?: theme())

    /** theme bàn phím đang chọn: "system" theo sáng / tối của máy, "custom" là màu / ảnh bạn tự chọn */
    private fun theme(): vn.zeeboard.ui.KbTheme {
        val sysDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        return when (val id = prefs.kbTheme) {
            "system" -> if (sysDark) vn.zeeboard.ui.KbThemes.DARK else vn.zeeboard.ui.KbThemes.LIGHT
            "custom" -> vn.zeeboard.ui.KbThemes.custom(prefs.themeBg, prefs.themeKey,
                if (prefs.themeImage) vn.zeeboard.ui.KbThemes.loadImage(this) else null, prefs.themeDim, prefs.themeCrop, prefs.kbAspect)
            else -> vn.zeeboard.ui.KbThemes.byId(id) ?: vn.zeeboard.ui.KbThemes.LIGHT
        }
    }

    private fun recents(): List<String> =
        (prefs.sp.getString("recentEmoji", "") ?: "").split(' ').filter { it.isNotEmpty() && vn.zeeboard.ui.EmojiCompat.safe(it) }

    private fun pickEmoji(e: String) {
        val ic = ic() ?: return
        finishWord(false)
        commit(ic, e)
        if (noLearning) return
        val r = recents().toMutableList()
        r.remove(e); r.add(0, e)
        prefs.sp.edit().putString("recentEmoji", r.take(32).joinToString(" ")).apply()
    }

    private fun showPanel(v: View) {
        closeLangPopup()
        val r = root ?: return
        val k = kv ?: return
        panel?.let { r.removeView(it) }
        tallPanel = false
        r.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, k.totalHeight()))
        k.visibility = View.INVISIBLE
        panel = v
    }

    /** khung đang kéo cao gần hết màn hình (thư viện ảnh trong bàn phím) */
    private var tallPanel = false

    private fun setTall(on: Boolean) {
        val p = panel ?: return
        val k = kv ?: return
        tallPanel = on
        p.layoutParams = p.layoutParams.apply {
            height = if (on) maxOf(k.totalHeight(), (resources.displayMetrics.heightPixels * 0.8f).toInt()) else k.totalHeight()
        }
    }

    /** thư viện kéo cao chỉ phủ lên app chat: báo chiều cao bàn phím như cũ để khung chat không bị bóp lại */
    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        val r = root ?: return
        val k = kv ?: return
        if (!tallPanel || !r.isShown) return
        val at = IntArray(2).also { r.getLocationInWindow(it) }
        val top = at[1] + (r.height - k.totalHeight()).coerceAtLeast(0)
        outInsets.contentTopInsets = top
        outInsets.visibleTopInsets = top
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.set(at[0], at[1], at[0] + r.width, r.rootView.height)
    }

    /** nút Quay lại khi thư viện đang kéo cao: thu gọn trước, chưa đóng bàn phím */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean =
        if (keyCode == KeyEvent.KEYCODE_BACK && tallPanel && isInputViewShown) true else super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && tallPanel && isInputViewShown) {
            val p = panel
            if (p is vn.zeeboard.sticker.PhotoPickPanel) p.expand(false) else showPhotoPick()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun showKeyboard() {
        closeLangPopup()
        panel?.let { root?.removeView(it) }
        panel = null
        tallPanel = false
        kv?.visibility = View.VISIBLE
        kv?.searchMode = false
        kv?.invalidate()
    }

    override fun onEmoji() {
        tryRestoreEnglish()
        finishWord(false)
        showPanel(EmojiPanel(
            this, colors(), prefs.on("emojiSearch"), ::recents,
            onPick = { pickEmoji(it) },
            onBack = { showKeyboard() },
            onDelete = { onDelete() },
            onSearch = { startSearch() },
            tone = { prefs.skinTone },
            onToneChosen = { prefs.skinTone = it },
            onStickers = if (prefs.on("stickers")) ({ showStickers() }) else null,
        ))
    }

    private fun startSearch() {
        showKeyboard()
        searchMode = true
        searchRaw.clear()
        kv?.let { it.searchMode = true; it.setPage(Page.LETTERS); it.setAutoShift(false) }
        updateSearch()
    }

    private fun updateSearch() {
        val k = kv ?: return
        val query = renderPhrase(searchRaw.toString())
        k.searchQuery = query
        val tone = prefs.skinTone
        k.searchResults = EmojiData.search(query).map { SkinTone.apply(it.ch, tone) }
        k.invalidate()
    }

    /** Ghép dấu cho từng từ trong cụm tìm kiếm. */
    private fun renderPhrase(s: String): String =
        s.split(' ').joinToString(" ") { if (prefs.language == "vi") engine.render(it) else it }

    private fun exitSearch() {
        searchMode = false
        kv?.searchMode = false
        onEmoji()
    }

    // ---------------- sticker ----------------
    private fun showStickers() {
        finishWord(false)
        showPanel(StickerPanel(this, colors(),
            onSend = { sendSticker(it) },
            onAdd = { showPhotoPick() },
            onEmoji = { onEmoji() },
            onBack = { showKeyboard() },
            onPaste = if (clipImageUri() != null) ({ clipImageUri()?.let { showStickerMake(it) } }) else null,
        ))
    }

    /** vừa rời bàn phím để tạo sticker: quay lại thì mở sẵn khung sticker để gửi luôn */
    private var stickerReturnAt = 0L
    /** quay lại thì mở khung nào: "stickers" hoặc "pick" (lưới ảnh, sau khi cho phép xem ảnh) */
    private var stickerReturnTo = "stickers"

    /**
     * Tạo sticker ngay trong bàn phím: lưới ảnh gần đây -> tách chủ thể -> chọn kiểu -> Lưu.
     * Không mở màn hình khác nên dùng được cả khi đang chat trong bong bóng Messenger.
     */
    private fun showPhotoPick() {
        finishWord(false)
        showPanel(vn.zeeboard.sticker.PhotoPickPanel(this, colors(),
            onPick = { showStickerMake(it.uri) },
            onAllow = {
                stickerReturnAt = SystemClock.uptimeMillis(); stickerReturnTo = "pick"
                StickerImportActivity.returnTo = currentInputEditorInfo?.packageName
                startActivity(Intent(this, vn.zeeboard.sticker.PhotoPermissionActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
            },
            onGooglePhotos = { if (vn.zeeboard.sticker.EmbeddedPhotosPanel.supported()) showCloudPhotos() else openGooglePhotosApp() },
            onExpand = { setTall(it) },
            onBack = { showStickers() },
        ))
    }

    /** ảnh Google Photos ngay trong bàn phím: không rời khung chat, dùng được trong bong bóng */
    private fun showCloudPhotos() {
        showPanel(vn.zeeboard.sticker.EmbeddedPhotosPanel(this, colors(), kv?.options?.dark == true,
            onPick = { showStickerMake(it) },
            onBack = { showPhotoPick() },
        ))
        setTall(true)
    }

    /** chỉ cho máy Android cũ chưa có trình chọn ảnh nhúng: mở app Google Photos, chọn xong quay lại đúng ô chat này */
    private fun openGooglePhotosApp() {
        stickerReturnAt = SystemClock.uptimeMillis(); stickerReturnTo = "stickers"
        StickerImportActivity.pendingMake = null
        StickerImportActivity.returnTo = currentInputEditorInfo?.packageName
        // Android luôn mở app khác ở lớp dưới bong bóng chat, bàn phím không đổi được
        Toast.makeText(this, "Nếu đang chat trong bong bóng: thu nhỏ bong bóng để chọn ảnh, xong mở lại.", Toast.LENGTH_LONG).show()
        startActivity(Intent(this, StickerImportActivity::class.java)
            .putExtra(StickerImportActivity.EXTRA_FROM_KEYBOARD, true)
            .putExtra(StickerImportActivity.EXTRA_SOURCE, StickerImportActivity.SOURCE_GPHOTOS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
    }

    /** khung tạo sticker vừa mở (để mở lại nếu app chat khởi động lại ô nhập ngay sau đó) */
    private var lastMake: android.net.Uri? = null
    private var lastMakeAt = 0L

    private fun showStickerMake(uri: android.net.Uri) {
        showPanel(vn.zeeboard.sticker.StickerMakePanel(this, colors(), uri,
            defaultStyle = prefs.stickerStyle,
            quick = prefs.on("stickerQuick"),
            onStyleChosen = { prefs.stickerStyle = it },
            onDone = { _, msg ->
                lastMake = null
                if (msg != null) Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                showStickers()
            },
        ))
    }

    /** ảnh đang nằm trong clipboard (vd. chủ thể vừa tách trong Ảnh rồi bấm Sao chép) */
    private fun clipImageUri(): android.net.Uri? {
        val cm = getSystemService(ClipboardManager::class.java) ?: return null
        val desc = try { cm.primaryClipDescription } catch (e: SecurityException) { null } ?: return null
        if (!desc.hasMimeType("image/*")) return null
        val clip = try { cm.primaryClip } catch (e: SecurityException) { null } ?: return null
        val uri = clip.getItemAt(0)?.uri ?: return null
        // sticker do chính Zeeboard chép ra thì không cần tạo lại
        if (uri.authority == StickerStore.AUTHORITY) return null
        return uri
    }

    /**
     * Gửi ảnh vào ô chat. App nào nhận ảnh từ bàn phím (Messenger, Telegram, WhatsApp, Tin nhắn Google...)
     * thì ảnh đi thẳng; app không nhận thì chép ảnh vào clipboard để bạn giữ lâu ô chat rồi Dán.
     */
    private fun sendSticker(f: java.io.File) {
        val ic = ic() ?: return
        val mime = StickerStore.mimeOf(f) ?: return
        val uri = StickerStore.uriOf(f)
        if (editorAccepts(mime)) {
            val info = InputContentInfo(uri, ClipDescription(f.name, arrayOf(mime)))
            if (ic.commitContent(info, InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)) {
                f.setLastModified(System.currentTimeMillis()) // dùng gần đây lên đầu
                return
            }
        }
        val cm = getSystemService(ClipboardManager::class.java) ?: return
        cm.setPrimaryClip(ClipData(ClipDescription("Sticker", arrayOf(mime)), ClipData.Item(uri)))
        Toast.makeText(this, "Ô này không nhận ảnh trực tiếp. Đã chép sticker: giữ lâu ô nhập rồi chọn Dán.", Toast.LENGTH_LONG).show()
    }

    override fun onSearchPick(emoji: String) = pickEmoji(emoji)

    override fun onSearchClose() = exitSearch()

    // ---------------- clipboard ----------------
    private fun onClipChanged() {
        if (!prefs.on("clipboard")) return
        val cm = getSystemService(ClipboardManager::class.java) ?: return
        val clip = try { cm.primaryClip } catch (e: SecurityException) { null } ?: return
        val desc = clip.description
        if (desc?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
        if (desc?.hasMimeType("image/*") == true) return // ảnh (vd. sticker vừa chép) không vào lịch sử chữ
        if (password) return
        // chỉ lấy chữ: coerceToText mở cả file đang được sao chép, làm bàn phím khựng
        val text = (if (clip.itemCount > 0) clip.getItemAt(0).text else null)?.toString() ?: return
        if (text.length > 5000) return
        clips.add(text)
    }

    override fun onClipboard() {
        finishWord(false)
        showPanel(ClipPanel(this, colors(), clips,
            onPaste = { t -> ic()?.let { commit(it, t) } },
            onBack = { showKeyboard() },
            image = if (password) null else clipImageUri(),
            onImage = { sendClipImage(it) },
        ))
    }

    private fun editorAccepts(mime: String) =
        currentInputEditorInfo?.contentMimeTypes?.any { ClipDescription.compareMimeTypes(mime, it) } == true

    /** Gửi ảnh đã sao chép vào ô chat. Chép ảnh ở luồng khác để bàn phím không khựng. */
    private fun sendClipImage(uri: android.net.Uri) {
        val ei = currentInputEditorInfo ?: return
        val pkg = ei.packageName
        val field = ei.fieldId
        val types = ei.contentMimeTypes
        val direct = !types.isNullOrEmpty()
        val app = applicationContext
        Thread {
            val f = StickerStore.prepareSend(app, uri) { m -> !direct || types!!.any { ClipDescription.compareMimeTypes(m, it) } }
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                val now = currentInputEditorInfo
                when {
                    f == null -> Toast.makeText(this, "Không đọc được ảnh này.", Toast.LENGTH_LONG).show()
                    // trong lúc chép đã chuyển sang ô / app khác: không gửi nhầm chỗ
                    !isInputViewShown || password || now?.packageName != pkg || now?.fieldId != field -> f.delete()
                    else -> { deliverImage(f, pkg); if (panel is ClipPanel) showKeyboard() }
                }
            }
        }.start()
    }

    /**
     * Ô chat nhận ảnh từ bàn phím thì ảnh vào thẳng; không nhận thì mở khung Chia sẻ của chính app đó;
     * app không có cả hai thì chỉ còn cách dán tay (ảnh vẫn nằm trong clipboard).
     */
    private fun deliverImage(f: java.io.File, pkg: String?) {
        val mime = StickerStore.mimeOf(f) ?: return
        val uri = StickerStore.sendUriOf(f)
        if (editorAccepts(mime)) {
            val info = InputContentInfo(uri, ClipDescription("Ảnh", arrayOf(mime)))
            if (ic()?.commitContent(info, InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null) == true) return
        }
        if (pkg != null && pkg != packageName) try {
            startActivity(Intent(Intent.ACTION_SEND).setType(mime).setPackage(pkg)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .apply { clipData = ClipData(ClipDescription("Ảnh", arrayOf(mime)), ClipData.Item(uri)) }
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
            Toast.makeText(this, "Ô này không nhận ảnh trực tiếp. Chọn người nhận để gửi.", Toast.LENGTH_LONG).show()
            return
        } catch (e: Exception) { /* app không nhận chia sẻ ảnh */ }
        Toast.makeText(this, "App này không nhận ảnh từ bàn phím. Thử giữ lâu ô nhập rồi chọn Dán.", Toast.LENGTH_LONG).show()
    }
}
