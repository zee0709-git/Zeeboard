package vn.zeeboard.sticker

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Đổi video thành GIF sticker ngay trên máy: lấy tối đa [MAX_MS] đầu video, 10 khung/giây,
 * cạnh dài tối đa [MAX_SIDE] điểm ảnh. GIF nặng quá [TARGET_BYTES] thì tự làm lại nhỏ hơn
 * (GIF to quá thì gửi chậm và có app không nhận).
 */
object VideoToGif {
    const val MAX_MS = 8000L
    const val FPS = 10
    const val MAX_SIDE = 480
    private val FALLBACK_SIDES = intArrayOf(400, 320)
    const val TARGET_BYTES = 8L * 1024 * 1024

    fun isVideo(ctx: Context, uri: Uri): Boolean =
        (try { ctx.contentResolver.getType(uri) } catch (_: Exception) { null })?.startsWith("video/") == true

    /** Gọi trên luồng phụ. progress(0..1). Trả về file GIF tạm, hoặc null nếu không đọc được video. */
    fun convert(ctx: Context, uri: Uri, progress: (Float) -> Unit = {}): File? {
        val sides = intArrayOf(MAX_SIDE) + FALLBACK_SIDES
        for ((n, side) in sides.withIndex()) {
            val last = n == sides.size - 1
            try {
                return convertAt(ctx, uri, side, if (last) Long.MAX_VALUE else TARGET_BYTES, progress)
            } catch (_: TooBig) { /* thử cỡ nhỏ hơn */ }
        }
        return null
    }

    /** ước lượng GIF sẽ vượt giới hạn: làm lại ở cỡ nhỏ hơn */
    private class TooBig : RuntimeException()

    private class Counting(private val o: java.io.OutputStream) : java.io.OutputStream() {
        var n = 0L
        override fun write(b: Int) { o.write(b); n++ }
        override fun write(b: ByteArray, off: Int, len: Int) { o.write(b, off, len); n += len }
        override fun flush() = o.flush()
        override fun close() = o.close()
    }

    private fun convertAt(ctx: Context, uri: Uri, maxSide: Int, limit: Long, progress: (Float) -> Unit): File? {
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(ctx, uri)
            val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: return null
            if (dur <= 0) return null
            var vw = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: return null
            var vh = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: return null
            val rot = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) { val t = vw; vw = vh; vh = t }
            val s = min(1f, maxSide.toFloat() / max(vw, vh))
            val w = max(2, (vw * s).roundToInt()); val h = max(2, (vh * s).roundToInt())
            val len = min(dur, MAX_MS)
            val frames = max(1, (len * FPS / 1000).toInt())
            val step = 1000L / FPS
            val out = File(File(ctx.cacheDir, "gif").apply { mkdirs(); listFiles()?.forEach { it.delete() } },
                "v_${System.currentTimeMillis()}.gif")
            val counter = Counting(out.outputStream().buffered())
            counter.use { os ->
                val enc = GifEncoder(os, w, h)
                val px = IntArray(w * h)
                var written = 0
                for (i in 0 until frames) {
                    val tUs = i * step * 1000
                    val bmp: Bitmap = (if (Build.VERSION.SDK_INT >= 27)
                        mmr.getScaledFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST, w, h)
                    else mmr.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST)) ?: continue
                    val f = if (bmp.width == w && bmp.height == h) bmp else Bitmap.createScaledBitmap(bmp, w, h, true)
                    f.getPixels(px, 0, w, 0, 0, w, h)
                    enc.addFrame(px, 100 / FPS)
                    written++
                    progress((i + 1f) / frames)
                    // sau ~15 khung ước lượng cả GIF: quá nặng thì dừng sớm để làm lại nhỏ hơn
                    if (written == 15 && frames > 20 && counter.n.toDouble() / written * frames > limit) {
                        os.close(); out.delete(); throw TooBig()
                    }
                }
                enc.finish()
                if (written == 0) { out.delete(); return null }
            }
            return out
        } catch (e: TooBig) {
            throw e
        } catch (_: Throwable) {
            return null
        } finally {
            try { mmr.release() } catch (_: Throwable) {}
        }
    }
}
