package vn.zeeboard.sticker

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.LruCache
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
import android.widget.TextView
import vn.zeeboard.ui.PanelColors
import java.io.File
import java.util.concurrent.Executors

private fun Context.dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
private fun roundBg(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius }

/** Khung sticker: ảnh / GIF bạn tự thêm. Chạm để gửi, giữ lâu để chọn rồi xoá. */
@SuppressLint("ViewConstructor")
class StickerPanel(
    context: Context,
    private val colors: PanelColors,
    private val onSend: (File) -> Unit,
    private val onAdd: () -> Unit,
    private val onEmoji: () -> Unit,
    private val onBack: () -> Unit,
    /** clipboard đang có ảnh (vd. chủ thể vừa tách trong Ảnh OPPO rồi Sao chép): hiện nút Dán ảnh */
    private val onPaste: (() -> Unit)? = null,
) : LinearLayout(context) {

    private var files: List<File> = emptyList()
    private var selected: File? = null
    private val grid = GridView(context)
    private val empty = TextView(context)
    private val delBtn: TextView
    private val main = Handler(Looper.getMainLooper())
    private val thumbSize = context.dp(84f).toInt()

    companion object {
        private val cache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
        }
        private val loader = Executors.newSingleThreadExecutor()
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(colors.bg)
        val head = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(12f).toInt(), context.dp(6f).toInt(), context.dp(8f).toInt(), context.dp(4f).toInt())
        }
        head.addView(TextView(context).apply {
            text = "Sticker của bạn"
            textSize = 14f
            setTextColor(colors.sub)
        }, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        delBtn = button("Xoá") {
            selected?.let { StickerStore.delete(it); cache.remove(it.path) }
            selected = null
            refresh()
        }.apply { visibility = View.GONE }
        head.addView(delBtn)
        onPaste?.let { p -> head.addView(button("Dán ảnh") { p() }) }
        head.addView(button("＋ Tạo") { onAdd() })
        addView(head, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        empty.apply {
            text = "Chưa có sticker nào.\nBấm \"＋ Tạo\" để chọn ảnh, GIF trong máy.\nTách chủ thể: trong Ảnh, giữ lâu lên người / vật → Chia sẻ → Zeeboard,\nhoặc Sao chép rồi bấm \"Dán ảnh\" ở đây."
            textSize = 14f
            setTextColor(colors.sub)
            gravity = Gravity.CENTER
            setPadding(context.dp(20f).toInt(), context.dp(20f).toInt(), context.dp(20f).toInt(), 0)
        }
        val body = FrameLayout(context)
        body.addView(empty, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        grid.apply {
            numColumns = GridView.AUTO_FIT
            columnWidth = context.dp(80f).toInt()
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            verticalSpacing = context.dp(6f).toInt()
            horizontalSpacing = context.dp(6f).toInt()
            setPadding(context.dp(8f).toInt(), context.dp(2f).toInt(), context.dp(8f).toInt(), context.dp(6f).toInt())
            clipToPadding = false
            adapter = Adapter()
            setOnItemClickListener { _, _, pos, _ ->
                val f = files.getOrNull(pos) ?: return@setOnItemClickListener
                if (selected != null) { selected = if (selected == f) null else f; update() }
                else onSend(f)
            }
            setOnItemLongClickListener { _, _, pos, _ ->
                selected = files.getOrNull(pos); update(); true
            }
        }
        body.addView(grid, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addView(body, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val bar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(4f).toInt(), context.dp(2f).toInt(), context.dp(4f).toInt(), context.dp(4f).toInt())
        }
        bar.addView(button("ABC") { onBack() })
        bar.addView(button("😀 Emoji") { onEmoji() })
        addView(bar, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        refresh()
    }

    private fun button(label: String, action: () -> Unit) = TextView(context).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(colors.text)
        background = roundBg(colors.func, context.dp(6f))
        minWidth = context.dp(48f).toInt()
        setPadding(context.dp(12f).toInt(), context.dp(7f).toInt(), context.dp(12f).toInt(), context.dp(7f).toInt())
        val lp = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.leftMargin = context.dp(6f).toInt()
        layoutParams = lp
        setOnClickListener { action() }
    }

    /** gọi lại khi quay về bàn phím sau khi thêm ảnh */
    fun refresh() {
        files = StickerStore.list(context)
        if (selected != null && selected !in files) selected = null
        update()
    }

    private fun update() {
        empty.visibility = if (files.isEmpty()) View.VISIBLE else View.GONE
        delBtn.visibility = if (selected != null) View.VISIBLE else View.GONE
        (grid.adapter as BaseAdapter).notifyDataSetChanged()
    }

    private fun decode(f: File): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0) return null
        var s = 1
        while (o.outWidth / (s * 2) >= thumbSize && o.outHeight / (s * 2) >= thumbSize) s *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = files.size
        override fun getItem(position: Int) = files[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val cell = (convertView as? FrameLayout) ?: FrameLayout(context).apply {
                layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(80f).toInt())
                addView(ImageView(context).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(context.dp(2f).toInt(), context.dp(2f).toInt(), context.dp(2f).toInt(), context.dp(2f).toInt())
                }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                addView(TextView(context).apply {
                    text = "GIF"; textSize = 10f; setTextColor(Color.WHITE)
                    background = roundBg(0x99000000.toInt(), context.dp(4f))
                    setPadding(context.dp(4f).toInt(), 0, context.dp(4f).toInt(), 0)
                }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                    setMargins(0, 0, context.dp(6f).toInt(), context.dp(6f).toInt())
                })
            }
            val f = files[position]
            val img = cell.getChildAt(0) as ImageView
            val badge = cell.getChildAt(1)
            badge.visibility = if (f.extension.equals("gif", true)) View.VISIBLE else View.GONE
            // không lót ô vuông: sticker có viền hiện đúng hình dạng như khi gửi (giống Messenger)
            cell.background = if (f == selected) roundBg(0x440A84FF, context.dp(12f)) else null
            img.tag = f.path
            val bm = cache.get(f.path)
            if (bm != null) img.setImageBitmap(bm) else {
                img.setImageDrawable(null)
                loader.execute {
                    val b = try { decode(f) } catch (e: Throwable) { null } ?: return@execute
                    cache.put(f.path, b)
                    main.post { if (img.tag == f.path) img.setImageBitmap(b) }
                }
            }
            return cell
        }
    }
}
