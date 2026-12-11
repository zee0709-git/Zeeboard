package vn.zeeboard

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import vn.zeeboard.touch.TouchModel
import vn.zeeboard.ui.KbTheme
import vn.zeeboard.ui.KbThemes
import vn.zeeboard.ui.KeyboardView

/**
 * Màn hình cài đặt kiểu Gboard: trang chính có hướng dẫn bật bàn phím và các mục dạng thẻ;
 * chạm một mục mới mở ra các tuỳ chọn của mục đó (tránh gạt nhầm). Đổi xong có hiệu lực ngay.
 */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var root: LinearLayout
    private lateinit var col: LinearLayout
    private lateinit var scroll: ScrollView
    private var learnedText: TextView? = null
    private var testBox: EditText? = null
    private var page: String? = null  // null = trang chính
    private var homeScroll = 0
    private var dark = false

    // màu
    private val cBg get() = if (dark) 0xFF15171C.toInt() else 0xFFF2F2F7.toInt()
    private val cCard get() = if (dark) 0xFF262A33.toInt() else 0xFFFFFFFF.toInt()
    private val cText get() = if (dark) 0xFFF2F2F7.toInt() else 0xFF1C1C1E.toInt()
    private val cSub get() = if (dark) 0xFFA1A5AE.toInt() else 0xFF6C6C70.toInt()
    private val cAccent = 0xFF0A84FF.toInt()
    private val cIconBg get() = if (dark) 0xFF323845.toInt() else 0xFFE8F0FE.toInt()
    private val cGood = 0xFF34C759.toInt()

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    /** Các mục trên trang chính, chia nhóm như Gboard. */
    private class Section(val id: String, val icon: String, val title: String)
    private val groups = listOf(
        listOf(
            Section("typing", "Aa", "Gõ tiếng Việt"),
            Section("languages", "文", "Ngôn ngữ"),
            Section("shortcuts", "⚡", "Gõ tắt"),
            Section("accuracy", "◎", "Độ chính xác và tự sửa"),
            Section("look", "◐", "Giao diện"),
            Section("size", "↕", "Kích thước và vị trí"),
        ),
        listOf(
            Section("feedback", "≈", "Rung và âm thanh"),
            Section("gestures", "⇆", "Thao tác"),
        ),
        listOf(
            Section("emoji", ":)", "Emoji"),
            Section("stickers", "▢", "Sticker và GIF"),
            Section("clipboard", "⎘", "Bảng nhớ tạm"),
        ),
        listOf(
            Section("tips", "?", "Mẹo sử dụng"),
            Section("about", "i", "Quyền riêng tư và giới thiệu"),
        ),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        dark = when (prefs.appTheme) {
            "dark" -> true
            "light" -> false
            else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
        setTheme(if (dark) android.R.style.Theme_DeviceDefault_NoActionBar else android.R.style.Theme_DeviceDefault_Light_NoActionBar)
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.statusBarColor = cBg
        @Suppress("DEPRECATION")
        window.navigationBarColor = cBg
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(cBg)
        }
        setContentView(root)
        // màu chữ thanh trạng thái: phải đặt SAU setContentView (trước đó cửa sổ chưa có khung, Android 11+ sẽ lỗi)
        if (Build.VERSION.SDK_INT >= 30) {
            val light = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (dark) 0 else light, light)
        } else if (!dark) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        page = savedInstanceState?.getString("page")
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("page", page)
    }

    override fun onDestroy() {
        // xoay máy / đóng màn hình khi khung chỉnh ảnh đang mở: đóng khung theo, không để rò cửa sổ
        cropDialog?.dismiss(); cropDialog = null
        prefs.sp.unregisterOnSharedPreferenceChangeListener(sizeSync)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        learnedText?.let { updateLearned() }
        refreshHome()
    }

    /** vẽ lại trang chính (cập nhật dấu ✓ và tóm tắt) mà giữ nguyên chỗ đang cuộn */
    private fun refreshHome() {
        if (page != null || !::scroll.isInitialized) return
        val y = scroll.scrollY
        render()
        scroll.post { scroll.scrollTo(0, y) }
    }

    // chọn bàn phím bằng hộp thoại của Android không làm màn hình này "resume": cập nhật khi lấy lại tiêu điểm
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) refreshHome()
    }

    @Deprecated("Activity API")
    override fun onBackPressed() {
        if (page != null) { page = null; render(); scroll.post { scroll.scrollTo(0, homeScroll) } }
        else @Suppress("DEPRECATION") super.onBackPressed()
    }

    private fun open(id: String) {
        homeScroll = scroll.scrollY
        page = id
        render()
    }

    // ---------------- dựng khung ----------------
    private fun render() {
        prefs.sp.unregisterOnSharedPreferenceChangeListener(sizeSync)
        sizeBars = emptyList()
        learnedText = null
        card = null
        root.removeAllViews()
        val id = page
        val sec = groups.flatten().firstOrNull { it.id == id }
        if (sec != null) {
            // thanh tiêu đề trang con
            val bar = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6f), dp(6f), dp(16f), dp(6f))
            }
            bar.addView(TextView(this).apply {
                text = "‹"; textSize = 30f; setTextColor(cText)
                gravity = Gravity.CENTER
                setPadding(dp(12f), 0, dp(12f), dp(4f))
                background = ripple(0, dp(22f).toFloat())
                setOnClickListener { @Suppress("DEPRECATION") onBackPressed() }
            })
            bar.addView(TextView(this).apply {
                text = sec.title; textSize = 20f; setTextColor(cText); setTypeface(typeface, Typeface.BOLD)
            })
            root.addView(bar)
            // ô gõ thử ghim trên cùng: đổi cài đặt là thấy ngay tác dụng
            val tb = EditText(this).apply {
                hint = "Gõ thử ở đây, ví dụ: vieetj nam"
                minLines = 1; maxLines = 3; textSize = 16f
                setTextColor(cText); setHintTextColor(cSub)
                background = rounded(cCard, dp(14f).toFloat())
                setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
            }
            testBox = tb
            root.addView(tb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(16f), dp(2f), dp(16f), dp(6f))
            })
        } else testBox = null

        col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(4f), dp(16f), dp(32f))
        }
        scroll = ScrollView(this).apply { addView(col); isFillViewport = true }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        when (id) {
            null -> buildHome()
            "typing" -> buildTyping()
            "languages" -> buildLanguages()
            "shortcuts" -> buildShortcuts()
            "accuracy" -> buildAccuracy()
            "look" -> buildLook()
            "size" -> buildSize()
            "feedback" -> buildFeedback()
            "gestures" -> buildGestures()
            "emoji" -> buildEmoji()
            "stickers" -> buildStickers()
            "clipboard" -> buildClipboard()
            "tips" -> buildTips()
            "about" -> buildAbout()
            else -> { page = null; buildHome() }
        }
    }

    private fun rounded(color: Int, r: Float) = GradientDrawable().apply { setColor(color); cornerRadius = r }

    private fun ripple(color: Int, r: Float): RippleDrawable {
        val rc = if (dark) 0x33FFFFFF else 0x22000000
        return RippleDrawable(ColorStateList.valueOf(rc), if (color == 0) null else rounded(color, r), rounded(0xFFFFFFFF.toInt(), r))
    }

    /** góc bo theo vị trí trong nhóm: đầu nhóm bo trên, cuối nhóm bo dưới */
    private fun groupBg(first: Boolean, last: Boolean): RippleDrawable {
        val big = dp(22f).toFloat(); val small = dp(4f).toFloat()
        val t = if (first) big else small; val b = if (last) big else small
        val radii = floatArrayOf(t, t, t, t, b, b, b, b)
        val shape = GradientDrawable().apply { setColor(cCard); cornerRadii = radii }
        val mask = GradientDrawable().apply { setColor(0xFFFFFFFF.toInt()); cornerRadii = radii }
        return RippleDrawable(ColorStateList.valueOf(if (dark) 0x33FFFFFF else 0x22000000), shape, mask)
    }

    // ---------------- trang chính ----------------
    private fun imeEnabled(): Boolean =
        getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.any { it.packageName == packageName } == true

    private fun imeCurrent(): Boolean =
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/") == true

    private fun buildHome() {
        col.addView(TextView(this).apply {
            text = "Zeeboard"; textSize = 30f; setTextColor(cText); setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(8f), dp(20f), 0, dp(4f))
        })
        col.addView(TextView(this).apply {
            text = "Bàn phím tiếng Việt cho ngón tay to · không có quyền Internet"
            textSize = 14f; setTextColor(cSub)
            setPadding(dp(8f), 0, 0, dp(16f))
        })

        // hướng dẫn bật bàn phím: hiện dấu ✓ khi xong từng bước
        val enabled = imeEnabled(); val current = imeCurrent()
        val guide = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cCard, dp(22f).toFloat())
            setPadding(dp(18f), dp(16f), dp(18f), dp(14f))
        }
        guide.addView(TextView(this).apply {
            text = if (enabled && current) "Zeeboard đã sẵn sàng" else "Bắt đầu dùng Zeeboard"
            textSize = 17f; setTextColor(cText); setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dp(8f))
        })
        guide.addView(step(1, "Bật Zeeboard trong cài đặt bàn phím của Android", enabled,
            "Android sẽ hiện cảnh báo chung cho mọi bàn phím; Zeeboard không gửi dữ liệu đi đâu.") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        guide.addView(step(2, "Chọn Zeeboard làm bàn phím đang dùng", current, null) {
            getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
        })
        guide.addView(step(3, "Gõ thử và chỉnh theo ý bạn", false,
            "Mở một mục bên dưới, gõ ở ô trên cùng: bật / tắt là bàn phím đổi ngay.") { open("typing") })
        col.addView(guide)

        for (g in groups) {
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            g.forEachIndexed { i, sec -> box.addView(sectionRow(sec, i == 0, i == g.size - 1)) }
            col.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(18f)
            })
        }
    }

    private fun step(n: Int, label: String, done: Boolean, sub: String?, action: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8f), 0, dp(8f))
            background = ripple(0, dp(10f).toFloat())
            setOnClickListener { action() }
        }
        row.addView(TextView(this).apply {
            text = if (done) "✓" else n.toString()
            textSize = 14f; gravity = Gravity.CENTER
            setTextColor(if (done) 0xFFFFFFFF.toInt() else cAccent)
            setTypeface(typeface, Typeface.BOLD)
            background = rounded(if (done) cGood else cIconBg, dp(14f).toFloat())
        }, LinearLayout.LayoutParams(dp(28f), dp(28f)))
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12f), 0, 0, 0) }
        texts.addView(TextView(this).apply {
            text = label; textSize = 15f; setTextColor(if (done) cSub else cText)
        })
        if (sub != null && !done) texts.addView(TextView(this).apply { text = sub; textSize = 12.5f; setTextColor(cSub) })
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (!done) row.addView(TextView(this).apply { text = "›"; textSize = 22f; setTextColor(cSub) })
        return row
    }

    private fun themeName(v: String) = when (v) { "light" -> "Sáng"; "dark" -> "Tối"; else -> "Theo hệ thống" }

    /** dòng tóm tắt dưới tên mục: thấy ngay cài đặt chính mà không cần mở */
    private fun summary(id: String): String? = when (id) {
        "typing" -> listOf(if (prefs.method == "vni") "VNI" else "Telex",
            if (prefs.newToneStyle) "dấu kiểu mới" else "dấu kiểu cũ",
            Langs.name(prefs.language)).joinToString(" · ")
        "accuracy" -> listOf(if (prefs.on("smartTouch")) "Nhận phím thông minh" else null,
            if (prefs.on("autocorrect")) "tự sửa" else null).filterNotNull().joinToString(" · ").ifEmpty { "Đang tắt" }
        "look" -> "App: ${themeName(prefs.appTheme)} · Bàn phím: ${themeName(prefs.kbTheme)}"
        "size" -> "Cao ${prefs.heightPercent}% · rộng ${prefs.widthPercent}%" + (if (prefs.bottomPadDp > 0) " · nâng ${prefs.bottomPadDp} dp" else "") +
            " · tách đôi " + when (prefs.splitMode) { "on" -> "bật"; "off" -> "tắt"; else -> "tự động" }
        "feedback" -> listOf(if (prefs.on("vibrate")) "Rung ${listOf("nhẹ", "vừa", "mạnh")[prefs.vibrateLevel.coerceIn(0, 2)]}" else "Không rung",
            if (prefs.on("sound")) "có tiếng" else "không tiếng").joinToString(" · ")
        "emoji" -> when (prefs.emojiLevel) {
            vn.zeeboard.ui.EmojiCompat.WIDE -> "Tương thích rộng nhất"
            vn.zeeboard.ui.EmojiCompat.IOS18 -> "iOS 18 / Android 15"
            else -> "Mới nhất"
        } + " · màu da " + vn.zeeboard.ui.SkinTone.apply("👍", prefs.skinTone)
        "stickers" -> if (!prefs.on("stickers")) "Đang tắt" else
            "Kiểu mặc định: " + (vn.zeeboard.sticker.StickerMaker.STYLES.firstOrNull { it.first == prefs.stickerStyle }?.second ?: "Đường viền")
        "clipboard" -> if (prefs.on("clipboard")) "Đang bật" else "Đang tắt"
        "languages" -> prefs.languages.joinToString(" · ") { Langs.name(it) }
        "shortcuts" -> vn.zeeboard.engine.Shortcuts.parse(prefs.sp.getString("shortcuts", "")).let { l ->
            if (l.isEmpty()) "Chưa có (vd. ss gõ nhanh → ß, ko → không)"
            else l.take(3).joinToString(" · ") { "${it.trigger} → ${it.replace}" } + if (l.size > 3) " …" else ""
        }
        "about" -> "Phiên bản " + (try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "" })
        else -> null
    }

    private fun sectionRow(sec: Section, first: Boolean, last: Boolean): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(68f)
            setPadding(dp(18f), dp(12f), dp(14f), dp(12f))
            background = groupBg(first, last)
            setOnClickListener { open(sec.id) }
        }
        row.addView(TextView(this).apply {
            text = sec.icon; textSize = 15f; gravity = Gravity.CENTER
            setTextColor(cAccent); setTypeface(typeface, Typeface.BOLD)
            background = rounded(cIconBg, dp(18f).toFloat())
        }, LinearLayout.LayoutParams(dp(36f), dp(36f)))
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16f), 0, dp(8f), 0) }
        texts.addView(TextView(this).apply { text = sec.title; textSize = 16.5f; setTextColor(cText) })
        summary(sec.id)?.let { s -> texts.addView(TextView(this).apply { text = s; textSize = 13f; setTextColor(cSub) }) }
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply { text = "›"; textSize = 22f; setTextColor(cSub) })
        return row.also {
            it.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = if (last) 0 else dp(2f)
            }
        }
    }

    // ---------------- các thành phần của trang con ----------------
    private var card: LinearLayout? = null

    /** mở một thẻ mới (khối bo tròn) để chứa các tuỳ chọn liền nhau */
    private fun block(title: String? = null) {
        if (title != null) col.addView(TextView(this).apply {
            text = title; textSize = 14f; setTextColor(cAccent); setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(8f), dp(18f), 0, dp(8f))
        })
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cCard, dp(20f).toFloat())
            setPadding(dp(16f), dp(6f), dp(16f), dp(6f))
        }
        col.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            if (title == null) topMargin = dp(12f)
        })
        card = c
    }

    private fun target(): LinearLayout = card ?: col

    private fun note(s: String) = target().addView(TextView(this).apply {
        text = s; textSize = 13f; setTextColor(cSub)
        setPadding(0, dp(2f), 0, dp(8f))
    })

    private fun label(s: String) = target().addView(TextView(this).apply {
        text = s; textSize = 15f; setTextColor(cText)
        setPadding(0, dp(10f), 0, dp(2f))
    })

    private fun button(s: String, action: () -> Unit) = target().addView(TextView(this).apply {
        text = s; textSize = 15f; setTextColor(cAccent); gravity = Gravity.CENTER_VERTICAL
        minHeight = dp(44f)
        background = ripple(0, dp(10f).toFloat())
        setOnClickListener { action() }
    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

    private val switches = HashMap<String, Switch>()

    /** công tắc bị khoá (Prefs.forcedOn): hiện bật, mờ đi, không bấm được; hết khoá thì về giá trị bạn đã chọn */
    private fun refreshSwitch(key: String) {
        val sw = switches[key] ?: return
        val t = Prefs.TOGGLES.firstOrNull { it.key == key } ?: return
        val forced = prefs.forcedOn(key)
        sw.tag = true // đang cập nhật từ code: không ghi vào cài đặt
        sw.isChecked = forced || prefs.on(key)
        sw.tag = null
        sw.isEnabled = t.available && !forced
        sw.alpha = if (forced) 0.45f else 1f
    }

    /** công tắc cho một tuỳ chọn trong Prefs.TOGGLES */
    private fun toggle(key: String) {
        val t = Prefs.TOGGLES.firstOrNull { it.key == key } ?: return
        val sw = Switch(this).apply {
            text = t.label
            textSize = 15.5f
            setTextColor(cText)
            isChecked = prefs.on(t.key)
            isEnabled = t.available
            minHeight = dp(52f)
            setPadding(0, dp(6f), 0, dp(6f))
            setOnCheckedChangeListener { b, v ->
                if (b.tag != null) return@setOnCheckedChangeListener
                prefs.set(t.key, v)
                // bật bố cục Gboard thì công tắc phím , . khoá ở bật
                if (t.key == "gboardLayout") refreshSwitch("punctKeys")
            }
        }
        switches[key] = sw
        target().addView(sw)
        refreshSwitch(key)
    }

    private fun seek(label: String, min: Int, max: Int, value: Int, unit: String, onChange: (Int) -> Unit): SeekBar {
        val tv = TextView(this).apply { textSize = 15f; setTextColor(cText); text = "$label: $value$unit"; setPadding(0, dp(10f), 0, 0) }
        target().addView(tv)
        val sb = SeekBar(this).apply {
            this.max = max - min
            progress = value - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    tv.text = "$label: ${p + min}$unit"
                    if (fromUser) onChange(p + min)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        target().addView(sb)
        return sb
    }

    private var radioId = 1000

    private fun radios(options: List<Pair<String, String>>, selected: String, vertical: Boolean = false, onPick: (String) -> Unit) {
        val g = RadioGroup(this).apply { orientation = if (vertical) RadioGroup.VERTICAL else RadioGroup.HORIZONTAL }
        val base = radioId; radioId += options.size
        options.forEachIndexed { i, (key, lbl) ->
            val rb = RadioButton(this).apply { text = lbl; id = base + i; textSize = 15f; setTextColor(cText); minHeight = dp(44f) }
            g.addView(rb)
            if (key == selected) g.check(rb.id)
        }
        g.setOnCheckedChangeListener { _, id -> if (id - base in options.indices) onPick(options[id - base].first) }
        target().addView(g)
    }

    private fun updateLearned() {
        learnedText?.text = "Đã học ${TouchModel.totalSamples(prefs.sp)} lần chạm của bạn (chỉ lưu vị trí chạm, lưu trên máy)."
    }

    // ---------------- trang con ----------------
    private fun buildShortcuts() {
        val list = vn.zeeboard.engine.Shortcuts.parse(prefs.sp.getString("shortcuts", "")).toMutableList()
        fun save() {
            prefs.sp.edit().putString("shortcuts", vn.zeeboard.engine.Shortcuts.encode(list)).apply()
            page = "shortcuts"; render()
        }
        block("Thêm gõ tắt")
        val trig = EditText(this).apply {
            hint = "Gõ (các phím bấm, vd. ss, ko, dc)"; textSize = 16f; setTextColor(cText); setHintTextColor(cSub)
            isSingleLine = true
            // ô này nhận đúng phím bấm: không bỏ dấu, không gõ tắt
            privateImeOptions = "vn.zeeboard.raw"
        }
        val rep = EditText(this).apply {
            hint = "Thay bằng (vd. ß, không, được)"; textSize = 16f; setTextColor(cText); setHintTextColor(cSub)
            isSingleLine = true
            privateImeOptions = "vn.zeeboard.noShortcuts"
        }
        target().addView(trig); target().addView(rep)
        val instant = Switch(this).apply {
            text = "Thay ngay khi gõ xong (không chờ dấu cách)"; textSize = 15f; setTextColor(cText); minHeight = dp(48f); isChecked = true
        }
        val fast = Switch(this).apply {
            text = "Chỉ khi gõ nhanh (các phím cách nhau dưới ${prefs.fastMs} ms)"
            textSize = 15f; setTextColor(cText); minHeight = dp(48f)
        }
        instant.setOnCheckedChangeListener { _, v -> fast.isEnabled = v; if (!v) fast.isChecked = false }
        target().addView(instant); target().addView(fast)
        button("＋ Thêm") {
            val a = trig.text.toString().trim(); val b = rep.text.toString()
            if (a.isEmpty() || b.isEmpty() || a.any { it.isWhitespace() }) {
                Toast.makeText(this, "Nhập phím gõ (liền, không dấu cách) và chữ thay thế", Toast.LENGTH_SHORT).show()
                return@button
            }
            list.removeAll { it.trigger.equals(a, ignoreCase = true) }
            list.add(0, vn.zeeboard.engine.Shortcut(a, b, instant.isChecked, fast.isChecked && instant.isChecked))
            save()
        }
        button("＋ Thêm mẫu: ss gõ nhanh → ß, gõ chậm vẫn là ss") {
            list.removeAll { it.trigger == "ss" }
            list.add(0, vn.zeeboard.engine.Shortcut("ss", "ß", instant = true, fast = true))
            save()
        }
        note("\"Thay ngay\": vừa gõ xong là thay, kể cả giữa từ (ss → ß). Tắt đi thì chỉ thay khi cả từ đúng bằng phím gõ rồi bấm cách (ko → không). \"Chỉ khi gõ nhanh\": gõ liền tay mới thay, gõ chậm thì giữ nguyên. Gõ tắt không chạy trong ô mật khẩu.")
        block("Tốc độ gõ nhanh")
        seek("Các phím cách nhau tối đa", Prefs.FAST_MIN, Prefs.FAST_MAX, prefs.fastMs, " ms") { v ->
            val r = (v + 5) / 10 * 10 // làm tròn 10 ms
            prefs.fastMs = r
            fast.text = "Chỉ khi gõ nhanh (các phím cách nhau dưới $r ms)"
        }
        note("Kéo sang trái: phải gõ thật nhanh mới thay (khó kích hoạt nhầm). Kéo sang phải: gõ chậm hơn vẫn thay. Mặc định 250 ms. Áp dụng cho mọi gõ tắt có bật \"Chỉ khi gõ nhanh\".")
        block("Danh sách (${list.size})")
        if (list.isEmpty()) note("Chưa có gõ tắt nào.")
        for (s in list) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(52f) }
            row.addView(TextView(this).apply {
                text = "${s.trigger}  →  ${s.replace}"; textSize = 16f; setTextColor(cText)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(TextView(this).apply {
                text = listOfNotNull(if (s.instant) "thay ngay" else "khi bấm cách", if (s.fast) "gõ nhanh" else null).joinToString(" · ")
                textSize = 12.5f; setTextColor(cSub); setPadding(dp(8f), 0, dp(8f), 0)
            })
            row.addView(TextView(this).apply {
                text = "Xoá"; textSize = 15f; setTextColor(0xFFFF453A.toInt()); setPadding(dp(10f), dp(10f), dp(4f), dp(10f))
                setOnClickListener { list.remove(s); save() }
            })
            target().addView(row)
        }
    }

    private fun buildLanguages() {
        block("Ngôn ngữ dùng trên bàn phím")
        val chosen = prefs.languages.toMutableList()
        for (code in Langs.ALL) {
            target().addView(android.widget.CheckBox(this).apply {
                text = Langs.name(code) + "  ·  " + Langs.hint(code)
                textSize = 15.5f; setTextColor(cText); minHeight = dp(52f)
                isChecked = code in chosen
                setOnCheckedChangeListener { b, v ->
                    if (v) { if (code !in chosen) chosen.add(code) }
                    else if (chosen.size > 1) chosen.remove(code)
                    else { b.isChecked = true; Toast.makeText(this@SettingsActivity, "Cần ít nhất một ngôn ngữ", Toast.LENGTH_SHORT).show() }
                    prefs.languages = Langs.ALL.filter { it in chosen }
                    if (prefs.language !in prefs.languages) prefs.language = prefs.languages.first()
                }
            })
        }
        note("Trên bàn phím, chạm nút ngôn ngữ (VI, EN…) ở thanh trên cùng để hiện bảng chọn ngôn ngữ soạn thảo. Tiếng Việt có bỏ dấu Telex / VNI; các ngôn ngữ khác giữ lâu một chữ để ra chữ có dấu (ä ö ü ß, é è ç…).")
    }

    private fun buildTyping() {
        block("Kiểu gõ")
        radios(listOf("telex" to "Telex", "vni" to "VNI"), prefs.method) { prefs.method = it }
        radios(listOf("old" to "Dấu kiểu cũ (hòa, thủy)", "new" to "Kiểu mới (hoà, thuỷ)"),
            if (prefs.newToneStyle) "new" else "old", vertical = true) { prefs.newToneStyle = it == "new" }
        block("Ngôn ngữ đang soạn")
        radios(prefs.languages.map { it to Langs.name(it) }, prefs.language, vertical = true) { prefs.language = it }
        note("Đổi nhanh: chạm nút VI / EN… trên thanh trên cùng của bàn phím. Thêm tiếng Đức, tiếng Pháp ở mục Ngôn ngữ.")
        block("Teencode và tiếng Anh (có sẵn, luôn bật)")
        note("Teencode: z thay d / gi (zuwx → zữ, zij → zị); gi, d, r, z đều là phụ âm đầu (giwax → giữa). Gõ w hai lần ra chữ w: ww → w. Kéo dài chữ: đóoooo, ừuuu, lắmmmm.")
        note("Từ tiếng Anh trùng phím với chữ Việt thì theo Telex: gõ một lần ra chữ Việt, gõ đôi phím dấu ra từ Anh (test → tét, tesst → test; off → of, offf → off; pass → pas, passs → pass). Từ không trùng chữ Việt (user, code, merge…) thì giữ nguyên. Bàn phím tự học những lần anh đổi lại.")
        toggle("suggestBar")
        note("Ví dụ đang hiện \"tét\" thì thanh trên hiện \"test\": chạm vào để dùng. Tắt thì thanh công cụ luôn gọn; bàn phím vẫn học bình thường.")
        button("Quên các từ đã ghi nhớ") {
            prefs.sp.edit().remove("enWords").remove("viWords").apply()
            Toast.makeText(this, "Đã xoá", Toast.LENGTH_SHORT).show()
        }
    }

    private fun buildAccuracy() {
        block("Nhận phím")
        toggle("smartTouch")
        note("Phóng to vùng chạm của phím hay được gõ tiếp theo. Tắt đi thì bàn phím nhận đúng theo ô phím vẽ trên màn hình.")
        toggle("learnTouch")
        learnedText = TextView(this).apply { textSize = 13f; setTextColor(cSub); setPadding(0, dp(2f), 0, dp(4f)) }
        target().addView(learnedText)
        updateLearned()
        button("Xoá dữ liệu đã học, bắt đầu lại") { TouchModel.clearAll(prefs.sp); updateLearned() }
        block("Tự sửa")
        toggle("autocorrect")
        note("Chỉ sửa khi từ vừa gõ không phải tiếng Việt và ngón tay chạm lệch sang phím bên cạnh. Sửa sai thì bấm xoá ngay: chữ gốc quay lại và từ đó sẽ không bị sửa nữa. Không đụng tới từ tiếng Anh thông dụng, ok, ko, dc… và chữ viết hoa toàn bộ.")
    }

    private fun buildLook() {
        val opts = listOf("system" to "Hệ thống", "light" to "Sáng", "dark" to "Tối")
        block("Giao diện app")
        radios(opts, prefs.appTheme) {
            prefs.appTheme = it
            recreate()  // đổi màu màn hình cài đặt ngay
        }
        block("Giao diện bàn phím")
        themeGrid()
        note("\"Hệ thống\": bàn phím sáng / tối theo chế độ của máy. Gõ thử ở ô trên cùng để xem ngay.")
        if (prefs.kbTheme == "custom") buildCustomTheme()
        block("Hiệu ứng")
        toggle("gboardLayout"); toggle("punctKeys"); toggle("bubble"); toggle("keyShadow"); toggle("animations")
    }

    // ---------------- theme bàn phím ----------------
    private val pickImage = 7301

    /** dựng lại trang mà giữ chỗ đang cuộn */
    private fun rerender() {
        val y = scroll.scrollY
        render()
        scroll.post { scroll.scrollTo(0, y) }
    }

    private fun customTheme(): KbTheme = KbThemes.custom(prefs.themeBg, prefs.themeKey,
        if (prefs.themeImage) KbThemes.loadImage(this) else null, prefs.themeDim, prefs.themeCrop, prefs.kbAspect)

    /** ô xem trước: nền, 3 hàng phím nhỏ, phím cách; "system" vẽ nửa sáng nửa tối */
    private fun themePreview(t: KbTheme, t2: KbTheme? = null) = object : View(this) {
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val r = android.graphics.RectF()
        override fun onDraw(c: android.graphics.Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val clip = android.graphics.Path().apply { addRoundRect(0f, 0f, w, h, dp(10f).toFloat(), dp(10f).toFloat(), android.graphics.Path.Direction.CW) }
            c.save(); c.clipPath(clip)
            fun one(th: KbTheme, x0: Float, x1: Float) {
                c.save(); c.clipRect(x0, 0f, x1, h)
                val img = th.image
                if (img != null) {
                    val src = android.graphics.Rect()
                    KbThemes.region(img.width, img.height, w / h, th.crop).round(src)
                    c.drawBitmap(img, src, android.graphics.RectF(0f, 0f, w, h), p)
                    if (th.dim > 0) c.drawColor(th.dim shl 24)
                } else c.drawColor(th.bg)
                val gap = w * 0.025f
                val kw = (w - gap * 11) / 10; val kh = (h - gap * 5) / 4.4f
                for (row in 0 until 4) {
                    val y = gap + row * (kh + gap) + kh * 0.4f
                    if (row < 3) for (i in 0 until 10) {
                        val x = gap + i * (kw + gap)
                        p.color = if (row == 2 && (i == 0 || i == 9)) th.func else th.key
                        r.set(x, y, x + kw, y + kh); c.drawRoundRect(r, kh * 0.18f, kh * 0.18f, p)
                    } else {
                        p.color = th.func; r.set(gap, y, gap + kw * 2, y + kh); c.drawRoundRect(r, kh * 0.18f, kh * 0.18f, p)
                        p.color = th.key; r.set(gap * 2 + kw * 2, y, w - gap * 2 - kw * 2, y + kh); c.drawRoundRect(r, kh * 0.18f, kh * 0.18f, p)
                        p.color = th.func; r.set(w - gap - kw * 2, y, w - gap, y + kh); c.drawRoundRect(r, kh * 0.18f, kh * 0.18f, p)
                    }
                }
                c.restore()
            }
            if (t2 == null) one(t, 0f, w) else { one(t, 0f, w / 2); one(t2, w / 2, w) }
            c.restore()
        }
    }

    /** lưới theme: Hệ thống, Sáng, Tối, các theme có sẵn, Tự chọn; chạm để dùng */
    private fun themeGrid() {
        val items = listOf(Triple("system", "Hệ thống", KbThemes.LIGHT to KbThemes.DARK)) +
            KbThemes.all().map { Triple(it.id, it.name, it to null) } +
            Triple("custom", "Tự chọn", customTheme() to null)
        val cols = 3
        var row: LinearLayout? = null
        items.forEachIndexed { i, (id, name, th) ->
            if (i % cols == 0) {
                row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                target().addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8f) })
            }
            val sel = prefs.kbTheme == id
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
                background = GradientDrawable().apply {
                    cornerRadius = dp(14f).toFloat()
                    setStroke(dp(2.5f), if (sel) cAccent else 0)
                }
                contentDescription = name
                setOnClickListener { if (!sel) { prefs.kbTheme = id; rerender() } }
            }
            cell.addView(themePreview(th.first, th.second), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(58f)))
            cell.addView(TextView(this).apply {
                text = name; textSize = 13f; gravity = Gravity.CENTER
                setTextColor(if (sel) cAccent else cText)
                setPadding(0, dp(4f), 0, dp(2f))
            })
            row!!.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (i % cols != 0) leftMargin = dp(6f)
            })
        }
        val rest = items.size % cols
        if (rest != 0) repeat(cols - rest) { row?.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { leftMargin = dp(6f) }) }
    }

    /** bảng màu: chạm một ô để chọn, ô đang chọn có viền xanh */
    private fun swatches(cur: Int, pick: (Int) -> Unit) {
        val per = 6
        var row: LinearLayout? = null
        KbThemes.PALETTE.forEachIndexed { i, c ->
            if (i % per == 0) {
                row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                target().addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40f)).apply { topMargin = dp(6f) })
            }
            row!!.addView(View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(c)
                    setStroke(if (c == cur) dp(3f) else dp(1f), if (c == cur) cAccent else 0x33808080)
                }
                contentDescription = String.format("#%06X", c and 0xFFFFFF)
                setOnClickListener { pick(c) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                leftMargin = dp(5f); rightMargin = dp(5f)
            })
        }
    }

    private fun buildCustomTheme() {
        block("Tự chọn")
        label("Màu phím")
        swatches(prefs.themeKey) { prefs.themeKey = it; rerender() }
        label(if (prefs.themeImage) "Màu nền (đang dùng ảnh nền)" else "Màu nền")
        swatches(prefs.themeBg) { prefs.themeBg = it; prefs.themeImage = false; rerender() }
        note("Chữ trên phím và thanh công cụ tự đổi trắng / đen cho dễ đọc.")
        block("Ảnh nền")
        button(if (prefs.themeImage) "Đổi ảnh nền" else "Chọn ảnh nền") {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "image/*" }
            try { startActivityForResult(i, pickImage) } catch (e: Exception) {
                Toast.makeText(this, "Máy không có trình chọn ảnh", Toast.LENGTH_LONG).show()
            }
        }
        if (prefs.themeImage) {
            button("Chỉnh khung ảnh (kéo, phóng to, thu nhỏ)") { openCropEditor() }
            seek("Làm tối ảnh", 0, 80, prefs.themeDim, " %") { prefs.themeDim = it }
            button("Bỏ ảnh nền") { prefs.themeImage = false; KbThemes.removeImage(this); rerender() }
        }
        note("Ảnh được thu nhỏ và lưu trong app, không gửi đi đâu. Phím hơi trong để thấy ảnh.")
    }

    /** khung chỉnh ảnh nền đang mở (để test và để đóng khi rời trang) */
    internal var cropDialog: android.app.Dialog? = null

    /** màn hình chỉnh khung ảnh nền: kéo để dời, hai ngón để phóng; Xong mới lưu */
    internal fun openCropEditor() {
        val img = KbThemes.loadImage(this) ?: return
        val cv = vn.zeeboard.ui.CropView(this, img, prefs.kbAspect, prefs.themeCrop, prefs.themeDim.coerceIn(0, 80) * 255 / 100)
        val d = android.app.Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF000000.toInt())
        }
        box.addView(TextView(this).apply {
            text = "Chỉnh khung ảnh"; textSize = 18f; setTextColor(0xFFFFFFFF.toInt()); setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(20f), dp(18f), dp(20f), dp(2f))
        })
        box.addView(TextView(this).apply {
            text = "Kéo một ngón để dời ảnh, dùng hai ngón để phóng to / thu nhỏ. Khung sáng là bàn phím."
            textSize = 13.5f; setTextColor(0xFFC8C8CC.toInt())
            setPadding(dp(20f), 0, dp(20f), dp(6f))
        })
        box.addView(cv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12f), dp(8f), dp(12f), dp(16f))
        }
        fun btn(label: String, main: Boolean, act: () -> Unit) = bar.addView(TextView(this).apply {
            text = label; textSize = 16f; gravity = Gravity.CENTER
            setTextColor(if (main) 0xFFFFFFFF.toInt() else 0xFFE0E0E5.toInt())
            background = rounded(if (main) cAccent else 0xFF2C2C2E.toInt(), dp(12f).toFloat())
            minHeight = dp(48f)
            setOnClickListener { act() }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(4f); rightMargin = dp(4f) })
        btn("Đặt lại", false) { cv.set(vn.zeeboard.ui.BgCrop()) }
        btn("Huỷ", false) { d.dismiss() }
        btn("Xong", true) {
            prefs.themeCrop = cv.crop
            d.dismiss()
            rerender()
        }
        box.addView(bar)
        d.setContentView(box)
        d.setOnDismissListener { if (cropDialog === d) cropDialog = null }
        cropDialog = d
        d.show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != pickImage || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        Toast.makeText(this, "Đang lưu ảnh…", Toast.LENGTH_SHORT).show()
        Thread {
            val ok = KbThemes.saveImage(this, uri)
            runOnUiThread {
                // lưu xong mà màn hình đã đóng (thoát ra, xoay máy): ảnh đã lưu, chỉ không mở khung chỉnh trên màn hình cũ
                if (isFinishing || isDestroyed) {
                    if (ok) prefs.sp.edit().putBoolean("themeImage", true).putString("kbTheme", "custom")
                        .putFloat("themeCropX", 0.5f).putFloat("themeCropY", 0.5f).putFloat("themeCropZoom", 1f)
                        .putLong("themeStamp", System.currentTimeMillis()).apply()
                    return@runOnUiThread
                }
                if (ok) {
                    // đổi cả dấu thời gian: bàn phím đang mở (ô gõ thử) nạp lại ảnh mới ngay
                    prefs.sp.edit().putBoolean("themeImage", true).putString("kbTheme", "custom")
                        .putLong("themeStamp", System.currentTimeMillis()).apply()
                    prefs.themeCrop = vn.zeeboard.ui.BgCrop() // ảnh mới: khung về giữa ảnh
                    rerender()
                    openCropEditor()
                } else Toast.makeText(this, "Không đọc được ảnh này", Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private var sizeBars: List<Triple<String, SeekBar, Int>> = emptyList()
    private val sizeSync = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        val (k, bar, min) = sizeBars.firstOrNull { it.first == key } ?: return@OnSharedPreferenceChangeListener
        val def = when (k) { "heightPercent" -> 100; "widthPercent" -> 100; else -> 0 }
        val v = sp.getInt(k, def) - min
        if (bar.progress != v) bar.progress = v
    }

    private fun buildSize() {
        block()
        button("Kéo thả để chỉnh ngay trên bàn phím") {
            val tb = testBox ?: return@button
            tb.requestFocus()
            getSystemService(InputMethodManager::class.java)?.showSoftInput(tb, 0)
            // báo cho bàn phím mở chế độ kéo thả (bàn phím nhận qua cài đặt chung của app)
            tb.postDelayed({ prefs.sp.edit().putLong("resizeRequest", System.currentTimeMillis()).apply() }, 350)
        }
        note("Trên bàn phím cũng mở được: chạm biểu tượng ↕ trên thanh trên cùng. Kéo nút xanh phía trên để cao/thấp, hai bên để rộng/hẹp, nút giữa để đẩy cả bàn phím lên cao hoặc sang trái/phải.")
        block("Tách đôi bàn phím (máy tính bảng, màn ngang)")
        radios(listOf("auto" to "Tự động", "on" to "Luôn tách", "off" to "Không tách"), prefs.splitMode) { prefs.splitMode = it }
        note("Tách bàn phím làm hai nửa sát hai mép để gõ bằng hai ngón cái. \"Tự động\": chỉ tách khi máy tính bảng (hoặc điện thoại gập mở ra) đang để màn hình ngang.")
        block("Chỉnh bằng thanh trượt")
        val hBar = seek("Chiều cao phím", KeyboardView.MIN_PCT, KeyboardView.MAX_PCT, prefs.heightPercent, "%") { prefs.heightPercent = it }
        val wBar = seek("Độ rộng bàn phím", KeyboardView.MIN_WIDTH, 100, prefs.widthPercent, "%") { prefs.widthPercent = it }
        val sBar = seek("Vị trí ngang (-100 trái, 0 giữa, 100 phải)", -100, 100, prefs.shiftPercent, "") { prefs.shiftPercent = it }
        val pBar = seek("Nâng bàn phím lên cao", 0, KeyboardView.MAX_PAD, prefs.bottomPadDp, " dp") { prefs.bottomPadDp = it }
        button("Về mặc định") {
            prefs.heightPercent = KeyboardView.DEFAULT_PCT
            prefs.widthPercent = 100
            prefs.shiftPercent = 0
            prefs.bottomPadDp = 0
            hBar.progress = KeyboardView.DEFAULT_PCT - KeyboardView.MIN_PCT
            wBar.progress = 100 - KeyboardView.MIN_WIDTH
            sBar.progress = 100
            pBar.progress = 0
        }
        // bàn phím kéo thả xong thì thanh trượt ở đây cập nhật theo
        sizeBars = listOf(
            Triple("heightPercent", hBar, KeyboardView.MIN_PCT), Triple("widthPercent", wBar, KeyboardView.MIN_WIDTH),
            Triple("shiftPercent", sBar, -100), Triple("bottomPadDp", pBar, 0),
        )
        prefs.sp.registerOnSharedPreferenceChangeListener(sizeSync)
    }

    private fun buildFeedback() {
        block("Rung")
        toggle("vibrate")
        radios(listOf("0" to "Nhẹ", "1" to "Vừa", "2" to "Mạnh"), prefs.vibrateLevel.toString()) { prefs.vibrateLevel = it.toInt() }
        block("Âm thanh")
        toggle("sound")
    }

    private fun buildGestures() {
        block("Phím")
        toggle("longPress"); toggle("capsLock"); toggle("spaceCursor")
        block("Câu chữ")
        toggle("autoCap"); toggle("doubleSpace"); toggle("autoReturn")
    }

    private fun buildEmoji() {
        block("Tìm kiếm")
        toggle("emojiSearch")
        block("Gửi không bị ô vuông")
        note("Emoji gửi đi phải hiện được trên máy người nhận. Chọn máy cũ nhất bạn hay nhắn tới:")
        val opts = listOf(
            vn.zeeboard.ui.EmojiCompat.LATEST.toString() to "Mới nhất: iPhone iOS 18.4+, Android 16+",
            vn.zeeboard.ui.EmojiCompat.IOS18.toString() to "iPhone iOS 18, Android 15 trở lên",
            vn.zeeboard.ui.EmojiCompat.WIDE.toString() to "Rộng nhất: iPhone iOS 14.5+, Android 12+",
        )
        radios(opts, prefs.emojiLevel.toString(), vertical = true) { prefs.emojiLevel = it.toInt() }
        block("Màu da mặc định")
        radios((0..5).map { it.toString() to vn.zeeboard.ui.SkinTone.apply("👍", it) }, prefs.skinTone.toString()) {
            prefs.skinTone = it.toInt()
        }
        note("Cũng đổi được bằng cách giữ lâu emoji bàn tay, người.")
    }

    private fun buildStickers() {
        block()
        toggle("stickers"); toggle("stickerBtn")
        block("Tạo sticker")
        note("Trong khung Sticker bấm \"＋ Tạo\", chọn ảnh: Zeeboard tự tách người / vật khỏi nền (như Messenger), rồi chọn Gốc / Đường viền / Đầy đủ. Chọn video thì 8 giây đầu tự thành GIF động. Mọi thứ làm ngay trên bàn phím, dùng được cả trong bong bóng chat.")
        label("Kiểu sticker mặc định")
        radios(vn.zeeboard.sticker.StickerMaker.STYLES.sortedBy { if (it.first == "outline") 0 else 1 }, prefs.stickerStyle) { prefs.stickerStyle = it }
        toggle("stickerQuick")
        note("Bật: chọn ảnh xong là sticker được lưu ngay theo kiểu mặc định, không cần bấm Lưu.")
        button("Tạo sticker từ thư viện ảnh") {
            startActivity(Intent(this, vn.zeeboard.sticker.StickerImportActivity::class.java)
                .putExtra(vn.zeeboard.sticker.StickerImportActivity.EXTRA_SOURCE, vn.zeeboard.sticker.StickerImportActivity.SOURCE_GALLERY))
        }
        note("Tách nền chạy ngay trong máy bằng Google Play services, ảnh không gửi đi đâu. Cũng có thể Chia sẻ ảnh / video từ app khác → \"Thêm vào sticker Zeeboard\".")
    }

    private fun buildClipboard() {
        block()
        toggle("clipboard")
        note("Lưu những chữ bạn đã sao chép để dán lại nhanh (nút bảng nhớ trên thanh công cụ). Ảnh vừa sao chép cũng gửi được từ đây, ảnh không được lưu lại. Không lưu khi đang ở ô mật khẩu, không lưu nội dung app đánh dấu là nhạy cảm. Chỉ lưu trên máy.")
    }

    private fun buildTips() {
        block()
        note("• Giữ phím cách rồi kéo để di con trỏ.\n• Vuốt sang trái từ phím xoá để xoá cả từ.\n• Giữ lâu nguyên âm để chọn â, ă, ơ, ư và dấu.\n• Chạm vào ô chat khi đang ở emoji / sticker là về bàn phím chữ.\n• Trong khung emoji, giữ lâu một emoji để xem tên tiếng Việt, hoặc chọn màu da.\n• Bấm xoá ngay sau khi bàn phím tự sửa để lấy lại chữ đã gõ.")
    }

    private fun buildAbout() {
        block("Quyền riêng tư")
        note("Zeeboard không có quyền Internet: những gì bạn gõ không rời khỏi máy. Bàn phím chỉ xin quyền rung và quyền xem ảnh / video (để tạo sticker, chỉ đọc). Tự động tắt hẳn trong ô mật khẩu.")
        block("Giới thiệu")
        note("Zeeboard " + (try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "" }) +
            "\nBàn phím tiếng Việt gõ chính xác cho ngón tay to.")
        block("Dữ liệu bên thứ ba")
        note("Từ điển pinyin tiếng Trung được tạo từ CC-CEDICT (MDBG, www.mdbg.net/chinese/dictionary?page=cc-cedict), cấp phép Creative Commons Attribution-ShareAlike 4.0 (CC BY-SA 4.0). Dữ liệu đã được rút gọn và sắp xếp lại; bản dữ liệu đi kèm cũng theo giấy phép CC BY-SA 4.0.")
    }
}
