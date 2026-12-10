package vn.zeeboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import vn.zeeboard.Prefs

/**
 * Chỉnh nhanh ngay trên bàn phím (nút bánh răng): giao diện, tách đôi, kiểu gõ, các công tắc hay dùng.
 * Không phải mở app, nên dùng được cả trong bong bóng chat.
 */
@SuppressLint("ViewConstructor")
class QuickPanel(
    context: Context,
    private val colors: PanelColors,
    private val prefs: Prefs,
    /** đã đổi một cài đặt: bàn phím áp dụng lại (giao diện đổi thì panel được dựng lại) */
    private val onChanged: (key: String) -> Unit,
    private val onResize: () -> Unit,
    private val onFullSettings: () -> Unit,
    private val onBack: () -> Unit,
) : LinearLayout(context) {

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
    private fun round(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(9f) }
    private val accent = 0xFF0A84FF.toInt()
    private val body = LinearLayout(context).apply { orientation = VERTICAL }

    companion object {
        /** các công tắc hiện trong khung chỉnh nhanh (tên ngắn cho vừa nút) */
        val QUICK = listOf(
            "vibrate" to "Rung",
            "sound" to "Tiếng bấm",
            "autocorrect" to "Tự sửa lỗi",
            "suggestBar" to "Hiện gợi ý",
            "autoCap" to "Tự viết hoa",
            "punctKeys" to "Phím , . cạnh dấu cách",
            "bubble" to "Bong bóng phím",
            "smartTouch" to "Nhận phím thông minh",
            "doubleSpace" to "Cách 2 lần ra chấm",
            "clipboard" to "Nút clipboard",
            "stickerBtn" to "Nút sticker",
        )
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(colors.bg)
        val head = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f).toInt(), dp(6f).toInt(), dp(8f).toInt(), dp(4f).toInt())
        }
        head.addView(TextView(context).apply {
            text = "Chỉnh nhanh"
            textSize = 15f
            setTextColor(colors.text)
        }, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(chip("Cài đặt đầy đủ", false) { onFullSettings() })
        head.addView(chip("Xong", true) { onBack() })
        addView(head, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(body, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        build()
    }

    private fun build() {
        body.removeAllViews()
        body.setPadding(dp(8f).toInt(), 0, dp(8f).toInt(), dp(8f).toInt())
        choice("Giao diện", listOf("system" to "Hệ thống", "light" to "Sáng", "dark" to "Tối"), prefs.kbTheme) {
            prefs.kbTheme = it; onChanged("kbTheme")
        }
        choice("Tách đôi", listOf("auto" to "Tự động", "on" to "Bật", "off" to "Tắt"), prefs.splitMode) {
            prefs.splitMode = it; onChanged("splitMode"); build()
        }
        choice("Kiểu gõ", listOf("telex" to "Telex", "vni" to "VNI"), prefs.method) {
            prefs.method = it; onChanged("method"); build()
        }
        body.addView(chip("↕  Chỉnh kích thước, vị trí bàn phím", false) { onResize() }.apply {
            gravity = Gravity.CENTER
            layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40f).toInt()).apply { topMargin = dp(6f).toInt() }
        })
        // công tắc: 2 cột
        val items = QUICK.filter { (k, _) -> Prefs.TOGGLES.any { it.key == k && it.available } }
        var row: LinearLayout? = null
        items.forEachIndexed { i, (key, label) ->
            if (i % 2 == 0) {
                row = LinearLayout(context).apply { orientation = HORIZONTAL }
                body.addView(row, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40f).toInt()).apply { topMargin = dp(6f).toInt() })
            }
            val forced = prefs.forcedOn(key)
            val on = forced || prefs.on(key)
            row!!.addView(chip((if (on) "✓  " else "") + label, on) {
                if (!forced) { prefs.set(key, !prefs.on(key)); onChanged(key); build() }
            }.apply {
                // bố cục Gboard luôn có phím , . : công tắc mờ, hiện bật
                if (forced) { alpha = 0.45f; isClickable = false }
                gravity = Gravity.CENTER
                layoutParams = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                    leftMargin = if (i % 2 == 0) 0 else dp(6f).toInt()
                }
            })
        }
        if (items.size % 2 == 1) row?.addView(android.view.View(context), LayoutParams(0, 1, 1f).apply { leftMargin = dp(6f).toInt() })
    }

    /** một hàng: nhãn + các lựa chọn, lựa chọn đang dùng tô xanh */
    private fun choice(label: String, opts: List<Pair<String, String>>, cur: String, pick: (String) -> Unit) {
        val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(TextView(context).apply {
            text = label
            textSize = 14f
            setTextColor(colors.sub)
        }, LayoutParams(dp(78f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT))
        for ((v, name) in opts) {
            row.addView(chip(name, v == cur) { if (v != cur) pick(v) }.apply {
                gravity = Gravity.CENTER
                layoutParams = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { leftMargin = dp(6f).toInt() }
            })
        }
        body.addView(row, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38f).toInt()).apply { topMargin = dp(6f).toInt() })
    }

    private fun chip(label: String, on: Boolean, action: () -> Unit) = TextView(context).apply {
        text = label
        textSize = 14f
        maxLines = 1
        setTextColor(if (on) Color.WHITE else colors.text)
        background = round(if (on) accent else colors.key)
        setPadding(dp(12f).toInt(), dp(7f).toInt(), dp(12f).toInt(), dp(7f).toInt())
        layoutParams = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(6f).toInt() }
        setOnClickListener { action() }
    }
}
