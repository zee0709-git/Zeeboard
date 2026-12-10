package vn.zeeboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View

/**
 * Chỉnh khung ảnh nền: khung giữa màn hình đúng tỉ lệ bàn phím, ảnh nằm dưới.
 * Một ngón kéo để dời ảnh, hai ngón để phóng to / thu nhỏ (giữ nguyên điểm giữa hai ngón).
 * Ảnh không bao giờ hở ra khỏi khung và không méo.
 */
@SuppressLint("ViewConstructor")
class CropView(
    context: Context,
    private val bmp: Bitmap,
    /** tỉ lệ rộng / cao của bàn phím */
    private val aspect: Float,
    start: BgCrop,
    /** độ làm tối ảnh 0..255, để xem trước đúng như trên bàn phím */
    private val dim: Int,
    private val onChange: (BgCrop) -> Unit = {},
) : View(context) {

    var crop: BgCrop = KbThemes.clamp(bmp.width, bmp.height, aspect, start)
        private set

    /** khung (toạ độ màn hình) tương ứng với bàn phím */
    val frame = RectF()

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
    private val imgPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val shade = Paint().apply { color = 0xB0000000.toInt() }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFFFFFFFF.toInt() }
    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x40FFFFFF }
    private val m = Matrix()
    private val tmp = RectF()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val pad = dp(16f)
        var fw = w - 2 * pad
        var fh = fw / aspect
        if (fh > h - 2 * pad) { fh = h - 2 * pad; fw = fh * aspect }
        frame.set((w - fw) / 2f, (h - fh) / 2f, (w + fw) / 2f, (h + fh) / 2f)
        border.strokeWidth = dp(2f)
    }

    fun set(c: BgCrop) {
        crop = KbThemes.clamp(bmp.width, bmp.height, aspect, c)
        onChange(crop)
        invalidate()
    }

    /** dời ảnh theo ngón tay [dx], [dy] (điểm ảnh màn hình) */
    fun pan(dx: Float, dy: Float) {
        if (frame.width() <= 0f) return
        val r = KbThemes.region(bmp.width, bmp.height, aspect, crop)
        val k = r.width() / frame.width() // điểm ảnh gốc trên một điểm màn hình
        set(crop.copy(cx = crop.cx - dx * k / bmp.width, cy = crop.cy - dy * k / bmp.height))
    }

    /** phóng to [f] lần quanh điểm màn hình ([fx], [fy]): điểm ảnh dưới ngón tay đứng yên */
    fun zoomBy(f: Float, fx: Float = frame.centerX(), fy: Float = frame.centerY()) {
        if (frame.width() <= 0f) return
        val r = KbThemes.region(bmp.width, bmp.height, aspect, crop)
        val ix = r.left + (fx - frame.left) / frame.width() * r.width()
        val iy = r.top + (fy - frame.top) / frame.height() * r.height()
        val z = (crop.zoom * f).coerceIn(1f, BgCrop.MAX_ZOOM)
        val nw = r.width() * crop.zoom / z; val nh = r.height() * crop.zoom / z
        val left = ix - (fx - frame.left) / frame.width() * nw
        val top = iy - (fy - frame.top) / frame.height() * nh
        set(BgCrop((left + nw / 2) / bmp.width, (top + nh / 2) / bmp.height, z))
    }

    private val scaler = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean { zoomBy(d.scaleFactor, d.focusX, d.focusY); return true }
    })
    private var lastX = 0f
    private var lastY = 0f
    private var lastCount = 0

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaler.onTouchEvent(e)
        // tâm các ngón: thêm / bớt ngón thì lấy lại điểm mốc, không giật
        var sx = 0f; var sy = 0f
        val up = if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) e.actionIndex else -1
        var n = 0
        for (i in 0 until e.pointerCount) if (i != up) { sx += e.getX(i); sy += e.getY(i); n++ }
        if (n == 0) return true
        val x = sx / n; val y = sy / n
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> parent?.requestDisallowInterceptTouchEvent(true)
            MotionEvent.ACTION_MOVE -> if (n == lastCount) pan(x - lastX, y - lastY)
        }
        lastX = x; lastY = y; lastCount = n
        return true
    }

    override fun onDraw(c: Canvas) {
        if (frame.width() <= 0f) return
        val r = KbThemes.region(bmp.width, bmp.height, aspect, crop)
        val s = frame.width() / r.width()
        m.setScale(s, s)
        m.postTranslate(frame.left - r.left * s, frame.top - r.top * s)
        c.drawBitmap(bmp, m, imgPaint)
        // độ làm tối như trên bàn phím (chỉ trong khung)
        if (dim > 0) { shade.color = dim shl 24; c.drawRect(frame, shade) }
        // các hàng phím mờ để dễ hình dung
        val rows = 4.6f
        val gap = frame.width() * 0.012f
        val kh = frame.height() / rows
        for (row in 0 until 4) {
            val y = frame.top + kh * (0.6f + row)
            val cols = if (row == 3) 1 else 10
            val kw = (frame.width() - gap * (cols + 1)) / cols
            for (i in 0 until cols) {
                val x = frame.left + gap + i * (kw + gap)
                tmp.set(x, y + gap, x + (if (row == 3) frame.width() - 2 * gap else kw), y + kh - gap)
                if (row == 3) tmp.inset(frame.width() * 0.25f, 0f)
                c.drawRoundRect(tmp, gap * 2, gap * 2, keyPaint)
            }
        }
        // phần ngoài khung tối hẳn
        shade.color = 0xB0000000.toInt()
        c.drawRect(0f, 0f, width.toFloat(), frame.top, shade)
        c.drawRect(0f, frame.bottom, width.toFloat(), height.toFloat(), shade)
        c.drawRect(0f, frame.top, frame.left, frame.bottom, shade)
        c.drawRect(frame, border)
        c.drawRect(frame.right, frame.top, width.toFloat(), frame.bottom, shade)
    }
}
