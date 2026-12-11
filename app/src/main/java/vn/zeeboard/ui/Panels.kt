package vn.zeeboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

private fun Context.dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

/**
 * Màu các khung phụ (emoji, sticker, clipboard, chỉnh nhanh), lấy từ theme bàn phím.
 * Chữ trong khung nằm trên nền, nên phím trong khung phải cùng sáng / tối với nền: theme có phím trắng trên nền đen
 * thì ô trong khung dùng màu nền pha nhẹ thay cho màu phím. Sáng / tối giữ đúng màu cũ.
 */
class PanelColors(t: KbTheme) {
    constructor(dark: Boolean) : this(if (dark) KbThemes.DARK else KbThemes.LIGHT)
    private val same = t.text == t.barText
    val bg = t.bg
    val key = if (same) t.key else KbThemes.mix(t.bg, t.barText, 0.14f)
    val func = if (same) t.func else KbThemes.mix(t.bg, t.barText, 0.26f)
    val text = t.barText
    val sub = t.sub
}

private fun roundBg(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius }

/** Khung emoji kiểu iOS: lưới emoji, thanh nhóm ở dưới, ô tìm kiếm ở trên. Emoji vẽ bằng font của máy. */
@SuppressLint("ViewConstructor")
class EmojiPanel(
    context: Context,
    private val colors: PanelColors,
    private val searchEnabled: Boolean,
    private val recents: () -> List<String>,
    private val onPick: (String) -> Unit,
    private val onBack: () -> Unit,
    private val onDelete: () -> Unit,
    private val onSearch: () -> Unit,
    /** màu da đang dùng (0 = mặc định) */
    private val tone: () -> Int,
    private val onToneChosen: (Int) -> Unit,
    /** mở khung sticker; null = tắt tính năng sticker */
    private val onStickers: (() -> Unit)?,
) : LinearLayout(context) {

    private val grid = GridView(context)
    private val hint = TextView(context)
    private var search: TextView? = null
    private val toneBar = LinearLayout(context)
    private var current: List<String> = emptyList()
    private val catButtons = ArrayList<TextView>()

    init {
        orientation = VERTICAL
        setBackgroundColor(colors.bg)
        val top = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(8f).toInt(), context.dp(6f).toInt(), context.dp(8f).toInt(), 0)
        }
        // thanh chọn màu da: hiện khi giữ lâu một emoji người / bàn tay
        toneBar.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = roundBg(colors.key, context.dp(10f))
        }
        top.addView(toneBar, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(44f).toInt()))
        if (searchEnabled) {
            search = TextView(context).apply {
                text = "🔍  Tìm emoji (gõ tiếng Việt)"
                setTextColor(colors.sub)
                textSize = 15f
                background = roundBg(colors.key, context.dp(9f))
                setPadding(context.dp(12f).toInt(), context.dp(7f).toInt(), context.dp(12f).toInt(), context.dp(7f).toInt())
                setOnClickListener { onSearch() }
            }
            top.addView(search, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        hint.apply {
            textSize = 13f
            setTextColor(colors.sub)
            setPadding(context.dp(10f).toInt(), 0, 0, 0)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        top.addView(hint, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, if (searchEnabled) 0.8f else 1f))
        addView(top, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        grid.apply {
            numColumns = GridView.AUTO_FIT
            columnWidth = context.dp(46f).toInt()
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            verticalSpacing = context.dp(2f).toInt()
            setPadding(context.dp(4f).toInt(), context.dp(4f).toInt(), context.dp(4f).toInt(), 0)
            clipToPadding = false
            adapter = EmojiAdapter()
            setOnItemClickListener { _, _, pos, _ ->
                hideTones()
                current.getOrNull(pos)?.let { onPick(SkinTone.apply(it, tone())) }
            }
            setOnItemLongClickListener { _, _, pos, _ ->
                val e = current.getOrNull(pos)
                if (e != null) {
                    if (SkinTone.supports(e)) showTones(SkinTone.strip(e))
                    else { hideTones(); hint.text = "$e  " + (EmojiData.find(e)?.name ?: "") }
                }
                true
            }
        }
        addView(grid, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val bar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(4f).toInt(), context.dp(2f).toInt(), context.dp(4f).toInt(), context.dp(4f).toInt())
        }
        bar.addView(funcButton("ABC") { onBack() })
        // nút Sticker ngay cạnh ABC
        if (onStickers != null) {
            bar.addView(funcButton("Sticker") { onStickers.invoke() }.apply { minWidth = context.dp(44f).toInt() },
                LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(4f).toInt(); rightMargin = context.dp(4f).toInt() })
        }
        // các nhóm emoji chia đều phần giữa Sticker và ⌫, không vuốt; màn hẹp thì biểu tượng tự nhỏ lại cho vừa
        val cats = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        catButtons.add(catButton("🕘", "Hay dùng") { showList(recents(), "Hay dùng") })
        EmojiData.categories.forEach { c -> catButtons.add(catButton(c.icon, c.title) { showList(c.items.map { it.ch }, c.title) }) }
        catButtons.forEach { cats.addView(it, LayoutParams(0, context.dp(40f).toInt(), 1f)) }
        bar.addView(cats, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(funcButton("⌫") { onDelete() })
        addView(bar, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val r = recents()
        if (r.isNotEmpty()) showList(r, "Hay dùng") else showList(EmojiData.categories[0].items.map { it.ch }, EmojiData.categories[0].title)
    }

    private fun funcButton(label: String, action: () -> Unit) = TextView(context).apply {
        text = label
        textSize = 15f
        gravity = Gravity.CENTER
        setTextColor(colors.text)
        background = roundBg(colors.func, context.dp(6f))
        minWidth = context.dp(52f).toInt()
        setPadding(context.dp(8f).toInt(), context.dp(8f).toInt(), context.dp(8f).toInt(), context.dp(8f).toInt())
        setOnClickListener { action() }
    }

    /** nút nhóm emoji: cỡ biểu tượng to nhất 20sp, ô hẹp thì tự nhỏ lại cho vừa (không bị cắt) */
    @android.annotation.SuppressLint("AppCompatCustomView") // app không dùng AppCompat
    private class FitIcon(ctx: Context) : TextView(ctx) {
        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            val room = w - paddingLeft - paddingRight
            if (room <= 0) return
            val sp = resources.displayMetrics.scaledDensity
            var size = 20f
            while (size > 10f) {
                paint.textSize = size * sp
                if (paint.measureText(text.toString()) <= room) break
                size -= 1f
            }
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        }
    }

    private fun catButton(icon: String, title: String, action: () -> Unit) = FitIcon(context).apply {
        textSize = 20f
        text = icon
        gravity = Gravity.CENTER
        contentDescription = title
        maxLines = 1
        includeFontPadding = false
        setPadding(context.dp(1f).toInt(), context.dp(4f).toInt(), context.dp(1f).toInt(), context.dp(4f).toInt())
        setOnClickListener { action() }
    }

    /** Hiện 6 màu da của emoji [base]; chạm một màu là gõ emoji đó và nhớ màu cho lần sau. */
    private fun showTones(base: String) {
        toneBar.removeAllViews()
        for (t in 0..5) {
            toneBar.addView(TextView(context).apply {
                text = SkinTone.apply(base, t)
                textSize = 25f
                gravity = Gravity.CENTER
                contentDescription = SkinTone.LABELS[t]
                if (t == tone()) background = roundBg(0x330A84FF, context.dp(8f))
                setOnClickListener {
                    onToneChosen(t)
                    onPick(SkinTone.apply(base, t))
                    hideTones()
                    (grid.adapter as BaseAdapter).notifyDataSetChanged()
                }
            }, LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        toneBar.visibility = View.VISIBLE
        search?.visibility = View.GONE
        hint.visibility = View.GONE
    }

    private fun hideTones() {
        if (toneBar.visibility != View.VISIBLE) return
        toneBar.visibility = View.GONE
        search?.visibility = View.VISIBLE
        hint.visibility = View.VISIBLE
    }

    private fun showList(list: List<String>, title: String) {
        hideTones()
        current = list
        hint.text = if (list.isEmpty()) "Chưa có emoji hay dùng" else title
        (grid.adapter as BaseAdapter).notifyDataSetChanged()
        grid.setSelection(0)
    }

    private inner class EmojiAdapter : BaseAdapter() {
        override fun getCount() = current.size
        override fun getItem(position: Int) = current[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val tv = (convertView as? TextView) ?: TextView(context).apply {
                textSize = 27f
                gravity = Gravity.CENTER
                layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(48f).toInt())
            }
            tv.text = SkinTone.apply(current[position], tone())
            return tv
        }
    }
}

/** Khung clipboard: mục gần đây (trong 1 giờ) và mục đã ghim. Chạm để dán, giữ lâu để ghim / bỏ ghim. */
@SuppressLint("ViewConstructor")
class ClipPanel(
    context: Context,
    private val colors: PanelColors,
    private val store: ClipStore,
    private val onPaste: (String) -> Unit,
    private val onBack: () -> Unit,
    /** ảnh đang nằm trong clipboard: hiện một hàng để chạm là gửi; null = không có */
    private val image: android.net.Uri? = null,
    private val onImage: (android.net.Uri) -> Unit = {},
) : LinearLayout(context) {

    private val list = ListView(context)
    private val empty = TextView(context)
    private var items: List<ClipStore.Item> = emptyList()

    init {
        orientation = VERTICAL
        setBackgroundColor(colors.bg)
        val head = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(12f).toInt(), context.dp(6f).toInt(), context.dp(8f).toInt(), context.dp(4f).toInt())
        }
        head.addView(TextView(context).apply {
            text = "Clipboard · giữ lâu để ghim"
            textSize = 14f
            setTextColor(colors.sub)
        }, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(button("Xoá hết") { store.clearUnpinned(); refresh() })
        head.addView(button("Xong") { onBack() })
        addView(head, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        image?.let { addView(imageRow(it)) }

        empty.apply {
            text = "Chưa có gì. Văn bản bạn sao chép sẽ hiện ở đây trong 1 giờ."
            textSize = 14f
            setTextColor(colors.sub)
            gravity = Gravity.CENTER
            setPadding(context.dp(24f).toInt(), context.dp(24f).toInt(), context.dp(24f).toInt(), 0)
        }
        addView(empty, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        list.apply {
            divider = null
            dividerHeight = context.dp(6f).toInt()
            setPadding(context.dp(8f).toInt(), 0, context.dp(8f).toInt(), context.dp(6f).toInt())
            clipToPadding = false
            adapter = Adapter()
            setOnItemClickListener { _, _, pos, _ -> items.getOrNull(pos)?.let { onPaste(it.text) } }
            setOnItemLongClickListener { _, _, pos, _ ->
                items.getOrNull(pos)?.let { store.togglePin(it); refresh() }
                true
            }
        }
        addView(list, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        refresh()
    }

    private fun button(label: String, action: () -> Unit) = TextView(context).apply {
        text = label
        textSize = 14f
        setTextColor(colors.text)
        background = roundBg(colors.func, context.dp(6f))
        setPadding(context.dp(12f).toInt(), context.dp(6f).toInt(), context.dp(12f).toInt(), context.dp(6f).toInt())
        val lp = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.leftMargin = context.dp(6f).toInt()
        layoutParams = lp
        setOnClickListener { action() }
    }

    /** ảnh thu nhỏ + chữ; chạm để gửi vào ô chat */
    private fun imageRow(uri: android.net.Uri) = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = roundBg(colors.key, context.dp(8f))
        val pad = context.dp(6f).toInt()
        setPadding(pad, pad, pad, pad)
        val thumb = android.widget.ImageView(context).apply {
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            background = roundBg(colors.func, context.dp(6f))
            clipToOutline = true
        }
        addView(thumb, LayoutParams(context.dp(52f).toInt(), context.dp(52f).toInt()))
        addView(TextView(context).apply {
            text = "Ảnh vừa sao chép · chạm để gửi"
            textSize = 15f
            setTextColor(colors.text)
            setPadding(context.dp(12f).toInt(), 0, 0, 0)
        }, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            val m = context.dp(8f).toInt()
            setMargins(m, 0, m, pad)
        }
        setOnClickListener {
            setOnClickListener(null) // chạm liền hai lần không gửi hai ảnh
            onImage(uri)
        }
        val app = context.applicationContext
        Thread {
            val b = vn.zeeboard.sticker.StickerStore.decode(app, uri, 200)
            if (b != null) android.os.Handler(android.os.Looper.getMainLooper()).post { thumb.setImageBitmap(b) }
        }.start()
    }

    fun refresh() {
        items = store.items()
        empty.visibility = if (items.isEmpty() && image == null) View.VISIBLE else View.GONE
        (list.adapter as BaseAdapter).notifyDataSetChanged()
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val tv = (convertView as? TextView) ?: TextView(context).apply {
                textSize = 15f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(colors.text)
                background = roundBg(colors.key, context.dp(8f))
                setPadding(context.dp(12f).toInt(), context.dp(10f).toInt(), context.dp(12f).toInt(), context.dp(10f).toInt())
            }
            val it = items[position]
            tv.text = (if (it.pinned) "📌 " else "") + it.text
            return tv
        }
    }
}
