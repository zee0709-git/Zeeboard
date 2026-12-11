package vn.zeeboard.sticker

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.InputStream

/**
 * Kho sticker / GIF của người dùng: ảnh bạn tự thêm từ máy (thư viện ảnh, ảnh đã tải, chia sẻ từ app khác).
 * Lưu trong bộ nhớ riêng của app, không cần mạng.
 */
object StickerStore {
    const val MAX_BYTES = 10L * 1024 * 1024
    const val AUTHORITY = "vn.zeeboard.stickers"

    fun dir(ctx: Context): File = File(ctx.filesDir, "stickers").apply { mkdirs() }

    fun list(ctx: Context): List<File> =
        (dir(ctx).listFiles() ?: emptyArray()).filter { it.isFile && mimeOf(it) != null }
            .sortedByDescending { it.lastModified() }

    fun mimeOf(f: File): String? = when (f.extension.lowercase()) {
        "gif" -> "image/gif"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        else -> null
    }

    fun uriOf(f: File): Uri = Uri.parse("content://$AUTHORITY/s/${f.name}")

    /** Nhận diện loại ảnh theo vài byte đầu (không tin đuôi file). */
    private fun sniff(head: ByteArray, n: Int): String? {
        fun at(i: Int, s: String) = n >= i + s.length && s.indices.all { head[i + it] == s[it].code.toByte() }
        return when {
            at(0, "GIF87a") || at(0, "GIF89a") -> "gif"
            n >= 8 && head[0] == 0x89.toByte() && at(1, "PNG") -> "png"
            n >= 3 && head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte() && head[2] == 0xFF.toByte() -> "jpg"
            at(0, "RIFF") && at(8, "WEBP") -> "webp"
            else -> null
        }
    }

    private fun newFile(ctx: Context, ext: String) =
        File(dir(ctx), "st_${System.currentTimeMillis()}_${(Math.random() * 1e6).toInt()}.$ext")

    /** Lưu sticker đã chỉnh (PNG giữ nền trong suốt). */
    fun saveBitmap(ctx: Context, bmp: android.graphics.Bitmap): File? {
        val out = newFile(ctx, "png")
        return try {
            out.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            out
        } catch (e: Exception) { out.delete(); null }
    }

    /** Loại ảnh của một Uri ("gif", "png", "jpg", "webp") theo vài byte đầu, null nếu không phải ảnh. */
    fun typeOf(ctx: Context, uri: Uri): String? = try {
        ctx.contentResolver.openInputStream(uri)?.use { ins ->
            val head = ByteArray(16)
            var n = 0
            while (n < head.size) { val r = ins.read(head, n, head.size - n); if (r <= 0) break; n += r }
            sniff(head, n)
        }
    } catch (e: Exception) { null }

    /**
     * Giải mã ảnh bất kỳ (JPG, PNG, WebP, HEIC/HEIF, AVIF…, kể cả ảnh vài chục MB) rồi thu nhỏ cạnh dài
     * về tối đa [maxSide] px, lưu PNG vào thư mục tạm để khung tạo sticker mở được. null nếu không đọc được.
     */
    fun decodeToCache(ctx: Context, uri: Uri, maxSide: Int = 1600): File? = try {
        val bmp = decode(ctx, uri, maxSide) ?: throw IllegalStateException("decode")
        val dir = File(ctx.cacheDir, "paste").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val out = File(dir, "p_${System.currentTimeMillis()}.png")
        out.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        out
    } catch (e: Throwable) { null }

    /** Giải mã ảnh, cạnh dài tối đa [maxSide] px. null nếu không đọc được. */
    fun decode(ctx: Context, uri: Uri, maxSide: Int): android.graphics.Bitmap? = try {
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            val src = android.graphics.ImageDecoder.createSource(ctx.contentResolver, uri)
            android.graphics.ImageDecoder.decodeBitmap(src) { dec, info, _ ->
                val w = info.size.width; val h = info.size.height
                val s = maxSide.toFloat() / maxOf(w, h)
                if (s < 1f) dec.setTargetSize(maxOf(1, (w * s).toInt()), maxOf(1, (h * s).toInt()))
                dec.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else decodeOld(ctx, uri, maxSide)
    } catch (e: Throwable) { null }

    // ---------------- ảnh đã sao chép, chờ gửi vào ô chat ----------------
    /** nơi để bản sao ảnh sắp gửi; app nhận đọc qua StickerProvider */
    fun sendDir(ctx: Context): File = File(ctx.cacheDir, "send").apply { mkdirs() }

    fun sendUriOf(f: File): Uri = Uri.parse("content://$AUTHORITY/c/${f.name}")

    /**
     * Chép ảnh trong clipboard ra để gửi. Giữ nguyên file nếu ô chat nhận loại đó ([accepts]),
     * không thì (HEIC, file quá lớn, loại ô chat không nhận) đổi sang JPG / PNG. null nếu không đọc được.
     */
    fun prepareSend(ctx: Context, uri: Uri, accepts: (String) -> Boolean): File? = try {
        val dir = sendDir(ctx)
        // bản cũ giữ lại 1 ngày, phòng app nhận còn đang tải lên
        val old = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        dir.listFiles()?.forEach { if (it.lastModified() < old) it.delete() }
        val raw = import(ctx, uri, dir)
        if (raw != null && accepts(mimeOf(raw)!!)) raw
        else {
            raw?.delete()
            decode(ctx, uri, 2560)?.let { bmp ->
                val png = if (bmp.hasAlpha()) accepts("image/png") || !accepts("image/jpeg")
                    else accepts("image/png") && !accepts("image/jpeg")
                val out = File(dir, "p_${System.currentTimeMillis()}." + if (png) "png" else "jpg")
                out.outputStream().use {
                    if (png) bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                    else bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it)
                }
                bmp.recycle()
                out
            }
        }
    } catch (e: Throwable) { null }

    /** Android 8 (chưa có ImageDecoder): giải mã bằng BitmapFactory, bỏ bớt điểm ảnh khi đọc rồi thu nhỏ cho đúng [maxSide]. */
    private fun decodeOld(ctx: Context, uri: Uri, maxSide: Int): android.graphics.Bitmap? {
        val cr = ctx.contentResolver
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val b = cr.openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val s = maxSide.toFloat() / maxOf(b.width, b.height)
        if (s >= 1f) return b
        val r = android.graphics.Bitmap.createScaledBitmap(b, maxOf(1, (b.width * s).toInt()), maxOf(1, (b.height * s).toInt()), true)
        if (r !== b) b.recycle()
        return r
    }

    /** Chép nguyên file (mọi định dạng, kể cả HEIC) vào thư mục tạm, không giải mã: nhanh. Tối đa 200 MB. */
    fun rawCopy(ctx: Context, uri: Uri): File? = try {
        val dir = File(ctx.cacheDir, "paste").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val out = File(dir, "p_${System.currentTimeMillis()}")
        var total = 0L
        ctx.contentResolver.openInputStream(uri)!!.use { ins ->
            out.outputStream().use { os ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    val r = ins.read(buf); if (r <= 0) break
                    total += r; if (total > 200L * 1024 * 1024) throw IllegalStateException("too big")
                    os.write(buf, 0, r)
                }
            }
        }
        if (total > 0) out else { out.delete(); null }
    } catch (e: Throwable) { null }

    /** Chép ảnh (vd. ảnh trong clipboard) vào thư mục tạm của app để màn hình tạo sticker đọc được. */
    fun copyToCache(ctx: Context, uri: Uri): File? {
        val f = import(ctx, uri, File(ctx.cacheDir, "paste").apply { mkdirs(); listFiles()?.forEach { it.delete() } })
        return f
    }

    /** Chép một ảnh vào kho. Trả về file mới, hoặc null nếu không phải ảnh hợp lệ / quá lớn. */
    fun import(ctx: Context, uri: Uri, into: File? = null): File? {
        val input: InputStream = try { ctx.contentResolver.openInputStream(uri) } catch (e: Exception) { null } ?: return null
        input.use { ins ->
            val head = ByteArray(16)
            var n = 0
            while (n < head.size) {
                val r = ins.read(head, n, head.size - n)
                if (r <= 0) break
                n += r
            }
            val ext = sniff(head, n) ?: return null
            val out = if (into != null) File(into, "p_${System.currentTimeMillis()}.$ext") else newFile(ctx, ext)
            var total = n.toLong()
            try {
                out.outputStream().use { os ->
                    os.write(head, 0, n)
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val r = ins.read(buf)
                        if (r <= 0) break
                        total += r
                        if (total > MAX_BYTES) throw IllegalStateException("too big")
                        os.write(buf, 0, r)
                    }
                }
            } catch (e: Exception) {
                out.delete(); return null
            }
            return out
        }
    }

    fun delete(f: File) {
        if (f.parentFile?.name == "stickers") f.delete()
    }
}
