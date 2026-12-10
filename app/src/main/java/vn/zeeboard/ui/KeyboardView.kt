package vn.zeeboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.MotionEvent
import android.view.View
import vn.zeeboard.touch.TouchModel
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Bàn phím vẽ tay theo phong cách iOS, kèm bộ nhận phím thông minh:
 * mỗi lần chạm chọn phím có điểm cao nhất = điểm vị trí (theo tay người dùng) + λ · điểm đoán chữ.
 */
@SuppressLint("ViewConstructor")
class KeyboardView(context: Context) : View(context) {

    interface Listener {
        /** c: ký tự đã theo chữ hoa/thường; keyChar: phím chữ thường; x, y: chỗ chạm */
        fun onLetter(c: Char, keyChar: Char, x: Float, y: Float)
        fun onText(s: String)
        fun onDelete()
        fun onDeleteWord()
        fun onSpace()
        fun onEnter()
        fun onCursorMove(dx: Int, dy: Int)
        fun onEmoji()
        fun onClipboard()
        fun onSettings()
        fun onHide()
        fun onLanguageToggle()
        fun onShiftManual()
        fun keyPriors(keys: List<Char>): DoubleArray?
        fun onSearchPick(emoji: String)
        fun onSearchClose()
        /** người dùng kéo thả xong kích thước / vị trí ngay trên bàn phím */
        fun onLayoutChosen(heightPct: Int, widthPct: Int, shiftPct: Int, bottomPadDp: Int, splitMode: String)
        /** chạm chữ gợi ý trên thanh công cụ (cách viết khác của từ đang gõ) */
        fun onSuggestion()
        /** chạm chữ thứ [index] trên thanh chọn chữ (tiếng Trung) */
        fun onCandidate(index: Int) {}
        /** nút sticker nhanh trên thanh công cụ */
        fun onStickerShortcut()
    }

    companion object {
        const val MIN_PCT = 70
        const val MAX_PCT = 140
        const val DEFAULT_PCT = 100
        const val MIN_WIDTH = 60
        /** đẩy bàn phím lên cao tối đa (dp) */
        const val MAX_PAD = 160
        /** nền bàn phím số (cửa sổ bàn phím tô cùng màu) */
        fun padBg(dark: Boolean) = if (dark) 0xFF1E1F25.toInt() else 0xFFECEDF4.toInt()
    }

    class Options {
        var bubble = true
        var shadow = true
        var animations = true
        var longPress = true
        var capsLock = true
        var spaceCursor = true
        var autoReturn = true
        var smartTouch = true
        var vibrate = true
        var vibrateLevel = 0
        var sound = false
        var heightPct = 100
        var bottomPadDp = 0
        /** độ rộng vùng phím, % chiều ngang màn hình (60..100) */
        var widthPct = 100
        /** vị trí ngang khi đã thu hẹp: -100 sát trái, 0 giữa, 100 sát phải */
        var shiftPct = 0
        var languageLabel = "Tiếng Việt"
        var langShort = "VI"
        var vnVariants = true
        /** ngôn ngữ soạn thảo: vi, en, de, fr (bố cục phím và chữ khi giữ lâu) */
        var lang = "vi"
        var enterLabel: String? = null
        var enterAccent = false
        var clipboardBtn = true
        var stickerBtn = true
        var dark = false
        /** tách bàn phím làm hai nửa (máy tính bảng / màn ngang) */
        var split = false
        /** hiện phím , . hai bên phím cách (kiểu Android); tắt: phím cách dài (kiểu iOS) */
        var punctKeys = true
        /** bộ màu (và ảnh nền) của bàn phím */
        var theme: KbTheme = KbThemes.LIGHT
        /** bố cục phím kiểu Gboard (trang số ?123, ký hiệu =\<); tắt: kiểu iOS */
        var gboardLayout = false
        /** cài đặt tách đôi: "auto" | "on" | "off" */
        var splitMode = "auto"
        /** máy tính bảng đang để ngang: chế độ "auto" sẽ tách */
        var autoSplit = false
        /** ô số / PIN / OTP: dùng bàn phím số lớn */
        var numpad = false
        /** ô số điện thoại: bàn phím số có + * # */
        var phonePad = false
        /** ô chỉ nhận số: bấm cách không tự quay về bàn chữ */
        var numericField = false
        /** EditorInfo.IME_ACTION_*: chọn biểu tượng cho phím xong của bàn phím số */
        var enterAction = 0
    }

    /** chữ gợi ý hiện giữa thanh công cụ khi đang gõ (vd. "test" khi màn hình đang là "tét"); null = không có */
    /** thanh chọn chữ Hán (tiếng Trung): thay cả thanh công cụ khi đang gõ pinyin; kéo ngang để xem thêm */
    var candidates: List<String> = emptyList()
        set(v) { field = v; candScroll = 0f; invalidate() }
    private var candScroll = 0f
    private var candWidth = 0f

    var suggestion: String? = null
        set(v) { if (field != v) { field = v; invalidate() } }

    enum class Shift { OFF, ONCE, LOCK }

    var listener: Listener? = null
    var options = Options()
    var touchModel: TouchModel? = null
    var page = Page.LETTERS
        private set
    var shift = Shift.OFF
        private set

    // chế độ tìm emoji: thanh trên cùng hiện ô tìm và kết quả
    var searchMode = false
    var searchQuery = ""
    var searchResults: List<String> = emptyList()

    // chế độ chỉnh kích thước kiểu kéo thả: nút trên (cao/thấp), nút trái/phải (rộng/hẹp),
    // nút giữa (đẩy cả bàn phím lên/xuống, sang trái/phải)
    var resizeMode = false
        private set
    private enum class Handle { TOP, LEFT, RIGHT, MOVE }
    private var drag: Handle? = null
    private var dragMoved = false
    private var downRawX = 0f; private var downRawY = 0f
    private var downX = 0f; private var downY = 0f
    private var startHeight = 100; private var startPad = 0
    private var startLeft = 0f; private var startRight = 0f
    private val resetRect = RectF()
    private val doneRect = RectF()
    private val splitRect = RectF()

    private fun applySplitMode(mode: String) {
        options.splitMode = mode
        options.split = when (mode) { "on" -> true; "off" -> false; else -> options.autoSplit }
        relayout()
    }

    fun startResize() {
        if (searchMode) return
        for (p in ptrs.values) { removeCallbacks(p.longPress); removeCallbacks(p.repeat) }
        ptrs.clear()
        resizeMode = true
        invalidate()
    }

    private fun relayout() {
        requestLayout()
        layoutKeys()
        invalidate()
    }

    /** đặt vùng phím theo mép trái/phải (pixel), tự tính % rộng và vị trí */
    private fun setEdges(left: Float, right: Float) {
        val w = width.toFloat()
        if (w <= 0f) return
        val kw = right - left
        options.widthPct = (kw / w * 100f).roundToInt().coerceIn(MIN_WIDTH, 100)
        val slack = w - w * options.widthPct / 100f
        options.shiftPct = if (slack < 1f) 0 else ((left / slack) * 200f - 100f).roundToInt().coerceIn(-100, 100)
        relayout()
    }

    /** rời chế độ chỉnh (ví dụ chuyển sang ô nhập khác): vẫn lưu cỡ đang chọn */
    fun endResize() { if (resizeMode) finishResize() }

    private fun finishResize() {
        resizeMode = false
        drag = null
        invalidate()
        listener?.onLayoutChosen(options.heightPct, options.widthPct, options.shiftPct, options.bottomPadDp, options.splitMode)
    }

    private val dp = resources.displayMetrics.density
    private val toolbarH get() = 42 * dp
    private val rowH get() = 54 * dp * options.heightPct / 100f
    private val bottomPad get() = (4 + options.bottomPadDp) * dp
    private val sidePad = 3 * dp
    private val hGap = 6 * dp
    private val vGap get() = rowH * 0.2f

    /** mép trái / phải của vùng phím (thu hẹp và dời ngang được) */
    private val kbLeft: Float get() {
        val w = width.toFloat()
        val slack = w - w * options.widthPct / 100f
        return slack * (options.shiftPct + 100) / 200f
    }
    private val kbRight: Float get() = kbLeft + width * options.widthPct / 100f
    private val keysBottom get() = toolbarH + 4 * rowH

    private class Key(val def: KeyDef, val draw: RectF, val touch: RectF)
    private var keys: List<Key> = emptyList()

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bgPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.6f * dp; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private val path = Path()
    private val tmp = RectF()

    private val vibrator: Vibrator? = context.getSystemService(Vibrator::class.java)
    private val audio: AudioManager? = context.getSystemService(AudioManager::class.java)

    private var lastKeyTime = 0L
    private var lastShiftTap = 0L
    /** đang giữ ngón trên phím shift */
    private val shiftHeld get() = ptrs.values.any { it.key?.def?.code == Codes.SHIFT }
    /** đã gõ chữ trong lúc giữ shift: thả shift thì về chữ thường */
    private var shiftUsed = false
    /** viết hoa: shift bật, khoá, hoặc đang giữ shift */
    private val caps get() = shift != Shift.OFF || shiftHeld
    private var typedOnPage = false

    // ---------------- màu ----------------
    // lấy từ theme (KbTheme); có ảnh nền thì phím hơi trong để thấy ảnh
    private val th get() = options.theme
    private val img get() = th.image != null
    private fun see(c: Int) = if (img) (c and 0x00FFFFFF) or (0xE0 shl 24) else c
    private val cBg get() = if (options.numpad) th.padBg else th.bg
    private val cKey get() = see(th.key)
    private val cFunc get() = see(th.func)
    private val cText get() = th.text
    /** chữ vẽ thẳng trên nền (thanh công cụ), không nằm trên phím */
    private val cBarText get() = th.barText
    private val cShadow get() = th.shadow
    private val cAccent = 0xFF0A84FF.toInt()
    private val pKey get() = see(th.pKey)
    private val pKeyDown get() = see(th.pKeyDown)
    private val pFunc get() = see(th.pFunc)
    private val pFuncDown get() = see(th.pFuncDown)
    private val pText get() = th.pText
    private val pFuncText get() = th.pFuncText
    private val cSub get() = th.sub

    // ---------------- kích thước / bố cục ----------------
    fun totalHeight(): Int = (toolbarH + 4 * rowH + bottomPad).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), totalHeight())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        layoutKeys()
        // màn hình Chỉnh khung ảnh vẽ khung đúng tỉ lệ bàn phím thật (chỉ màn dọc, bàn phím không ở chế độ số)
        if (w > 0 && h > 0 && h > w * 0.15f && resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT && !options.numpad) {
            val sp = context.getSharedPreferences("zeeboard", Context.MODE_PRIVATE)
            val a = w.toFloat() / h
            if (kotlin.math.abs(sp.getFloat("kbAspect", 0f) - a) > 0.01f) sp.edit().putFloat("kbAspect", a).apply()
        }
    }

    fun applyOptions(o: Options) {
        val oldH = totalHeight()
        options = o
        // chỉ đo lại khi chiều cao đổi: đo lại cửa sổ bàn phím mỗi lần mở ô nhập làm ẩn / hiện chậm hơn
        if (totalHeight() != oldH || measuredHeight != totalHeight()) requestLayout()
        layoutKeys()
        invalidate()
    }

    fun setPage(p: Page) {
        page = p
        typedOnPage = false
        layoutKeys()
        invalidate()
    }

    fun setAutoShift(on: Boolean) {
        if (shift == Shift.LOCK) return
        val n = if (on) Shift.ONCE else Shift.OFF
        if (n != shift) { shift = n; invalidate() }
    }

    /** sang ô nhập khác: bỏ khoá viết hoa của ô trước */
    fun resetShift() {
        if (shift != Shift.OFF) { shift = Shift.OFF; invalidate() }
    }

    private fun cancelTouches() {
        for (p in ptrs.values) { removeCallbacks(p.longPress); removeCallbacks(p.repeat) }
        ptrs.clear()
    }

    /** bàn phím ẩn khi đang giữ phím (vd. phím xoá): dừng ngay, không lặp tiếp trong nền */
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE) cancelTouches()
    }

    private fun layoutKeys() {
        if (width <= 0) return
        val left = kbLeft
        val w = kbRight
        val avail = w - left - 2 * sidePad
        // tách đôi: chừa khoảng trống giữa để mỗi nửa nằm gọn dưới một ngón cái, phím không to quá 64dp
        val pad = page == Page.NUMPAD
        val hGap = if (pad) 4 * dp else this.hGap
        val vGap = if (pad) rowH * 0.13f else this.vGap
        val gap = if (options.split && !pad) min(avail * 0.5f, max(avail * 0.18f, avail - 10 * 64 * dp)) else 0f
        val unit = (avail - gap) / 10f
        val out = ArrayList<Key>()
        val rows = KeyboardLayout.rows(page, options.punctKeys, options.lang, options.phonePad, options.gboardLayout)
        rows.forEachIndexed { r, row ->
            val y0 = toolbarH + r * rowH
            val total = row.sumOf { it.width.toDouble() }.toFloat()
            // vị trí từng phím theo đơn vị (0..10)
            val starts = FloatArray(row.size)
            var u = (10f - total) / 2f
            row.forEachIndexed { i, d -> starts[i] = u; u += d.width }
            // 0 = nửa trái, 1 = nửa phải, 2 = phím vắt qua giữa (phím cách)
            val side = IntArray(row.size) { i ->
                val s = starts[i]; val e = s + row[i].width
                when {
                    gap == 0f -> 0
                    s < 4.75f && e > 5.25f && row[i].width >= 2f -> 2
                    (s + e) / 2f <= 5f -> 0
                    else -> 1
                }
            }
            // dồn nửa trái về đúng mép giữa, nửa phải cũng vậy (vd. hàng a s d f g | h j k l)
            var shiftL = 0f; var shiftR = 0f
            if (gap > 0f) {
                val endL = row.indices.filter { side[it] == 0 }.maxOfOrNull { starts[it] + row[it].width }
                val startR = row.indices.filter { side[it] == 1 }.minOfOrNull { starts[it] }
                if (endL != null && endL > 5f) shiftL = 5f - endL
                if (startR != null && startR < 5f) shiftR = 5f - startR
                // hàng kín 10 đơn vị (shift z x c v | b n m xoá): dồn vào giữa sẽ đẩy phím đầu / cuối ra ngoài mép, nên không dồn quá mép
                val startL = row.indices.filter { side[it] == 0 }.minOfOrNull { starts[it] }
                val endR = row.indices.filter { side[it] == 1 }.maxOfOrNull { starts[it] + row[it].width }
                if (startL != null) shiftL = max(shiftL, -startL)
                if (endR != null) shiftR = min(shiftR, 10f - endR)
            }
            val base = left + sidePad
            val rowKeys = ArrayList<Key>()
            row.forEachIndexed { i, d ->
                val s = starts[i]; val e = s + d.width
                val (x, x1) = when (side[i]) {
                    0 -> base + (s + shiftL) * unit to base + (e + shiftL) * unit
                    1 -> base + (s + shiftR) * unit + gap to base + (e + shiftR) * unit + gap
                    else -> base + s * unit to base + e * unit + gap
                }
                val draw = RectF(x + hGap / 2, y0 + vGap / 2, x1 - hGap / 2, y0 + rowH - vGap / 2)
                val touch = RectF(x, y0, x1, y0 + rowH)
                rowKeys.add(Key(d, draw, touch))
            }
            rowKeys.first().touch.left = left
            rowKeys.last().touch.right = w
            // hàng cuối nhận cả phần chạm hơi lố xuống dưới (tối đa nửa hàng), không nhận vùng trống khi đã đẩy bàn phím lên
            if (r == rows.size - 1) rowKeys.forEach { it.touch.bottom += min(rowH * 0.5f, 4 * dp + options.bottomPadDp * dp) }
            out.addAll(rowKeys)
        }
        keys = out
    }

    private fun hit(x: Float, y: Float): Key? {
        keys.firstOrNull { it.touch.contains(x, y) }?.let { return it }
        // vùng trống hai bên (khi thu hẹp) hoặc phía dưới (khi đẩy lên): bỏ qua
        if (x < kbLeft - 6 * dp || x > kbRight + 6 * dp) return null
        if (y > (keys.lastOrNull()?.touch?.bottom ?: keysBottom)) return null
        return keys.minByOrNull { hypot(it.touch.centerX() - x, it.touch.centerY() - y) }
    }

    // ---------------- nhận phím thông minh ----------------
    private fun keyParams(k: Key): FloatArray {
        val p = touchModel?.params(k.def.char)
            ?: floatArrayOf(0f, 0f, TouchModel.DEF_SX, TouchModel.DEF_SY)
        return floatArrayOf(
            k.touch.centerX() + p[0] * k.touch.width(),
            k.touch.centerY() + p[1] * k.touch.height(),
            p[2], p[3],
        )
    }

    private fun resolve(x: Float, y: Float, size: Float, geo: Key): Key {
        if (geo.def.type != KeyType.LETTER) return geo
        val w = geo.touch.width(); val h = geo.touch.height()
        // vị trí đã học vẫn được dùng; chỉ tắt hẳn khi người dùng tắt "nhận phím thông minh"
        if (!options.smartTouch) return geo
        val pg = keyParams(geo)
        if (abs(x - pg[0]) <= 0.175f * w && abs(y - pg[1]) <= 0.175f * h) return geo // vùng lõi
        val cands = keys.filter {
            it !== geo && it.def.type == KeyType.LETTER &&
                x >= it.touch.left - 0.25f * w && x <= it.touch.right + 0.25f * w &&
                y >= it.touch.top - 0.2f * h && y <= it.touch.bottom + 0.2f * h
        }
        if (cands.isEmpty()) return geo
        val all = listOf(geo) + cands
        val priors = listener?.keyPriors(all.map { it.def.char })
        var lambda = if (priors == null) 0.0 else 0.4
        val sizeRatio = if (size > 0f) min(1f, size / w) else 0.6f
        lambda *= (0.7 + 0.6 * sizeRatio)
        if (SystemClock.uptimeMillis() - lastKeyTime < 160) lambda *= 1.15
        var best = geo
        var bestScore = Double.NEGATIVE_INFINITY
        var geoScore = 0.0
        all.forEachIndexed { i, k ->
            val p = keyParams(k)
            val dx = (x - p[0]) / k.touch.width()
            val dy = (y - p[1]) / k.touch.height()
            var s = -0.5 * ((dx / p[2]) * (dx / p[2]) + (dy / p[3]) * (dy / p[3])) - ln(p[2].toDouble()) - ln(p[3].toDouble())
            if (priors != null) s += lambda * priors[i]
            if (i == 0) geoScore = s
            if (s > bestScore) { bestScore = s; best = k }
        }
        return if (best !== geo && bestScore > geoScore + 0.15) best else geo
    }

    /** Học một lần chạm đã được xác nhận là phím chữ [keyChar]. */
    fun learn(keyChar: Char, x: Float, y: Float) {
        val k = keys.firstOrNull { it.def.type == KeyType.LETTER && it.def.char == keyChar } ?: return
        touchModel?.add(keyChar, (x - k.touch.centerX()) / k.touch.width(), (y - k.touch.centerY()) / k.touch.height())
    }

    private fun touchLogLik(k: Key, x: Float, y: Float): Double {
        val p = keyParams(k)
        val dx = (x - p[0]) / k.touch.width()
        val dy = (y - p[1]) / k.touch.height()
        return -0.5 * ((dx / p[2]) * (dx / p[2]) + (dy / p[3]) * (dy / p[3])) - ln(p[2].toDouble()) - ln(p[3].toDouble())
    }

    /** Các phím chữ bên cạnh phím [keyChar] và log(tỉ lệ khả năng) chỗ chạm (x, y) thuộc về chúng thay vì [keyChar]. */
    fun altKeys(keyChar: Char, x: Float, y: Float): List<vn.zeeboard.engine.AutoCorrect.Alt> {
        val k = keys.firstOrNull { it.def.type == KeyType.LETTER && it.def.char == keyChar } ?: return emptyList()
        val base = touchLogLik(k, x, y)
        return keys.filter {
            it !== k && it.def.type == KeyType.LETTER &&
                hypot(it.touch.centerX() - k.touch.centerX(), it.touch.centerY() - k.touch.centerY()) <= 1.6f * k.touch.width()
        }.map { vn.zeeboard.engine.AutoCorrect.Alt(it.def.char, touchLogLik(it, x, y) - base) }
    }

    fun areNeighbors(a: Char, b: Char): Boolean {
        val ka = keys.firstOrNull { it.def.type == KeyType.LETTER && it.def.char == a } ?: return false
        val kb = keys.firstOrNull { it.def.type == KeyType.LETTER && it.def.char == b } ?: return false
        return hypot(ka.touch.centerX() - kb.touch.centerX(), ka.touch.centerY() - kb.touch.centerY()) <= 1.6f * ka.touch.width()
    }

    // ---------------- cảm ứng ----------------
    private inner class Ptr(val id: Int) {
        var toolbar = false
        var key: Key? = null
        var out: Key? = null
        var x0 = 0f; var y0 = 0f; var x = 0f; var y = 0f
        var downTime = 0L
        var committed = false
        /** ngón trên thanh chọn chữ đã kéo ngang (không tính là chạm chọn) */
        var scrolled = false
        /** bấm phím này lúc đang giữ shift: ra chữ hoa kể cả khi đã thả shift trước khi nhấc ngón */
        var upper = false
        var variants = ""
        var variantsShown = false
        var variantSel = 0
        val variantRect = RectF()
        var spaceCursor = false
        var cursorX = 0f; var cursorY = 0f
        var deleteSwipe = false
        var repeatCount = 0
        val longPress = Runnable { showVariants(this) }
        val repeat: Runnable = object : Runnable {
            override fun run() {
                repeatCount++
                if (repeatCount > 20) listener?.onDeleteWord() else listener?.onDelete()
                feedback(Codes.DELETE)
                postDelayed(this, if (repeatCount > 20) 220L else 65L)
            }
        }
    }

    private val ptrs = LinkedHashMap<Int, Ptr>()

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (resizeMode) { resizeTouch(e); return true }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                down(e.getPointerId(i), e.getX(i), e.getY(i), e.getTouchMajor(i))
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) ptrs[e.getPointerId(i)]?.let { move(it, e.getX(i), e.getY(i)) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = e.getPointerId(e.actionIndex)
                ptrs.remove(id)?.let { up(it) }
            }
            MotionEvent.ACTION_CANCEL -> {
                for (p in ptrs.values) { removeCallbacks(p.longPress); removeCallbacks(p.repeat) }
                ptrs.clear()
            }
        }
        invalidate()
        return true
    }

    // vị trí các nút kéo (toạ độ trong view)
    private val frameMidY get() = (toolbarH + keysBottom) / 2f
    private fun handlePos(h: Handle): Pair<Float, Float> = when (h) {
        Handle.TOP -> ((kbLeft + kbRight) / 2f) to toolbarH
        Handle.LEFT -> (kbLeft + 12 * dp) to frameMidY
        Handle.RIGHT -> (kbRight - 12 * dp) to frameMidY
        Handle.MOVE -> ((kbLeft + kbRight) / 2f) to frameMidY
    }

    /** đẩy lên cao tối đa sao cho bàn phím không chiếm quá 70% màn hình */
    private fun maxPadDp(): Int {
        val screenH = resources.displayMetrics.heightPixels
        val room = (screenH * 0.7f - (toolbarH + 4 * rowH + 4 * dp)) / dp
        return room.toInt().coerceIn(0, MAX_PAD)
    }

    /**
     * Kéo thả để chỉnh. Dùng rawX/rawY (toạ độ màn hình) vì khi bàn phím cao lên hay đẩy lên,
     * mép trên của view dịch theo nên toạ độ trong view không còn đúng.
     */
    private fun resizeTouch(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = e.rawX; downRawY = e.rawY
                downX = e.x; downY = e.y
                dragMoved = false
                startHeight = options.heightPct
                startPad = options.bottomPadDp
                startLeft = kbLeft; startRight = kbRight
                drag = null
                if (resetRect.contains(e.x, e.y) || doneRect.contains(e.x, e.y) || splitRect.contains(e.x, e.y)) return
                drag = Handle.values().minByOrNull { h ->
                    val (hx, hy) = handlePos(h); hypot(hx - e.x, hy - e.y)
                }?.takeIf { h -> val (hx, hy) = handlePos(h); hypot(hx - e.x, hy - e.y) <= 40 * dp }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val h = drag ?: return
                val dx = e.rawX - downRawX
                val dy = e.rawY - downRawY
                if (!dragMoved && hypot(dx, dy) < 4 * dp) return
                dragMoved = true
                val w = width.toFloat()
                val minW = w * MIN_WIDTH / 100f
                when (h) {
                    Handle.TOP -> {
                        val perPct = 4 * 54 * dp / 100f
                        val n = (startHeight + (-dy / perPct).roundToInt()).coerceIn(MIN_PCT, MAX_PCT)
                        if (n != options.heightPct) { options.heightPct = n; relayout() }
                    }
                    Handle.LEFT -> setEdges((startLeft + dx).coerceIn(0f, startRight - minW), startRight)
                    Handle.RIGHT -> setEdges(startLeft, (startRight + dx).coerceIn(startLeft + minW, w))
                    Handle.MOVE -> {
                        options.bottomPadDp = (startPad + (-dy / dp).roundToInt()).coerceIn(0, maxPadDp())
                        val kw = startRight - startLeft
                        val nl = (startLeft + dx).coerceIn(0f, max(0f, w - kw))
                        setEdges(nl, nl + kw)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasDrag = drag != null && dragMoved
                drag = null
                if (wasDrag) { feedback(0); invalidate(); return }
                if (e.actionMasked == MotionEvent.ACTION_CANCEL) return
                if (doneRect.contains(downX, downY)) { feedback(0); finishResize() }
                else if (splitRect.contains(downX, downY)) {
                    feedback(0)
                    applySplitMode(when (options.splitMode) { "auto" -> "on"; "on" -> "off"; else -> "auto" })
                }
                else if (resetRect.contains(downX, downY)) {
                    feedback(0)
                    options.heightPct = DEFAULT_PCT; options.widthPct = 100; options.shiftPct = 0; options.bottomPadDp = 0
                    applySplitMode("auto")
                }
                invalidate()
            }
        }
    }

    private fun down(id: Int, x: Float, y: Float, size: Float) {
        val p = Ptr(id).apply { x0 = x; y0 = y; this.x = x; this.y = y; downTime = SystemClock.uptimeMillis() }
        ptrs[id] = p
        if (y < toolbarH) { p.toolbar = true; return }
        // tìm phím trước khi ghi phím cũ: ghi xong có thể đổi trang, phím phải là phím người dùng đang nhìn thấy
        val aimed = hit(x, y)
        // gõ chồng ngón: phím trước đó được ghi ngay (kể cả phím cách, nếu không chữ sau chen lên trước dấu cách)
        for (o in ptrs.values.toList()) if (o !== p && !o.committed && !o.variantsShown) {
            if (o.out != null) commit(o)
            else if (o.key?.def?.type == KeyType.SPACE && !o.spaceCursor) { o.committed = true; spaceTap() }
        }
        val k = aimed ?: return
        p.key = k
        if (k.def.code != Codes.SHIFT && shiftHeld) { p.upper = true; shiftUsed = true }
        when (k.def.type) {
            KeyType.LETTER -> p.out = resolve(x, y, size, k)
            KeyType.CHAR -> p.out = k
            else -> {}
        }
        when (k.def.code) {
            Codes.SHIFT -> { shiftTap(); shiftUsed = false }
            Codes.DELETE -> { listener?.onDelete(); postDelayed(p.repeat, 420L) }
        }
        feedback(k.def.code)
        val o = p.out
        if (o != null && options.longPress && variantsFor(o).isNotEmpty()) postDelayed(p.longPress, 380L)
    }

    private fun variantsFor(k: Key): String =
        if (k.def.type == KeyType.LETTER && !options.vnVariants) "" else k.def.variants

    private fun move(p: Ptr, x: Float, y: Float) {
        if (p.toolbar && candidates.isNotEmpty()) {
            // kéo ngang thanh chọn chữ
            if (abs(x - p.x0) > 8 * dp) p.scrolled = true
            if (p.scrolled) {
                candScroll = (candScroll - (x - p.x)).coerceIn(0f, max(0f, candWidth - width + 16 * dp))
                invalidate()
            }
            p.x = x; p.y = y
            return
        }
        p.x = x; p.y = y
        val k = p.key ?: return
        if (p.variantsShown) {
            val cw = p.variantRect.width() / max(1, p.variants.length)
            p.variantSel = ((x - p.variantRect.left) / cw).toInt().coerceIn(0, p.variants.length - 1)
            return
        }
        when (k.def.code) {
            Codes.SPACE -> {
                if (!options.spaceCursor || p.committed) return
                val held = SystemClock.uptimeMillis() - p.downTime
                if (!p.spaceCursor && (held > 300 || abs(x - p.x0) > 16 * dp)) {
                    p.spaceCursor = true; p.cursorX = x; p.cursorY = y; feedback(Codes.SHIFT)
                }
                if (p.spaceCursor) {
                    val stepX = 10 * dp; val stepY = 26 * dp
                    val dx = ((x - p.cursorX) / stepX).toInt()
                    val dy = ((y - p.cursorY) / stepY).toInt()
                    if (dx != 0 || dy != 0) {
                        listener?.onCursorMove(dx, dy)
                        p.cursorX += dx * stepX; p.cursorY += dy * stepY
                    }
                }
            }
            Codes.DELETE -> if (p.x0 - x > 1.5f * k.touch.width() / 1.5f) {
                if (!p.deleteSwipe) { p.deleteSwipe = true; removeCallbacks(p.repeat) }
            }
            else -> {
                val o = p.out ?: return
                val w = o.touch.width()
                // trượt ngón sang phím khác trước khi nhấc: lấy phím dưới ngón tay
                if (x < o.touch.left - 0.3f * w || x > o.touch.right + 0.3f * w ||
                    y < o.touch.top - 0.3f * o.touch.height() || y > o.touch.bottom + 0.3f * o.touch.height()
                ) {
                    val k2 = hit(x, y)
                    if (k2 != null && (k2.def.type == KeyType.LETTER || k2.def.type == KeyType.CHAR) && k2 !== o) {
                        p.out = k2; p.x0 = x; p.y0 = y
                        removeCallbacks(p.longPress)
                    }
                }
            }
        }
    }

    private fun up(p: Ptr) {
        removeCallbacks(p.longPress); removeCallbacks(p.repeat)
        if (p.toolbar) { if (!p.scrolled) toolbarTap(p.x0); return }
        val k = p.key ?: return
        if (p.variantsShown) {
            val v = p.variants.getOrNull(p.variantSel)
            if (v != null) {
                val ch = if (caps || p.upper) v.uppercaseChar() else v
                listener?.onText(ch.toString())
                if (page != Page.LETTERS) typedOnPage = true
                afterLetter()
            }
            return
        }
        when (k.def.type) {
            KeyType.LETTER, KeyType.CHAR -> if (!p.committed) commit(p)
            KeyType.SPACE -> if (!p.spaceCursor && !p.committed) spaceTap()
            KeyType.ENTER -> listener?.onEnter()
            KeyType.FUNC -> when (k.def.code) {
                Codes.DELETE -> if (p.deleteSwipe) listener?.onDeleteWord()
                // giữ shift gõ chữ hoa xong, thả ra: về chữ thường (trừ khi đang khoá viết hoa)
                Codes.SHIFT -> if (shiftUsed) {
                    shiftUsed = false
                    lastShiftTap = 0
                    if (shift != Shift.LOCK) shift = Shift.OFF
                    invalidate()
                }
                Codes.PAGE_NUM -> setPage(Page.NUMBERS)
                Codes.PAGE_SYM -> setPage(Page.SYMBOLS)
                Codes.PAGE_LETTERS -> setPage(Page.LETTERS)
                Codes.EMOJI -> listener?.onEmoji()
            }
        }
    }

    private fun spaceTap() {
        listener?.onSpace()
        if (page != Page.LETTERS && options.autoReturn && typedOnPage && !options.numericField && !options.numpad) setPage(Page.LETTERS)
    }

    private fun commit(p: Ptr) {
        p.committed = true
        removeCallbacks(p.longPress)
        val o = p.out ?: return
        if (o.def.type == KeyType.LETTER) {
            val c = o.def.char
            listener?.onLetter(if (caps || p.upper) c.uppercaseChar() else c, c, p.x0, p.y0)
            afterLetter()
        } else {
            listener?.onText(o.def.label)
            if (page != Page.LETTERS) typedOnPage = true
        }
        lastKeyTime = SystemClock.uptimeMillis()
    }

    private fun afterLetter() {
        if (shift == Shift.ONCE && !shiftHeld) { shift = Shift.OFF; invalidate() }
    }

    private fun shiftTap() {
        val now = SystemClock.uptimeMillis()
        shift = if (options.capsLock && now - lastShiftTap < 300 && shift == Shift.ONCE) Shift.LOCK
        else if (shift == Shift.OFF) Shift.ONCE else Shift.OFF
        lastShiftTap = now
        listener?.onShiftManual()
    }

    private fun showVariants(p: Ptr) {
        val o = p.out ?: return
        if (p.committed) return
        p.variants = variantsFor(o)
        if (p.variants.isEmpty()) return
        p.variantsShown = true
        p.variantSel = 0
        val cw = o.draw.width().coerceAtLeast(30 * dp)
        val total = cw * p.variants.length
        var left = o.draw.centerX() - cw / 2
        if (left + total > width - 2 * dp) left = width - 2 * dp - total
        left = left.coerceAtLeast(2 * dp)
        val top = (o.draw.top - o.draw.height() * 1.25f).coerceAtLeast(0f)
        p.variantRect.set(left, top, left + total, top + o.draw.height() * 1.1f)
        feedback(Codes.SHIFT)
        invalidate()
    }

    private fun toolbarTap(x: Float) {
        if (candidates.isNotEmpty() && !searchMode) {
            val i = candIndexAt(x)
            if (i >= 0) { feedback(0); listener?.onCandidate(i) }
            return
        }
        if (searchMode) {
            if (x < 44 * dp) { listener?.onSearchClose(); return }
            val start = width * 0.42f
            if (x >= start) {
                val idx = ((x - start) / (44 * dp)).toInt()
                searchResults.getOrNull(idx)?.let { listener?.onSearchPick(it) }
            }
            return
        }
        if (suggestion != null) {
            when {
                x < 52 * dp && options.clipboardBtn -> listener?.onClipboard()
                x > width - 56 * dp -> listener?.onHide()
                x > 56 * dp -> listener?.onSuggestion()
            }
            return
        }
        when {
            x < 52 * dp && options.clipboardBtn -> listener?.onClipboard()
            x < 104 * dp -> listener?.onSettings()
            x < 170 * dp && options.numpad -> { feedback(0); setPage(if (page == Page.NUMPAD) Page.LETTERS else Page.NUMPAD) }
            x < 170 * dp -> listener?.onLanguageToggle()
            x < 222 * dp -> startResize()
            x < 276 * dp && options.stickerBtn && !options.numpad -> listener?.onStickerShortcut()
            x > width - 56 * dp -> listener?.onHide()
        }
    }

    private fun feedback(code: Int) {
        if (options.vibrate) {
            val v = vibrator
            if (v != null && v.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= 29) {
                    val effect = when (options.vibrateLevel) {
                        0 -> VibrationEffect.EFFECT_TICK
                        1 -> VibrationEffect.EFFECT_CLICK
                        else -> VibrationEffect.EFFECT_HEAVY_CLICK
                    }
                    v.vibrate(VibrationEffect.createPredefined(effect))
                } else {
                    v.vibrate(VibrationEffect.createOneShot(8L + 8L * options.vibrateLevel, VibrationEffect.DEFAULT_AMPLITUDE))
                }
            }
        }
        if (options.sound) {
            val fx = when (code) {
                Codes.DELETE -> AudioManager.FX_KEYPRESS_DELETE
                Codes.SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR
                Codes.ENTER -> AudioManager.FX_KEYPRESS_RETURN
                else -> AudioManager.FX_KEYPRESS_STANDARD
            }
            audio?.playSoundEffect(fx, -1f)
        }
    }

    // ---------------- vẽ ----------------
    private val bgSrc = Rect()
    private val bgDst = RectF()

    /** nền: màu, hoặc ảnh phủ kín (cắt giữa, không méo) rồi làm tối */
    private fun drawBackground(canvas: Canvas) {
        val b = th.image
        if (b == null || width <= 0 || height <= 0) { canvas.drawColor(cBg); return }
        // đúng phần ảnh bạn đã chọn trong màn hình Chỉnh khung ảnh
        KbThemes.region(b.width, b.height, width.toFloat() / height, th.crop).round(bgSrc)
        bgDst.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawBitmap(b, bgSrc, bgDst, bgPaint)
        if (th.dim > 0) canvas.drawColor(th.dim shl 24)
    }

    override fun onDraw(canvas: Canvas) {
        drawBackground(canvas)
        if (resizeMode) { drawResize(canvas); return }
        drawToolbar(canvas)
        val cursorMode = ptrs.values.any { it.spaceCursor }
        val pressed = ptrs.values.mapNotNull { if (it.variantsShown) null else (it.out ?: it.key) }.toSet()
        for (k in keys) drawKey(canvas, k, k in pressed, cursorMode)
        for (p in ptrs.values) {
            if (p.variantsShown) drawVariants(canvas, p)
            else if (options.bubble && page != Page.NUMPAD) p.out?.let { drawBubble(canvas, it) }
        }
    }

    private fun rrect(canvas: Canvas, r: RectF, color: Int, radius: Float = 5.5f * dp) {
        if (options.shadow && !img) {
            paint.color = cShadow
            tmp.set(r.left, r.top + 1.2f * dp, r.right, r.bottom + 1.2f * dp)
            canvas.drawRoundRect(tmp, radius, radius, paint)
        }
        paint.color = color
        canvas.drawRoundRect(r, radius, radius, paint)
    }

    private fun drawKey(canvas: Canvas, k: Key, pressed: Boolean, cursorMode: Boolean) {
        if (page == Page.NUMPAD) { drawPadKey(canvas, k, pressed, cursorMode); return }
        val d = k.def
        val r = k.draw
        val color = when (d.type) {
            KeyType.LETTER, KeyType.CHAR -> if (d.dark && !pressed) cFunc else cKey
            KeyType.SPACE -> if (pressed) cFunc else cKey
            KeyType.ENTER -> if (options.enterAccent) cAccent else if (pressed) cKey else cFunc
            KeyType.FUNC -> if (pressed && d.code != Codes.SHIFT) cKey else if (d.code == Codes.SHIFT && shift != Shift.OFF) cKey else cFunc
        }
        rrect(canvas, r, color)
        if (cursorMode) return
        val cx = r.centerX(); val cy = r.centerY(); val h = r.height()
        text.color = if (d.type == KeyType.ENTER && options.enterAccent) Color.WHITE else cText
        stroke.color = text.color
        when (d.type) {
            KeyType.LETTER -> {
                val s = if (caps) d.label.uppercase() else d.label
                text.textSize = h * 0.52f
                text.typeface = Typeface.DEFAULT
                canvas.drawText(s, cx, cy + text.textSize * 0.36f, text)
            }
            KeyType.CHAR -> {
                text.textSize = h * 0.48f
                canvas.drawText(d.label, cx, cy + text.textSize * 0.36f, text)
            }
            KeyType.SPACE -> {
                text.textSize = 15 * resources.displayMetrics.scaledDensity
                canvas.drawText(options.languageLabel, cx, cy + text.textSize * 0.35f, text)
            }
            KeyType.ENTER -> {
                val lbl = options.enterLabel
                if (lbl != null) {
                    text.textSize = 15 * resources.displayMetrics.scaledDensity
                    canvas.drawText(lbl, cx, cy + text.textSize * 0.35f, text)
                } else drawReturn(canvas, cx, cy, h)
            }
            KeyType.FUNC -> when (d.code) {
                Codes.SHIFT -> drawShift(canvas, cx, cy, h)
                Codes.DELETE -> drawDelete(canvas, cx, cy, h)
                Codes.EMOJI -> drawSmiley(canvas, cx, cy, h)
                else -> {
                    text.textSize = 16 * resources.displayMetrics.scaledDensity
                    canvas.drawText(d.label, cx, cy + text.textSize * 0.35f, text)
                }
            }
        }
    }

    /** phím bàn phím số: viên thuốc trắng, cột phải xanh nhạt, không bóng */
    private fun drawPadKey(c: Canvas, k: Key, pressed: Boolean, cursorMode: Boolean) {
        val d = k.def; val r = k.draw
        val func = d.type != KeyType.CHAR || d.label == "-" || d.label == "+"
        val accent = d.type == KeyType.ENTER && options.enterAccent
        paint.color = when {
            accent -> cAccent
            func -> if (pressed) pFuncDown else pFunc
            else -> if (pressed) pKeyDown else pKey
        }
        val rad = min(r.height(), r.width()) / 2f
        c.drawRoundRect(r, rad, rad, paint)
        if (cursorMode) return
        val cx = r.centerX(); val cy = r.centerY(); val h = r.height()
        text.color = if (accent) Color.WHITE else if (func) pFuncText else pText
        text.typeface = Typeface.DEFAULT
        stroke.color = text.color
        val sw = stroke.strokeWidth
        stroke.strokeWidth = 2 * dp
        when (d.type) {
            KeyType.SPACE -> {
                val w = 6.5f * dp; val t = 2.5f * dp
                path.reset()
                path.moveTo(cx - w, cy - t); path.lineTo(cx - w, cy + t); path.lineTo(cx + w, cy + t); path.lineTo(cx + w, cy - t)
                c.drawPath(path, stroke)
            }
            KeyType.FUNC -> drawDelete(c, cx, cy, h)
            KeyType.ENTER -> when (options.enterAction) {
                android.view.inputmethod.EditorInfo.IME_ACTION_NEXT -> {
                    val w = 9 * dp; val a = 5 * dp
                    c.drawLine(cx - w, cy, cx + w - 4 * dp, cy, stroke)
                    c.drawLine(cx + w - 4 * dp - a, cy - a, cx + w - 4 * dp, cy, stroke)
                    c.drawLine(cx + w - 4 * dp - a, cy + a, cx + w - 4 * dp, cy, stroke)
                    c.drawLine(cx + w, cy - 5.5f * dp, cx + w, cy + 5.5f * dp, stroke)
                }
                android.view.inputmethod.EditorInfo.IME_ACTION_DONE -> {
                    c.drawLine(cx - 7 * dp, cy, cx - 2 * dp, cy + 5 * dp, stroke)
                    c.drawLine(cx - 2 * dp, cy + 5 * dp, cx + 8 * dp, cy - 5 * dp, stroke)
                }
                else -> {
                    val lbl = options.enterLabel
                    if (lbl != null) {
                        text.textSize = 15 * resources.displayMetrics.scaledDensity
                        c.drawText(lbl, cx, cy + text.textSize * 0.35f, text)
                    } else drawReturn(c, cx, cy, h)
                }
            }
            else -> {
                text.textSize = h * 0.52f
                c.drawText(if (d.label == "-") "–" else d.label, cx, cy + text.textSize * 0.36f, text)
            }
        }
        stroke.strokeWidth = sw
    }

    private fun drawShift(c: Canvas, cx: Float, cy: Float, h: Float) {
        val s = h * 0.44f
        path.reset()
        path.moveTo(cx, cy - s / 2)
        path.lineTo(cx + s / 2, cy)
        path.lineTo(cx + s / 4.5f, cy)
        path.lineTo(cx + s / 4.5f, cy + s / 2.2f)
        path.lineTo(cx - s / 4.5f, cy + s / 2.2f)
        path.lineTo(cx - s / 4.5f, cy)
        path.lineTo(cx - s / 2, cy)
        path.close()
        if (shift == Shift.OFF) c.drawPath(path, stroke) else { paint.color = cText; c.drawPath(path, paint) }
        if (shift == Shift.LOCK) {
            paint.color = cText
            c.drawRect(cx - s / 4.5f, cy + s / 2.2f + 3 * dp, cx + s / 4.5f, cy + s / 2.2f + 4.6f * dp, paint)
        }
    }

    private fun drawDelete(c: Canvas, cx: Float, cy: Float, h: Float) {
        val w = h * 0.55f; val hh = h * 0.36f
        path.reset()
        path.moveTo(cx - w / 2, cy)
        path.lineTo(cx - w / 4, cy - hh / 2)
        path.lineTo(cx + w / 2, cy - hh / 2)
        path.lineTo(cx + w / 2, cy + hh / 2)
        path.lineTo(cx - w / 4, cy + hh / 2)
        path.close()
        c.drawPath(path, stroke)
        val xc = cx + w / 8; val a = hh * 0.22f
        c.drawLine(xc - a, cy - a, xc + a, cy + a, stroke)
        c.drawLine(xc - a, cy + a, xc + a, cy - a, stroke)
    }

    private fun drawReturn(c: Canvas, cx: Float, cy: Float, h: Float) {
        val s = h * 0.42f
        c.drawLine(cx + s / 2, cy - s / 3, cx + s / 2, cy + s / 6, stroke)
        c.drawLine(cx + s / 2, cy + s / 6, cx - s / 2, cy + s / 6, stroke)
        c.drawLine(cx - s / 2, cy + s / 6, cx - s / 2 + s / 4, cy + s / 6 - s / 4, stroke)
        c.drawLine(cx - s / 2, cy + s / 6, cx - s / 2 + s / 4, cy + s / 6 + s / 4, stroke)
    }

    private fun drawSmiley(c: Canvas, cx: Float, cy: Float, h: Float) {
        val r = h * 0.24f
        c.drawCircle(cx, cy, r, stroke)
        paint.color = stroke.color
        c.drawCircle(cx - r * 0.35f, cy - r * 0.25f, r * 0.11f, paint)
        c.drawCircle(cx + r * 0.35f, cy - r * 0.25f, r * 0.11f, paint)
        tmp.set(cx - r * 0.5f, cy - r * 0.35f, cx + r * 0.5f, cy + r * 0.55f)
        c.drawArc(tmp, 20f, 140f, false, stroke)
    }

    private fun drawBubble(c: Canvas, k: Key) {
        val d = k.def
        if (d.type != KeyType.LETTER && d.type != KeyType.CHAR) return
        val r = k.draw
        val bw = r.width() * 1.45f
        var left = r.centerX() - bw / 2
        left = left.coerceIn(2 * dp, width - 2 * dp - bw)
        val top = (r.top - r.height() * 1.15f).coerceAtLeast(0f)
        val bubble = RectF(left, top, left + bw, r.top + r.height() * 0.15f)
        // bong bóng và khung chọn dấu luôn đặc (theme ảnh nền: phím hơi trong, chồng lên nhau sẽ loang)
        rrect(c, bubble, th.key, 9 * dp)
        paint.color = th.key
        c.drawRoundRect(r, 5.5f * dp, 5.5f * dp, paint)
        val s = if (d.type == KeyType.LETTER && caps) d.label.uppercase() else d.label
        text.color = cText
        text.textSize = r.height() * 0.8f
        c.drawText(s, bubble.centerX(), bubble.centerY() + text.textSize * 0.33f, text)
    }

    private fun drawVariants(c: Canvas, p: Ptr) {
        val rr = p.variantRect
        rrect(c, rr, th.key, 9 * dp)
        val cw = rr.width() / p.variants.length
        text.textSize = rr.height() * 0.5f
        p.variants.forEachIndexed { i, v ->
            val l = rr.left + i * cw
            if (i == p.variantSel) {
                paint.color = cAccent
                tmp.set(l + 2 * dp, rr.top + 3 * dp, l + cw - 2 * dp, rr.bottom - 3 * dp)
                c.drawRoundRect(tmp, 6 * dp, 6 * dp, paint)
                text.color = Color.WHITE
            } else text.color = cText
            val s = if (caps) v.uppercaseChar().toString() else v.toString()
            c.drawText(s, l + cw / 2, rr.centerY() + text.textSize * 0.36f, text)
        }
    }

    private fun drawToolbar(c: Canvas) {
        val mid = toolbarH / 2
        val sd = resources.displayMetrics.scaledDensity
        if (searchMode) {
            text.color = cBarText
            text.textSize = 20 * sd
            c.drawText("✕", 22 * dp, mid + 7 * dp, text)
            paint.color = cKey
            tmp.set(44 * dp, 6 * dp, width * 0.42f - 6 * dp, toolbarH - 6 * dp)
            c.drawRoundRect(tmp, 8 * dp, 8 * dp, paint)
            text.textAlign = Paint.Align.LEFT
            text.textSize = 15 * sd
            text.color = if (searchQuery.isEmpty()) cSub else cText
            val q = if (searchQuery.isEmpty()) "Tìm emoji" else "$searchQuery|"
            c.drawText(q, 54 * dp, mid + 5 * sd, text)
            text.textAlign = Paint.Align.CENTER
            text.textSize = 24 * sd
            text.color = cBarText
            var x = width * 0.42f
            for (e in searchResults) {
                if (x + 44 * dp > width) break
                c.drawText(e, x + 22 * dp, mid + 8 * sd, text)
                x += 44 * dp
            }
            return
        }
        if (candidates.isNotEmpty()) { drawCandidates(c, mid, sd); return }
        text.textSize = 19 * sd
        text.color = cSub
        stroke.color = cSub
        if (options.clipboardBtn) drawClipboardIcon(c, 26 * dp, mid)
        val sug = suggestion
        if (sug != null) {
            // chữ gợi ý giữa thanh (như thanh gợi ý của iOS), chạm để dùng
            text.textSize = 16 * sd
            val label = "“$sug”"
            val tw = text.measureText(label)
            val maxW = width - 130 * dp
            val cw = (tw + 32 * dp).coerceAtMost(maxW)
            val cx = width / 2f
            paint.color = cKey
            tmp.set(cx - cw / 2, 6 * dp, cx + cw / 2, toolbarH - 6 * dp)
            c.drawRoundRect(tmp, 9 * dp, 9 * dp, paint)
            text.color = cText
            c.save()
            c.clipRect(tmp)
            c.drawText(label, cx, mid + 5.5f * sd, text)
            c.restore()
            text.color = cSub
            val hx0 = width - 28 * dp
            c.drawLine(hx0 - 8 * dp, mid - 3 * dp, hx0, mid + 4 * dp, stroke)
            c.drawLine(hx0, mid + 4 * dp, hx0 + 8 * dp, mid - 3 * dp, stroke)
            return
        }
        drawGear(c, 78 * dp, mid)
        // nút đổi ngôn ngữ
        paint.color = cFunc
        tmp.set(116 * dp, 9 * dp, 162 * dp, toolbarH - 9 * dp)
        c.drawRoundRect(tmp, 12 * dp, 12 * dp, paint)
        text.textSize = 13 * sd
        text.color = cText
        // ô số: nút này đổi qua lại giữa bàn phím số và bàn chữ
        val pill = if (!options.numpad) options.langShort else if (page == Page.NUMPAD) "ABC" else "123"
        c.drawText(pill, tmp.centerX(), mid + 4.5f * sd, text)
        drawResizeIcon(c, 196 * dp, mid)
        if (options.stickerBtn && !options.numpad) drawStickerIcon(c, 249 * dp, mid)
        // nút ẩn bàn phím
        val hx = width - 28 * dp
        c.drawLine(hx - 8 * dp, mid - 3 * dp, hx, mid + 4 * dp, stroke)
        c.drawLine(hx, mid + 4 * dp, hx + 8 * dp, mid - 3 * dp, stroke)
    }

    private val candPad get() = 14 * dp
    private fun candTextSize(sd: Float) = 20 * sd

    /** vị trí trái của từng chữ trên thanh chọn (toạ độ nội dung, chưa trừ phần đã kéo) */
    private fun candLefts(): FloatArray {
        val sd = resources.displayMetrics.scaledDensity
        text.textSize = candTextSize(sd)
        val out = FloatArray(candidates.size + 1)
        var x = 8 * dp
        for (i in candidates.indices) { out[i] = x; x += text.measureText(candidates[i]) + 2 * candPad }
        out[candidates.size] = x
        candWidth = x
        return out
    }

    private fun candIndexAt(x: Float): Int {
        val lefts = candLefts()
        val cx = x + candScroll
        for (i in candidates.indices) if (cx >= lefts[i] && cx < lefts[i + 1]) return i
        return -1
    }

    private fun drawCandidates(c: Canvas, mid: Float, sd: Float) {
        val lefts = candLefts()
        text.textSize = candTextSize(sd)
        text.textAlign = Paint.Align.CENTER
        c.save()
        c.clipRect(0f, 0f, width.toFloat(), toolbarH)
        for (i in candidates.indices) {
            val l = lefts[i] - candScroll; val r = lefts[i + 1] - candScroll
            if (r < 0 || l > width) continue
            if (i == 0) {
                // chữ đầu: bấm cách là chọn chữ này
                paint.color = cKey
                tmp.set(l + 2 * dp, 5 * dp, r - 2 * dp, toolbarH - 5 * dp)
                c.drawRoundRect(tmp, 8 * dp, 8 * dp, paint)
            }
            text.color = if (i == 0) cAccent else cBarText
            c.drawText(candidates[i], (l + r) / 2f, mid + 7 * sd, text)
        }
        c.restore()
    }

    private fun drawClipboardIcon(c: Canvas, cx: Float, cy: Float) {
        tmp.set(cx - 7 * dp, cy - 8 * dp, cx + 7 * dp, cy + 9 * dp)
        c.drawRoundRect(tmp, 2.5f * dp, 2.5f * dp, stroke)
        tmp.set(cx - 3.5f * dp, cy - 10 * dp, cx + 3.5f * dp, cy - 6 * dp)
        c.drawRoundRect(tmp, 1.5f * dp, 1.5f * dp, stroke)
        c.drawLine(cx - 3.5f * dp, cy - 1 * dp, cx + 3.5f * dp, cy - 1 * dp, stroke)
        c.drawLine(cx - 3.5f * dp, cy + 3 * dp, cx + 2 * dp, cy + 3 * dp, stroke)
    }

    /** biểu tượng sticker: hình vuông bo góc có góc dưới phải bị gấp, mặt cười nhỏ */
    private fun drawStickerIcon(c: Canvas, cx: Float, cy: Float) {
        val s = 9 * dp; val fold = 6 * dp
        path.reset()
        path.moveTo(cx - s + 2.5f * dp, cy - s)
        path.lineTo(cx + s - 2.5f * dp, cy - s)
        path.quadTo(cx + s, cy - s, cx + s, cy - s + 2.5f * dp)
        path.lineTo(cx + s, cy + s - fold)
        path.lineTo(cx + s - fold, cy + s)
        path.lineTo(cx - s + 2.5f * dp, cy + s)
        path.quadTo(cx - s, cy + s, cx - s, cy + s - 2.5f * dp)
        path.lineTo(cx - s, cy - s + 2.5f * dp)
        path.quadTo(cx - s, cy - s, cx - s + 2.5f * dp, cy - s)
        path.close()
        c.drawPath(path, stroke)
        path.reset()
        path.moveTo(cx + s, cy + s - fold)
        path.lineTo(cx + s - fold, cy + s - fold)
        path.lineTo(cx + s - fold, cy + s)
        c.drawPath(path, stroke)
        paint.color = stroke.color
        c.drawCircle(cx - 3 * dp, cy - 2.5f * dp, 1.1f * dp, paint)
        c.drawCircle(cx + 3 * dp, cy - 2.5f * dp, 1.1f * dp, paint)
        tmp.set(cx - 4 * dp, cy - 2 * dp, cx + 3 * dp, cy + 4 * dp)
        c.drawArc(tmp, 20f, 120f, false, stroke)
    }

    /** biểu tượng mũi tên lên/xuống: chỉnh độ cao */
    private fun drawResizeIcon(c: Canvas, cx: Float, cy: Float) {
        val h = 9 * dp; val a = 4 * dp
        c.drawLine(cx, cy - h, cx, cy + h, stroke)
        c.drawLine(cx - a, cy - h + a, cx, cy - h, stroke)
        c.drawLine(cx + a, cy - h + a, cx, cy - h, stroke)
        c.drawLine(cx - a, cy + h - a, cx, cy + h, stroke)
        c.drawLine(cx + a, cy + h - a, cx, cy + h, stroke)
        c.drawLine(cx - 8 * dp, cy, cx - 4 * dp, cy, stroke)
        c.drawLine(cx + 4 * dp, cy, cx + 8 * dp, cy, stroke)
    }

    private fun drawResize(c: Canvas) {
        val sd = resources.displayMetrics.scaledDensity
        val mid = toolbarH / 2
        // thanh trên: Đặt lại | thông số | Xong
        resetRect.set(8 * dp, 6 * dp, 92 * dp, toolbarH - 6 * dp)
        doneRect.set(width - 80 * dp, 6 * dp, width - 8 * dp, toolbarH - 6 * dp)
        paint.color = cFunc
        c.drawRoundRect(resetRect, 9 * dp, 9 * dp, paint)
        text.textAlign = Paint.Align.CENTER
        text.color = cText
        text.textSize = 14 * sd
        c.drawText("Đặt lại", resetRect.centerX(), mid + 5 * sd, text)
        paint.color = cAccent
        c.drawRoundRect(doneRect, 9 * dp, 9 * dp, paint)
        text.color = Color.WHITE
        text.textSize = 15 * sd
        c.drawText("Xong", doneRect.centerX(), mid + 5 * sd, text)
        // nút tách đôi: chạm để đổi Tự động -> Bật -> Tắt
        splitRect.set(resetRect.right + 8 * dp, 6 * dp, resetRect.right + 128 * dp, toolbarH - 6 * dp)
        paint.color = if (options.split) cAccent else cFunc
        c.drawRoundRect(splitRect, 9 * dp, 9 * dp, paint)
        text.color = if (options.split) Color.WHITE else cText
        text.textSize = 13.5f * sd
        val splitLabel = "Tách đôi: " + when (options.splitMode) { "on" -> "Bật"; "off" -> "Tắt"; else -> "Tự động" }
        c.drawText(splitLabel, splitRect.centerX(), mid + 4.5f * sd, text)
        text.color = cSub
        text.textSize = 12.5f * sd
        val info = "Cao ${options.heightPct}% · Rộng ${options.widthPct}%" + if (options.bottomPadDp > 0) " · Nâng ${options.bottomPadDp}" else ""
        val room = doneRect.left - splitRect.right - 12 * dp
        if (text.measureText(info) <= room) c.drawText(info, (splitRect.right + doneRect.left) / 2f, mid + 4.5f * sd, text)

        // bóng mờ các phím để thấy kích thước thật
        for (k in keys) {
            paint.color = cKey
            paint.alpha = 110
            c.drawRoundRect(k.draw, 5.5f * dp, 5.5f * dp, paint)
        }
        paint.alpha = 255

        // khung vùng phím
        val frame = RectF(kbLeft + 1.5f * dp, toolbarH, kbRight - 1.5f * dp, keysBottom)
        stroke.color = cAccent
        val sw = stroke.strokeWidth
        stroke.strokeWidth = 2.5f * dp
        c.drawRoundRect(frame, 8 * dp, 8 * dp, stroke)
        stroke.strokeWidth = sw

        // vùng trống phía dưới khi đã đẩy bàn phím lên
        if (options.bottomPadDp > 0) {
            text.color = cSub
            text.textSize = 12 * sd
            c.drawText("khoảng nâng", frame.centerX(), keysBottom + (height - keysBottom) / 2f + 4 * sd, text)
        }

        // các nút kéo
        for (h in Handle.values()) {
            val (hx, hy) = handlePos(h)
            val active = drag == h
            paint.color = if (active) 0xFF0060DF.toInt() else cAccent
            stroke.color = Color.WHITE
            when (h) {
                Handle.TOP -> {
                    tmp.set(hx - 30 * dp, hy - 12 * dp, hx + 30 * dp, hy + 12 * dp)
                    c.drawRoundRect(tmp, 12 * dp, 12 * dp, paint)
                    arrow(c, hx, hy, 0f, -1f); arrow(c, hx, hy, 0f, 1f)
                }
                Handle.LEFT, Handle.RIGHT -> {
                    tmp.set(hx - 12 * dp, hy - 30 * dp, hx + 12 * dp, hy + 30 * dp)
                    c.drawRoundRect(tmp, 12 * dp, 12 * dp, paint)
                    arrow(c, hx, hy, -1f, 0f); arrow(c, hx, hy, 1f, 0f)
                }
                Handle.MOVE -> {
                    c.drawCircle(hx, hy, 24 * dp, paint)
                    arrow(c, hx, hy, 0f, -1f); arrow(c, hx, hy, 0f, 1f)
                    arrow(c, hx, hy, -1f, 0f); arrow(c, hx, hy, 1f, 0f)
                }
            }
        }
        // chú thích ngắn dưới nút giữa
        text.color = cBarText
        text.textSize = 12.5f * sd
        val (mx, my) = handlePos(Handle.MOVE)
        c.drawText("Trên: cao thấp · Hai bên: rộng hẹp", mx, my + 44 * dp, text)
        c.drawText("Giữa: đẩy cả bàn phím lên xuống, sang ngang", mx, my + 62 * dp, text)
        stroke.color = cBarText
    }

    /** mũi tên nhỏ màu trắng từ tâm (cx, cy) theo hướng (ux, uy) */
    private fun arrow(c: Canvas, cx: Float, cy: Float, ux: Float, uy: Float) {
        val s = 4 * dp; val l = 9 * dp
        val tx = cx + ux * l; val ty = cy + uy * l
        val bx = cx + ux * 3 * dp; val by = cy + uy * 3 * dp
        c.drawLine(bx, by, tx, ty, stroke)
        c.drawLine(tx, ty, tx - ux * s - uy * s, ty - uy * s + ux * s, stroke)
        c.drawLine(tx, ty, tx - ux * s + uy * s, ty - uy * s - ux * s, stroke)
    }

    private fun drawGear(c: Canvas, cx: Float, cy: Float) {
        c.drawCircle(cx, cy, 3.2f * dp, stroke)
        c.drawCircle(cx, cy, 7.5f * dp, stroke)
        for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0)
            val x1 = cx + (7.5f * dp) * Math.cos(a).toFloat(); val y1 = cy + (7.5f * dp) * Math.sin(a).toFloat()
            val x2 = cx + (10f * dp) * Math.cos(a).toFloat(); val y2 = cy + (10f * dp) * Math.sin(a).toFloat()
            c.drawLine(x1, y1, x2, y2, stroke)
        }
    }
}
