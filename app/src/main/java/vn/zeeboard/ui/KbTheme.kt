package vn.zeeboard.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import java.io.File

/**
 * Bộ màu của bàn phím. Mọi chỗ vẽ (phím, thanh công cụ, bàn phím số, khung emoji / sticker / chỉnh nhanh)
 * đều lấy màu ở đây, nên thêm theme chỉ là thêm một bộ màu.
 *
 * [text] là chữ trên phím; [barText] / [sub] là chữ và biểu tượng vẽ thẳng trên nền (thanh công cụ),
 * vì nền và phím có thể khác hẳn nhau (phím trắng trên nền đen).
 */
data class KbTheme(
    val id: String,
    val name: String,
    val bg: Int,
    val key: Int,
    val func: Int,
    val text: Int,
    val barText: Int,
    val sub: Int,
    val shadow: Int,
    val padBg: Int,
    val pKey: Int,
    val pKeyDown: Int,
    val pFunc: Int,
    val pFuncDown: Int,
    val pText: Int,
    val pFuncText: Int,
    /** nền tối: thanh điều hướng của máy dùng biểu tượng sáng */
    val dark: Boolean,
    /** ảnh nền (đã thu nhỏ), vẽ phủ kín bàn phím; phím hơi trong để thấy ảnh */
    val image: Bitmap? = null,
    /** làm tối ảnh nền, 0..255 */
    val dim: Int = 0,
    /** phần ảnh dùng làm nền (bạn chỉnh trong màn hình Chỉnh khung ảnh) */
    val crop: BgCrop = BgCrop(),
)

/**
 * Khung cắt ảnh nền, không phụ thuộc cỡ bàn phím: tâm khung theo tỉ lệ ảnh (0..1) và độ phóng.
 * zoom 1 = phần lớn nhất vừa khít bàn phím (không méo), 2 = phóng to gấp đôi...
 * Đổi chiều cao / bề rộng bàn phím thì khung tự tính lại quanh đúng tâm đó.
 */
data class BgCrop(val cx: Float = 0.5f, val cy: Float = 0.5f, val zoom: Float = 1f) {
    companion object { const val MAX_ZOOM = 5f }
}

object KbThemes {
    /** sáng, tối: giữ đúng màu cũ của Zeeboard */
    val LIGHT = KbTheme(
        "light", "Sáng", 0xFFD3D6DC.toInt(), 0xFFFFFFFF.toInt(), 0xFFAAB0BA.toInt(), Color.BLACK, Color.BLACK,
        0xFF5A5D63.toInt(), 0xFF8A8C90.toInt(), 0xFFECEDF4.toInt(), 0xFFFFFFFF.toInt(), 0xFFD5D8E3.toInt(),
        0xFFDAE0F9.toInt(), 0xFFBAC5EE.toInt(), 0xFF2E313A.toInt(), 0xFF4A5266.toInt(), false,
    )
    val DARK = KbTheme(
        "dark", "Tối", 0xFF2B2B2D.toInt(), 0xFF6A6A6E.toInt(), 0xFF464649.toInt(), Color.WHITE, Color.WHITE,
        0xFFB0B0B5.toInt(), 0xFF111112.toInt(), 0xFF1E1F25.toInt(), 0xFF3A3C45.toInt(), 0xFF565966.toInt(),
        0xFF3D4868.toInt(), 0xFF56648E.toInt(), 0xFFF1F1F6.toInt(), 0xFFDCE2F9.toInt(), true,
    )

    /** theme có sẵn ngoài sáng / tối (id, tên, màu nền, màu phím, màu phím chức năng) */
    val PRESETS: List<KbTheme> by lazy {
        listOf(
            make("blue", "Xanh dương", 0xFFD2E3F7.toInt(), 0xFFFFFFFF.toInt(), 0xFFA3C4EA.toInt()),
            make("mint", "Xanh lá", 0xFFD3EEDF.toInt(), 0xFFFFFFFF.toInt(), 0xFFA2D6BA.toInt()),
            make("pink", "Hồng", 0xFFF8D9E5.toInt(), 0xFFFFFFFF.toInt(), 0xFFEBB0C7.toInt()),
            make("lavender", "Tím", 0xFFE3DCF5.toInt(), 0xFFFFFFFF.toInt(), 0xFFC2B4E8.toInt()),
            make("sand", "Be", 0xFFEFE5D3.toInt(), 0xFFFFFFFF.toInt(), 0xFFD8C3A0.toInt()),
            make("black", "Đen", 0xFF000000.toInt(), 0xFF1C1C1E.toInt(), 0xFF2E2E31.toInt()),
            make("navy", "Xanh đêm", 0xFF0F1B2D.toInt(), 0xFF26405F.toInt(), 0xFF1A2D47.toInt()),
            make("forest", "Rừng", 0xFF12241C.toInt(), 0xFF2D4B3D.toInt(), 0xFF1E362B.toInt()),
        )
    }

    /** bảng màu cho theme tự chọn (nền và phím) */
    val PALETTE: List<Int> = listOf(
        0xFFFFFFFF, 0xFFD3D6DC, 0xFF8E8E93, 0xFF3A3A3C, 0xFF1C1C1E, 0xFF000000,
        0xFFFFD6D6, 0xFFFF6B6B, 0xFFC0392B, 0xFFFFE5C2, 0xFFFFA94D, 0xFFB35C00,
        0xFFFFF4B8, 0xFFF5C842, 0xFF8A6D00, 0xFFD3EEDF, 0xFF4CAF7D, 0xFF1E5C3E,
        0xFFD2E3F7, 0xFF4A90E2, 0xFF1B3A66, 0xFFE3DCF5, 0xFF9B7FE6, 0xFF4A2F8C,
        0xFFF8D9E5, 0xFFF06292, 0xFF8C1F4A, 0xFFD5F2F2, 0xFF35B5B5, 0xFF0F4F4F,
    ).map { it.toInt() }

    fun all(): List<KbTheme> = listOf(LIGHT, DARK) + PRESETS

    fun byId(id: String): KbTheme? = all().firstOrNull { it.id == id }

    /** độ sáng cảm nhận 0..1 */
    fun luminance(c: Int): Double =
        (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0

    private fun isLight(c: Int) = luminance(c) > 0.55

    private fun lin(c: Int): Double {
        fun ch(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
        return 0.2126 * ch(Color.red(c)) + 0.7152 * ch(Color.green(c)) + 0.0722 * ch(Color.blue(c))
    }

    /** tỉ lệ tương phản WCAG giữa hai màu (1..21) */
    fun contrast(a: Int, b: Int): Double {
        val x = lin(a); val y = lin(b)
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }

    /** chữ đen hay trắng, chọn cái đọc rõ hơn trên tất cả các màu nền cho trước */
    fun ink(vararg on: Int): Int =
        if (on.minOf { contrast(Color.BLACK, it) } >= on.minOf { contrast(Color.WHITE, it) }) Color.BLACK else Color.WHITE

    /** trộn [a] với [b], t = 0 là a, 1 là b */
    fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(x: Int, y: Int) = (x + (y - x) * t).toInt().coerceIn(0, 255)
        return Color.argb(255, ch(Color.red(a), Color.red(b)), ch(Color.green(a), Color.green(b)), ch(Color.blue(a), Color.blue(b)))
    }

    /**
     * Dựng đủ bộ màu từ ba màu chính: chữ trên phím theo độ sáng của phím, chữ trên thanh công cụ theo độ sáng của nền.
     * [func] null: tự tính (tối hơn phím một chút, như phím chức năng của iOS).
     */
    fun make(id: String, name: String, bg: Int, key: Int, func: Int? = null, image: Bitmap? = null, dim: Int = 0): KbTheme {
        val f = func ?: if (isLight(key)) mix(key, Color.BLACK, 0.22f) else mix(key, Color.WHITE, 0.16f)
        val text = ink(key, f)
        val barText = ink(bg)
        val darkBg = barText == Color.WHITE
        // biểu tượng thanh công cụ: nhạt hơn chữ một chút nhưng vẫn rõ trên mọi màu nền
        val sub = mix(barText, bg, 0.3f)
        return KbTheme(
            id, name, bg, key, f, text, barText, sub,
            shadow = if (darkBg) mix(bg, Color.BLACK, 0.6f) else mix(bg, Color.BLACK, 0.3f),
            padBg = bg, pKey = key, pKeyDown = mix(key, text, 0.15f), pFunc = f, pFuncDown = mix(f, text, 0.15f),
            pText = text, pFuncText = ink(f), dark = darkBg, image = image, dim = dim,
        )
    }

    /**
     * Theme tự chọn. Có ảnh nền thì màu nền là màu trung bình của ảnh (sau khi làm tối) để chữ trên thanh công cụ
     * và các khung emoji / sticker hợp với ảnh.
     */
    fun custom(bg: Int, key: Int, image: Bitmap?, dimPercent: Int, crop: BgCrop = BgCrop(), aspect: Float = DEFAULT_ASPECT): KbTheme {
        val dim = (dimPercent.coerceIn(0, 80) * 255 / 100)
        val realBg = if (image != null) mix(average(image, region(image.width, image.height, aspect, crop)), Color.BLACK, dim / 255f) else bg
        return make("custom", "Tự chọn", realBg, key, image = image, dim = dim).copy(crop = crop)
    }

    /** tỉ lệ rộng / cao thường gặp của bàn phím đứng (khi chưa đo được bàn phím thật) */
    const val DEFAULT_ASPECT = 1.45f

    /** đưa khung về hợp lệ: độ phóng 1..MAX_ZOOM, khung không lọt ra ngoài ảnh */
    fun clamp(iw: Int, ih: Int, aspect: Float, c: BgCrop): BgCrop {
        val z = c.zoom.coerceIn(1f, BgCrop.MAX_ZOOM)
        val (rw, rh) = size(iw, ih, aspect, z)
        val hx = rw / 2f / iw; val hy = rh / 2f / ih
        return BgCrop(c.cx.coerceIn(hx, 1f - hx), c.cy.coerceIn(hy, 1f - hy), z)
    }

    /** cỡ phần ảnh (điểm ảnh) cho tỉ lệ khung [aspect] và độ phóng [zoom] */
    private fun size(iw: Int, ih: Int, aspect: Float, zoom: Float): Pair<Float, Float> {
        val a = aspect.coerceIn(0.2f, 10f)
        var w = iw.toFloat(); var h = w / a
        if (h > ih) { h = ih.toFloat(); w = h * a }
        return (w / zoom) to (h / zoom)
    }

    /** phần ảnh (toạ độ điểm ảnh) dùng làm nền cho một khung có tỉ lệ [aspect] */
    fun region(iw: Int, ih: Int, aspect: Float, c: BgCrop): android.graphics.RectF {
        val k = clamp(iw, ih, aspect, c)
        val (rw, rh) = size(iw, ih, aspect, k.zoom)
        val l = k.cx * iw - rw / 2f; val t = k.cy * ih - rh / 2f
        return android.graphics.RectF(l, t, l + rw, t + rh)
    }

    // ---------------- ảnh nền (theme tự chọn) ----------------
    private const val IMAGE = "kb_bg.jpg"
    /** lưu ảnh lớn hơn cỡ bàn phím một chút để còn phóng to được mà không vỡ */
    private const val MAX_SIDE = 2048

    fun imageFile(ctx: Context) = File(ctx.filesDir, IMAGE)

    private var cached: Bitmap? = null
    private var cachedStamp = 0L

    /** ảnh nền đã lưu, giữ trong bộ nhớ tới khi đổi ảnh; null nếu chưa chọn */
    fun loadImage(ctx: Context): Bitmap? {
        val f = imageFile(ctx)
        if (!f.isFile) { cached = null; cachedStamp = 0L; return null }
        val stamp = f.lastModified() * 31 + f.length()
        if (cached != null && stamp == cachedStamp) return cached
        cached = try { BitmapFactory.decodeFile(f.path) } catch (e: Throwable) { null }
        cachedStamp = stamp
        return cached
    }

    /** chép ảnh bạn chọn vào app: thu nhỏ (cạnh dài tối đa MAX_SIDE), xoay đúng chiều, lưu JPEG. false nếu không đọc được ảnh */
    fun saveImage(ctx: Context, uri: Uri): Boolean {
        val cr = ctx.contentResolver
        return try {
            val b = (if (android.os.Build.VERSION.SDK_INT >= 28) decodeNew(ctx, uri) else decodeOld(ctx, uri)) ?: return false
            val tmp = File(ctx.filesDir, "$IMAGE.tmp")
            tmp.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            b.recycle()
            val dst = imageFile(ctx)
            // đổi tên đè thẳng lên ảnh cũ (không xoá trước: lỡ đổi tên lỗi thì vẫn còn ảnh cũ)
            tmp.renameTo(dst) || (dst.delete() && tmp.renameTo(dst))
        } catch (e: Exception) { false } catch (e: OutOfMemoryError) { false }
    }

    /** Android 9+: đọc mọi định dạng máy hỗ trợ (JPG, PNG, WebP, HEIC, AVIF…), tự xoay theo EXIF, thu nhỏ ngay khi đọc */
    @android.annotation.TargetApi(28)
    private fun decodeNew(ctx: Context, uri: Uri): Bitmap? {
        val src = android.graphics.ImageDecoder.createSource(ctx.contentResolver, uri)
        return android.graphics.ImageDecoder.decodeBitmap(src) { dec, info, _ ->
            val w = info.size.width; val h = info.size.height
            val s = MAX_SIDE.toFloat() / maxOf(w, h)
            if (s < 1f) dec.setTargetSize(maxOf(1, (w * s).toInt()), maxOf(1, (h * s).toInt()))
            dec.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }

    /** Android 8: BitmapFactory (JPG, PNG, WebP), xoay theo EXIF bằng tay */
    private fun decodeOld(ctx: Context, uri: Uri): Bitmap? {
        val cr = ctx.contentResolver
        // chỉ đọc kích thước: decodeStream luôn trả null ở chế độ này, kích thước nằm trong bounds
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        var b = cr.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val rot = try {
            cr.openInputStream(uri)?.use {
                when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                    android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        } catch (e: Exception) { 0 }
        val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(b.width, b.height))
        if (rot != 0 || scale < 1f) {
            val m = Matrix().apply { postScale(scale, scale); postRotate(rot.toFloat()) }
            b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
        }
        return b
    }

    fun removeImage(ctx: Context) { imageFile(ctx).delete(); cached = null; cachedStamp = 0L }

    /** màu trung bình của ảnh, hoặc của phần [area] (lấy mẫu thưa cho nhanh) */
    fun average(b: Bitmap, area: android.graphics.RectF? = null): Int {
        var r = 0L; var g = 0L; var bl = 0L; var n = 0L
        val x0 = (area?.left ?: 0f).toInt().coerceIn(0, b.width - 1)
        val y0 = (area?.top ?: 0f).toInt().coerceIn(0, b.height - 1)
        val x1 = (area?.right ?: b.width.toFloat()).toInt().coerceIn(x0 + 1, b.width)
        val y1 = (area?.bottom ?: b.height.toFloat()).toInt().coerceIn(y0 + 1, b.height)
        val stepX = maxOf(1, (x1 - x0) / 40); val stepY = maxOf(1, (y1 - y0) / 40)
        var y = y0
        while (y < y1) {
            var x = x0
            while (x < x1) {
                val c = b.getPixel(x, y)
                r += Color.red(c); g += Color.green(c); bl += Color.blue(c); n++
                x += stepX
            }
            y += stepY
        }
        if (n == 0L) return Color.GRAY
        return Color.rgb((r / n).toInt(), (g / n).toInt(), (bl / n).toInt())
    }
}
