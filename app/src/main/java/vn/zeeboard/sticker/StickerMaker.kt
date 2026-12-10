package vn.zeeboard.sticker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Từ một ảnh tạo ra 3 kiểu sticker như Messenger. Dùng chung cho bàn phím (tạo ngay trên bàn phím)
 * và màn hình tạo sticker (khi chia sẻ ảnh từ app khác). Gọi make() trên luồng phụ.
 */
object StickerMaker {
    const val ORIGINAL = "original"
    const val OUTLINE = "outline"
    const val FULL = "full"
    val STYLES = listOf(ORIGINAL to "Gốc", OUTLINE to "Đường viền", FULL to "Đầy đủ")

    /** styles: kiểu -> ảnh (thiếu Gốc-tách-nền / Đường viền nếu không tách được chủ thể); msg: lời nhắn */
    class Made(val styles: Map<String, Bitmap>, val msg: String, val hasCut: Boolean)

    fun decode(ctx: Context, uri: Uri, maxSide: Int): Bitmap? = try {
        val t0 = android.os.SystemClock.uptimeMillis()
        val raw: Bitmap? = if (Build.VERSION.SDK_INT >= 28) {
            // ImageDecoder tự xoay ảnh theo EXIF
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width; val h = info.size.height
                // giải mã lấy mẫu (bỏ bớt điểm ảnh ngay khi giải mã) rồi thu nhỏ nốt: nhanh hơn nhiều với ảnh lớn
                var sample = 1
                while (max(w, h) / (sample * 2) >= maxSide) sample *= 2
                if (sample > 1) d.setTargetSampleSize(sample)
            }.also { android.util.Log.i("ZbTime", "decode full ${it.width}x${it.height} ${android.os.SystemClock.uptimeMillis() - t0}ms") }
        } else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            var sample = 1
            while (max(o.outWidth, o.outHeight) / (sample * 2) >= maxSide) sample *= 2
            val o2 = BitmapFactory.Options().apply { inSampleSize = sample }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) }
        }
        raw?.let { scaleDown(it.copy(Bitmap.Config.ARGB_8888, false), maxSide) }
    } catch (e: Exception) { null } catch (e: OutOfMemoryError) { null }

    fun scaleDown(b: Bitmap, maxSide: Int): Bitmap {
        val s = maxSide.toFloat() / max(b.width, b.height)
        if (s >= 1f) return b
        return Bitmap.createScaledBitmap(b, max(1, (b.width * s).roundToInt()), max(1, (b.height * s).roundToInt()), true)
    }

    private fun toImg(b: Bitmap): StickerFx.Img {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return StickerFx.Img(b.width, b.height, px)
    }

    private fun toBitmap(i: StickerFx.Img): Bitmap = Bitmap.createBitmap(i.px, i.w, i.h, Bitmap.Config.ARGB_8888)

    /** cả ảnh, bo góc; phần trong suốt lót trắng */
    private fun full(b: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val r = min(b.width, b.height) * 0.08f
        val rect = RectF(0f, 0f, b.width.toFloat(), b.height.toFloat())
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.WHITE
        c.drawRoundRect(rect, r, r, p)
        p.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, r, r, p)
        return out
    }

    /** null nếu không mở được ảnh */
    /** xử lý trước ảnh vừa chọn từ thư viện (chạy ngay khi thư viện trả ảnh, trong lúc màn hình quay về app chat) */
    private val pre = HashMap<Uri, java.util.concurrent.FutureTask<Made?>>()

    fun prefetch(ctx: Context, uri: Uri) {
        val app = ctx.applicationContext
        val task = java.util.concurrent.FutureTask { make(app, uri) }
        synchronized(pre) { pre.clear(); pre[uri] = task }
        Thread(task).start()
    }

    /** kết quả đã/đang xử lý trước cho [uri] (chờ nếu đang chạy), hoặc tự xử lý. Mở lại khung cùng ảnh: dùng lại kết quả. */
    fun makeOrPrefetched(ctx: Context, uri: Uri): Made? {
        val task = synchronized(pre) { pre[uri] ?: java.util.concurrent.FutureTask { make(ctx.applicationContext, uri) }.also { pre.clear(); pre[uri] = it } }
        task.run() // chưa chạy thì chạy luôn ở luồng này; đang/đã chạy thì không làm gì
        val made = try { task.get() } catch (_: Throwable) { null }
        // chưa tách được (vd. bộ tách nền đang tải): không giữ kết quả, chọn lại đúng ảnh này sẽ được thử lại
        if (made == null || !made.hasCut) synchronized(pre) { if (pre[uri] === task) pre.remove(uri) }
        return made
    }

    fun make(ctx: Context, uri: Uri): Made? {
        val t0 = android.os.SystemClock.uptimeMillis()
        val base = decode(ctx, uri, 720) ?: return null
        val img = toImg(base)
        val already = StickerFx.hasTransparency(img)
        val t1 = android.os.SystemClock.uptimeMillis()
        val ai = if (already) null else SubjectCutout.cut(ctx, base)
        android.util.Log.i("ZbTime", "cut ${android.os.SystemClock.uptimeMillis() - t1}ms")
        val cut = when {
            already -> img
            ai != null -> toImg(ai)
            else -> StickerFx.removePlainBackground(img)
        }
        val out = LinkedHashMap<String, Bitmap>()
        if (cut != null) {
            val trimmed = StickerFx.trim(cut)
            out[ORIGINAL] = toBitmap(trimmed)
            out[OUTLINE] = toBitmap(StickerFx.outline(trimmed, StickerFx.outlineRadius(trimmed.w, trimmed.h)))
        } else {
            out[ORIGINAL] = base
        }
        out[FULL] = full(base)
        val msg = when {
            already -> "Ảnh đã tách nền. Chọn kiểu rồi bấm Lưu."
            ai != null -> "Đã tự tách chủ thể. Chọn kiểu rồi bấm Lưu."
            cut != null -> "Đã tách nền trơn. " + SubjectCutout.status
            else -> "Chưa tách được chủ thể. " + SubjectCutout.status
        }
        android.util.Log.i("ZbTime", "make total ${android.os.SystemClock.uptimeMillis() - t0}ms")
        return Made(out, msg, cut != null)
    }

    /** lưu sticker gọn nhẹ: cạnh dài tối đa 512 */
    fun save(ctx: Context, b: Bitmap): File? = StickerStore.saveBitmap(ctx, scaleDown(b, 512))
}
