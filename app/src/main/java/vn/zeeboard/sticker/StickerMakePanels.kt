package vn.zeeboard.sticker

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.TextUtils
import android.util.LruCache
import android.util.Size
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import vn.zeeboard.ui.PanelColors
import java.util.concurrent.Executors

private fun Context.dpx(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
private fun Context.dpi(v: Float) = dpx(v).toInt()
private fun rounded(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius }

/** Ảnh gần đây trong máy, đọc thẳng từ thư viện để chọn ngay trên bàn phím (không phải mở app khác). */
object RecentPhotos {
    /** các quyền xin một lần để bàn phím xem được ảnh */
    fun permissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun has(ctx: Context, p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    /** xem được ít nhất một phần ảnh */
    fun granted(ctx: Context) = permissions().any { has(ctx, it) }

    /** Android 14+: bạn chỉ cho xem một số ảnh đã chọn */
    fun partial(ctx: Context) = Build.VERSION.SDK_INT >= 34 &&
        !has(ctx, Manifest.permission.READ_MEDIA_IMAGES) && has(ctx, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)

    /** một ảnh hoặc video trong máy */
    class Media(val uri: Uri, val video: Boolean, val durationMs: Long, val album: String = "")

    /** ảnh và video mới nhất trước */
    fun query(ctx: Context, limit: Int = 100_000): List<Media> {
        if (!granted(ctx)) return emptyList()
        val out = ArrayList<Media>()
        val files = MediaStore.Files.getContentUri("external")
        val type = MediaStore.Files.FileColumns.MEDIA_TYPE
        val img = MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
        val vid = MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
        try {
            ctx.contentResolver.query(files,
                arrayOf(MediaStore.Files.FileColumns._ID, type, MediaStore.Video.VideoColumns.DURATION, MediaStore.MediaColumns.BUCKET_DISPLAY_NAME),
                "$type IN ($img, $vid)", null, "${MediaStore.Files.FileColumns.DATE_ADDED} DESC")?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    val id = c.getLong(0)
                    val isVideo = c.getInt(1) == vid
                    val base = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    out.add(Media(ContentUris.withAppendedId(base, id), isVideo, if (isVideo) c.getLong(2) else 0L, c.getString(3) ?: ""))
                }
            }
        } catch (_: Exception) {}
        return out
    }

    fun thumb(ctx: Context, m: Media, size: Int): Bitmap? =
        if (m.video && Build.VERSION.SDK_INT < 29) try {
            val r = android.media.MediaMetadataRetriever()
            try { r.setDataSource(ctx, m.uri); r.frameAtTime?.let { StickerMaker.scaleDown(it, size * 2) } } finally { r.release() }
        } catch (_: Throwable) { null } else thumb(ctx, m.uri, size)
    fun thumb(ctx: Context, uri: Uri, size: Int): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 29) ctx.contentResolver.loadThumbnail(uri, Size(size, size), null)
        else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            var s = 1
            while (o.outWidth / (s * 2) >= size && o.outHeight / (s * 2) >= size) s *= 2
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }
        }
    } catch (_: Throwable) { null }
}

internal fun Context.headButton(colors: PanelColors, label: String, accent: Boolean = false, action: () -> Unit) = TextView(this).apply {
    text = label
    textSize = 14f
    gravity = Gravity.CENTER
    setTextColor(if (accent) 0xFFFFFFFF.toInt() else colors.text)
    background = rounded(if (accent) 0xFF0A84FF.toInt() else colors.func, dpx(if (accent) 16f else 6f))
    minWidth = dpi(48f)
    setPadding(dpi(14f), dpi(7f), dpi(14f), dpi(7f))
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.leftMargin = dpi(6f)
    layoutParams = lp
    setOnClickListener { action() }
}

/** Bước 1: lưới ảnh gần đây ngay trong bàn phím. */
@SuppressLint("ViewConstructor")
class PhotoPickPanel(
    context: Context,
    private val colors: PanelColors,
    onPick: (RecentPhotos.Media) -> Unit,
    onAllow: () -> Unit,
    onGooglePhotos: () -> Unit,
    /** kéo khung cao gần hết màn hình / thu về cỡ bàn phím */
    private val onExpand: (Boolean) -> Unit,
    onBack: () -> Unit,
) : LinearLayout(context) {
    /** toàn bộ ảnh / video trong máy (mới nhất trước), nạp ở luồng nền */
    private var all: List<RecentPhotos.Media> = emptyList()
    /** đang hiện: tất cả ("Gần đây") hoặc một album */
    private var photos: List<RecentPhotos.Media> = emptyList()
    private var adapter: BaseAdapter? = null
    private val albumRow = LinearLayout(context).apply { orientation = HORIZONTAL }
    private var album: String? = null
    private val main = Handler(Looper.getMainLooper())
    private val thumbPx = context.dpi(110f)
    private val backBtn: TextView
    private val galleryBtn: TextView
    private var expanded = false

    fun expand(on: Boolean) {
        expanded = on
        backBtn.text = if (on) "‹ Thu gọn" else "‹ Sticker"
        galleryBtn.visibility = if (on) View.GONE else View.VISIBLE
        onExpand(on)
    }

    companion object {
        // giới hạn theo dung lượng: đếm theo số ảnh có thể chiếm hàng chục MB và làm bàn phím bị hệ thống tắt
        private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
        }
        private val loader = Executors.newFixedThreadPool(2)
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(colors.bg)
        val granted = RecentPhotos.granted(context)
        val head = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dpi(4f), context.dpi(6f), context.dpi(8f), context.dpi(4f))
        }
        backBtn = context.headButton(colors, "‹ Sticker") { if (expanded) expand(false) else onBack() }
        head.addView(backBtn)
        head.addView(View(context), LayoutParams(0, 1, 1f))
        // mở thư viện ngay trong bàn phím, luôn nằm trên bong bóng chat; chưa có quyền xem ảnh thì hỏi quyền
        galleryBtn = context.headButton(colors, "Ảnh máy") { if (granted) expand(true) else onAllow() }
        head.addView(galleryBtn)
        head.addView(context.headButton(colors, "Google Photos") { onGooglePhotos() })
        addView(head, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        // Android 14+: bạn mới cho xem một số ảnh -> nút xin xem tất cả
        if (granted && RecentPhotos.partial(context)) addView(TextView(context).apply {
            text = "Zeeboard mới được xem một số ảnh. Chạm để cho xem tất cả ảnh ›"
            textSize = 13f; setTextColor(0xFF0A84FF.toInt())
            setPadding(context.dpi(12f), context.dpi(2f), context.dpi(12f), context.dpi(4f))
            setOnClickListener { onAllow() }
        })
        addView(android.widget.HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(context.dpi(4f), 0, context.dpi(4f), context.dpi(4f))
            addView(albumRow)
        }, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        if (!granted) {
            val box = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER
                setPadding(context.dpi(24f), context.dpi(8f), context.dpi(24f), context.dpi(8f))
            }
            box.addView(TextView(context).apply {
                text = "Cho Zeeboard xem ảnh trong máy để chọn và tạo sticker ngay trên bàn phím (kể cả khi đang chat trong bong bóng Messenger). Chỉ hỏi một lần; ảnh không gửi đi đâu."
                textSize = 14f
                setTextColor(colors.sub)
                gravity = Gravity.CENTER
            })
            box.addView(context.headButton(colors, "Cho phép xem ảnh", accent = true) { onAllow() }
                .apply { (layoutParams as LayoutParams).apply { topMargin = context.dpi(12f); leftMargin = 0 } })
            addView(box, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        } else {
            addGrid(onPick)
            // nạp toàn bộ ảnh ở luồng nền (máy nhiều ảnh không làm bàn phím khựng)
            loader.execute {
                val list = RecentPhotos.query(context)
                main.post { all = list; showAlbum(null) }
            }
        }
    }

    /** hàng album: "Gần đây" (tất cả ảnh) rồi các album nhiều ảnh nhất */
    private fun buildAlbums() {
        albumRow.removeAllViews()
        val counts = all.groupingBy { it.album }.eachCount().filterKeys { it.isNotEmpty() }
            .entries.sortedByDescending { it.value }
        val items = listOf<Pair<String?, String>>(null to "Gần đây (${all.size})") + counts.map { it.key to "${it.key} (${it.value})" }
        for ((key, label) in items) {
            albumRow.addView(context.headButton(colors, label, accent = key == album) { showAlbum(key) })
        }
    }

    private fun showAlbum(key: String?) {
        album = key
        photos = if (key == null) all else all.filter { it.album == key }
        buildAlbums()
        adapter?.notifyDataSetChanged()
    }

    private fun addGrid(onPick: (RecentPhotos.Media) -> Unit) {
        val grid = GridView(context).apply {
            numColumns = 4
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            verticalSpacing = context.dpi(3f)
            horizontalSpacing = context.dpi(3f)
            setPadding(context.dpi(4f), 0, context.dpi(4f), context.dpi(4f))
            clipToPadding = false
            adapter = object : BaseAdapter() {
                init { this@PhotoPickPanel.adapter = this }
                override fun getCount() = photos.size
                override fun getItem(position: Int) = photos[position]
                override fun getItemId(position: Int) = position.toLong()
                override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                    val cell = (convertView as? FrameLayout) ?: FrameLayout(context).apply {
                        layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dpi(84f))
                        setBackgroundColor(colors.key)
                        addView(ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP },
                            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                        addView(TextView(context).apply {
                            textSize = 11f; setTextColor(0xFFFFFFFF.toInt())
                            background = rounded(0x99000000.toInt(), context.dpx(4f))
                            setPadding(context.dpi(4f), 0, context.dpi(4f), 0)
                        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                            Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, context.dpi(4f), context.dpi(4f)) })
                    }
                    val iv = cell.getChildAt(0) as ImageView
                    val badge = cell.getChildAt(1) as TextView
                    val u = photos[position]
                    if (u.video) {
                        val sec = (u.durationMs + 500) / 1000
                        badge.text = "▶ ${sec / 60}:${"%02d".format(sec % 60)}"
                        badge.visibility = View.VISIBLE
                    } else badge.visibility = View.GONE
                    val key = u.uri.toString()
                    iv.tag = key
                    val bm = cache.get(key)
                    if (bm != null) iv.setImageBitmap(bm) else {
                        iv.setImageDrawable(null)
                        loader.execute {
                            val b = RecentPhotos.thumb(context, u, thumbPx) ?: return@execute
                            cache.put(key, b)
                            main.post { if (iv.tag == key) iv.setImageBitmap(b) }
                        }
                    }
                    return cell
                }
            }
            setOnItemClickListener { _, _, pos, _ -> photos.getOrNull(pos)?.let(onPick) }
        }
        addView(grid, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }
}

/** Bước 2: tách chủ thể rồi chọn Gốc / Đường viền / Đầy đủ, ngay trong bàn phím. */
@SuppressLint("ViewConstructor")
class StickerMakePanel(
    context: Context,
    private val colors: PanelColors,
    uri: Uri,
    defaultStyle: String,
    private val quick: Boolean,
    private val onStyleChosen: (String) -> Unit,
    private val onDone: (saved: Boolean, message: String?) -> Unit,
) : LinearLayout(context) {
    private val main = Handler(Looper.getMainLooper())
    private val hint = TextView(context)
    private val saveBtn: TextView
    private val progress = ProgressBar(context)
    private val cards = LinkedHashMap<String, FrameLayout>()
    private val labels = HashMap<String, TextView>()
    /** video đã đổi thành GIF (chờ bấm Lưu) */
    private var gifFile: java.io.File? = null
    private var made: StickerMaker.Made? = null
    private var style = defaultStyle
    @Volatile private var cancelled = false

    init {
        orientation = VERTICAL
        setBackgroundColor(colors.bg)
        val head = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dpi(4f), context.dpi(6f), context.dpi(8f), context.dpi(4f))
        }
        head.addView(context.headButton(colors, "Huỷ") { cancelled = true; onDone(false, null) })
        hint.apply {
            text = "Đang tách chủ thể…"
            textSize = 12.5f
            setTextColor(colors.sub)
            maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            setPadding(context.dpi(10f), 0, context.dpi(4f), 0)
        }
        head.addView(hint, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        saveBtn = context.headButton(colors, "Lưu", accent = true) { save() }.apply { isEnabled = false; alpha = 0.4f }
        head.addView(saveBtn)
        addView(head, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val body = FrameLayout(context)
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setPadding(context.dpi(6f), context.dpi(4f), context.dpi(6f), context.dpi(6f))
        }
        for ((key, label) in StickerMaker.STYLES) {
            val col = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(context.dpi(4f), 0, context.dpi(4f), 0)
                setOnClickListener { choose(key, byUser = true) }
            }
            val card = FrameLayout(context).apply {
                background = rounded(colors.key, context.dpx(14f))
                setPadding(context.dpi(8f), context.dpi(8f), context.dpi(8f), context.dpi(8f))
                addView(ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER },
                    FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
            col.addView(card, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            val lbl = TextView(context).apply {
                text = label; textSize = 13f; setTextColor(colors.text); gravity = Gravity.CENTER
                setPadding(0, context.dpi(4f), 0, 0)
            }
            col.addView(lbl, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            labels[key] = lbl
            row.addView(col, LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            cards[key] = card
        }
        body.addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        body.addView(progress, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        addView(body, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        Thread {
            // GIF động: thêm luôn, giữ chuyển động
            if (StickerStore.typeOf(context, uri) == "gif") {
                val f = if (cancelled) null else StickerStore.import(context, uri)
                main.post { if (cancelled) f?.let { StickerStore.delete(it) } else onDone(f != null, if (f != null) "Đã thêm GIF" else "Không thêm được GIF này") }
                return@Thread
            }
            // video: đổi thành GIF động (vài giây đầu)
            if (VideoToGif.isVideo(context, uri)) {
                main.post { hint.text = "Đang tạo GIF từ video…" }
                val g = VideoToGif.convert(context, uri) { p ->
                    main.post { if (!cancelled) hint.text = "Đang tạo GIF từ video… ${(p * 100).toInt()}%" }
                }
                main.post { if (!cancelled) showGif(g) }
                return@Thread
            }
            val m = StickerMaker.makeOrPrefetched(context, uri)
            main.post { if (!cancelled) { show(m); android.util.Log.i("ZbTime", "panel shown") } }
        }.start()
    }

    /** khung đã đóng (chạm ô chat, app nạp lại ô nhập): việc chạy nền không được mở lại khung hay lưu trùng sticker */
    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelled = true
    }

    private fun showGif(f: java.io.File?) {
        if (f == null) { onDone(false, "Không đọc được video này"); return }
        gifFile = f
        progress.visibility = View.GONE
        hint.text = "GIF ${VideoToGif.MAX_MS / 1000} giây đầu video. Bấm Lưu."
        // chỉ còn một ô ở giữa: GIF chạy thử
        for ((key, card) in cards) if (key != StickerMaker.OUTLINE) (card.parent as View).visibility = View.INVISIBLE
        labels[StickerMaker.OUTLINE]?.text = "GIF"
        val card = cards[StickerMaker.OUTLINE]!!
        (card.background as GradientDrawable).setStroke(context.dpi(2.5f), 0xFF0A84FF.toInt())
        val iv = card.getChildAt(0) as ImageView
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                val d = android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(f))
                iv.setImageDrawable(d)
                (d as? android.graphics.drawable.AnimatedImageDrawable)?.start()
            } catch (_: Throwable) { iv.setImageBitmap(BitmapFactory.decodeFile(f.path)) }
        } else iv.setImageBitmap(BitmapFactory.decodeFile(f.path))
        saveBtn.isEnabled = true; saveBtn.alpha = 1f
        if (quick) save()
    }

    private fun show(m: StickerMaker.Made?) {
        if (m == null) { onDone(false, "Không mở được ảnh này"); return }
        made = m
        progress.visibility = View.GONE
        hint.text = m.msg
        for ((key, card) in cards) {
            val b = m.styles[key]
            (card.getChildAt(0) as ImageView).setImageBitmap(b)
            (card.parent as View).alpha = if (b == null) 0.35f else 1f
        }
        saveBtn.isEnabled = true; saveBtn.alpha = 1f
        val want = if (m.styles[style] != null) style else StickerMaker.ORIGINAL
        choose(want, byUser = false)
        if (quick && m.styles[style] != null) save()
    }

    private fun choose(key: String, byUser: Boolean) {
        if (gifFile != null) return
        val m = made ?: return
        if (m.styles[key] == null) { hint.text = m.msg; return }
        style = key
        if (byUser) onStyleChosen(key)
        for ((k, card) in cards) (card.background as GradientDrawable).setStroke(if (k == key) context.dpi(2.5f) else 0, 0xFF0A84FF.toInt())
    }

    private fun save() {
        val g = gifFile
        if (g != null) {
            saveBtn.isEnabled = false
            Thread {
                val f = StickerStore.import(context, Uri.fromFile(g))
                g.delete()
                main.post { if (!cancelled) onDone(f != null, if (f != null) "Đã lưu GIF" else "GIF quá lớn (trên 10 MB) hoặc lỗi khi lưu") }
            }.start()
            return
        }
        val b = made?.styles?.get(style) ?: return
        saveBtn.isEnabled = false
        Thread {
            val f = StickerMaker.save(context, b)
            main.post { if (!cancelled) onDone(f != null, if (f != null) null else "Không lưu được sticker") }
        }.start()
    }
}
