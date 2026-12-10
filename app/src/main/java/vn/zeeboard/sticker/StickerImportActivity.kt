package vn.zeeboard.sticker

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast

/**
 * Thêm sticker / GIF: mở trình chọn ảnh của Android (không cần quyền đọc bộ nhớ),
 * hoặc nhận ảnh khi anh bấm "Chia sẻ" ảnh sang Zeeboard từ app khác.
 */
class StickerImportActivity : Activity() {
    private val pick = 7
    private val fromKeyboard get() = intent?.getBooleanExtra(EXTRA_FROM_KEYBOARD, false) == true

    companion object {
        const val EXTRA_FROM_KEYBOARD = "fromKeyboard"
        const val EXTRA_SOURCE = "source"
        const val SOURCE_GALLERY = "gallery"
        const val SOURCE_GPHOTOS = "gphotos"
        const val GPHOTOS_PKG = "com.google.android.apps.photos"

        /** các cách mở app thư viện ảnh của máy, tốt nhất trước; không bao giờ gồm Google Photos */
        fun galleryIntents(pm: android.content.pm.PackageManager, self: String): List<Intent> {
            val images = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val galleries = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY), 0)
                .map { it.activityInfo.packageName }.toSet()
            fun isGallery(p: String) = p in galleries || p.contains("gallery", ignoreCase = true)
            val out = ArrayList<Pair<Intent, Int>>()
            fun collect(base: Intent, onlyGalleries: Boolean) {
                for (r in pm.queryIntentActivities(base, 0)) {
                    val a = r.activityInfo ?: continue
                    val p = a.packageName
                    if (p == GPHOTOS_PKG || p == self || p.contains("providers.media") || !a.exported) continue
                    if (onlyGalleries && !isGallery(p)) continue
                    if (out.any { it.first.component?.packageName == p }) continue
                    val system = ((a.applicationInfo?.flags ?: 0) and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                    out.add(Intent(base).setClassName(p, a.name) to (if (system) 2 else 0) + (if (isGallery(p)) 1 else 0))
                }
            }
            collect(Intent(Intent.ACTION_PICK).setDataAndType(images, "image/*"), false)
            collect(Intent(Intent.ACTION_PICK).setDataAndType(images, "vnd.android.cursor.dir/image"), false)
            collect(Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), true)
            return out.sortedByDescending { it.second }.map { it.first }
        }
        /** ảnh vừa chọn từ thư viện (mở từ bàn phím), chờ bàn phím mở khung tạo sticker */
        @Volatile var pendingMake: Uri? = null
        /** app chat đã mở thư viện: ảnh chọn xong chỉ mở khung tạo sticker ở app này */
        @Volatile var returnTo: String? = null
        /** bàn phím nghe: có ảnh mới chờ làm sticker */
        @Volatile var onPending: (() -> Unit)? = null
        /** đang mở thư viện ảnh từ bàn phím (chưa chọn xong) */
        @Volatile var picking = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uris = sharedUris(intent)
        if (uris.isNotEmpty()) { importAll(uris); return }
        if (savedInstanceState != null) return
        if (fromKeyboard) picking = true
        // chọn nguồn từ bàn phím: thư viện ảnh của máy (app Ảnh) hoặc Google Photos
        when (intent?.getStringExtra(EXTRA_SOURCE)) {
            SOURCE_GPHOTOS -> {
                val g = Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "*/*"
                    putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
                    setPackage(GPHOTOS_PKG)
                }
                if (launchExternal(g)) return
                Toast.makeText(this, "Máy chưa có Google Photos, mở thư viện ảnh của máy", Toast.LENGTH_SHORT).show()
                openGallery()
            }
            SOURCE_GALLERY -> openGallery()
            else -> openSystemPicker()
        }
    }

    private fun launchExternal(i: Intent): Boolean = try {
        launchedAt = android.os.SystemClock.uptimeMillis()
        startActivityForResult(i, pick)
        true
    } catch (_: Exception) { launchedAt = 0L; false }

    /**
     * Thư viện ảnh của máy (Ảnh OPPO, Samsung Gallery...). Gọi đích danh app đó: trình chọn ảnh của hệ thống
     * và ACTION_PICK không chỉ định app đều có thể dẫn sang Google Photos.
     */
    private fun openGallery() {
        for (i in galleryIntents(packageManager, packageName)) if (launchExternal(i)) return
        openDocuments()
    }

    /** không có / không dùng được app thư viện: mục Hình ảnh trong trình chọn file của Android (ảnh trong máy) */
    private fun openDocuments() {
        launchedAt = 0L
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                android.provider.DocumentsContract.buildRootUri("com.android.providers.media.documents", "images_root"))
        }
        try { startActivityForResult(i, pick) } catch (e: Exception) { openSystemPicker() }
    }

    /** lúc mở thư viện ngoài (Ảnh máy / Google Photos); 0 = đang dùng trình chọn của hệ thống */
    private var launchedAt = 0L

    private fun openSystemPicker() {
        launchedAt = 0L
        // Android 13+: trình chọn ảnh của hệ thống (lưới ảnh gần đây, chạm một ảnh là xong, giống Messenger)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            try {
                startActivityForResult(Intent(android.provider.MediaStore.ACTION_PICK_IMAGES), pick) // ảnh và video
                return
            } catch (_: Exception) {}
        }
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/gif", "image/png", "image/jpeg", "image/webp", "video/*"))
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try { startActivityForResult(i, pick) } catch (e: Exception) {
            Toast.makeText(this, "Máy không có trình chọn ảnh", Toast.LENGTH_LONG).show(); finish()
        }
    }

    @Suppress("DEPRECATION")
    private fun sharedUris(it: Intent?): List<Uri> {
        if (it == null) return emptyList()
        return when (it.action) {
            Intent.ACTION_SEND -> listOfNotNull(it.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
            Intent.ACTION_SEND_MULTIPLE -> it.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM) ?: emptyList()
            else -> emptyList()
        }
    }

    /** mở từ bàn phím: đóng hẳn task để quay về đúng app đang chat, không lộ màn hình nào của Zeeboard */
    override fun finish() {
        if (fromKeyboard) { picking = false; super.finishAndRemoveTask() } else super.finish()
    }

    override fun onDestroy() {
        if (fromKeyboard) picking = false
        super.onDestroy()
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        android.util.Log.i("ZbTime", "picker returned")
        if (requestCode != pick) { finish(); return }
        if (resultCode != RESULT_OK || data == null) {
            // thư viện của hãng tự mở ở task riêng nên trả "huỷ" ngay lập tức (ảnh chọn xong sẽ không về được):
            // chuyển sang trình chọn luôn trả ảnh về đúng chỗ (Ảnh máy: vẫn là ảnh trong máy, không sang Google Photos)
            if (launchedAt > 0 && android.os.SystemClock.uptimeMillis() - launchedAt < 1500) {
                if (intent?.getStringExtra(EXTRA_SOURCE) == SOURCE_GALLERY) openDocuments() else openSystemPicker()
                return
            }
            finish(); return
        }
        val uris = ArrayList<Uri>()
        data.data?.let { uris.add(it) }
        data.clipData?.let { cd -> for (i in 0 until cd.itemCount) cd.getItemAt(i).uri?.let { if (it !in uris) uris.add(it) } }
        if (uris.isEmpty()) { finish(); return }
        importAll(uris)
    }

    /** thêm vào kho; HEIC hoặc ảnh tĩnh quá lớn thì thu nhỏ thành PNG rồi thêm */
    private fun addOne(u: Uri): java.io.File? = StickerStore.import(this, u)
        ?: if (StickerStore.typeOf(this, u) == "gif") null
        else StickerStore.decodeToCache(this, u, 512)?.let { StickerStore.import(this, Uri.fromFile(it)) }

    private fun importAll(uris: List<Uri>) {
        Thread {
            // một ảnh tĩnh: mở màn hình tạo sticker (Gốc / Đường viền / Đầy đủ); GIF động và nhiều ảnh: thêm luôn
            if (uris.size == 1 && !VideoToGif.isVideo(this, uris[0])) {
                val t = StickerStore.typeOf(this, uris[0])
                if (t != "gif" && fromKeyboard) {
                    // mở từ bàn phím: không giải mã ở đây (ảnh HEIC 50-200 MP mất vài giây), đóng ngay;
                    // bàn phím mở khung tạo sticker và giải mã một lần, thu nhỏ sẵn, như lưới ảnh trên bàn phím.
                    // Ảnh trong thư viện máy (bàn phím đã có quyền xem): dùng thẳng; ảnh nơi khác (Google Photos): chép nguyên file.
                    val u = uris[0]
                    val f = if (u.authority == android.provider.MediaStore.AUTHORITY && RecentPhotos.granted(this) && !RecentPhotos.partial(this)) u
                        else StickerStore.rawCopy(this, u)?.let { Uri.fromFile(it) }
                    // bắt đầu tách chủ thể ngay, trong lúc màn hình quay về app chat
                    if (f != null) StickerMaker.prefetch(this, f)
                    runOnUiThread {
                        if (f != null) pendingMake = f
                        else Toast.makeText(this, "Không đọc được ảnh này", Toast.LENGTH_LONG).show()
                        finish()
                        onPending?.invoke()
                    }
                    return@Thread
                }
                // HEIC / ảnh rất lớn: giải mã sẵn thành PNG nhỏ hơn cho màn tạo sticker
                val heavy = if (t == null) StickerStore.decodeToCache(this, uris[0]) else null
                if ((t != null && t != "gif") || heavy != null) {
                    runOnUiThread {
                        startActivity(Intent(this, StickerEditActivity::class.java)
                            .setData(heavy?.let { Uri.fromFile(it) } ?: uris[0]).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        finish()
                    }
                    return@Thread
                }
            }
            var ok = 0; var bad = 0
            for (u in uris) {
                val src = if (VideoToGif.isVideo(this, u)) {
                    runOnUiThread { Toast.makeText(this, "Đang tạo GIF từ video…", Toast.LENGTH_SHORT).show() }
                    VideoToGif.convert(this, u)?.let { Uri.fromFile(it) }
                } else u
                if (src != null && addOne(src) != null) ok++ else bad++
            }
            runOnUiThread {
                val msg = buildString {
                    append("Đã thêm $ok sticker")
                    if (bad > 0) append(", bỏ qua $bad file (không phải ảnh, hoặc lớn hơn 10 MB)")
                }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                finish()
            }
        }.start()
    }
}
