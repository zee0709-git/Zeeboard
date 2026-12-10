package vn.zeeboard.sticker

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Tạo sticker từ một ảnh, chọn kiểu như Messenger:
 *  - Gốc: chủ thể đã tách nền (hoặc nguyên ảnh nếu không tách được)
 *  - Đường viền: chủ thể có viền trắng
 *  - Đầy đủ: cả bức ảnh, bo góc
 *
 * Tách nền: dùng ảnh đã tách sẵn (giữ lâu chủ thể trong Ảnh OPPO -> Chia sẻ / Sao chép), hoặc tự tách nền trơn.
 * Tất cả xử lý trên máy, không cần mạng.
 */
class StickerEditActivity : Activity() {

    companion object { const val EXTRA_PATH = "path" }

    private enum class Mode(val label: String, val key: String) {
        ORIGINAL("Gốc", "original"), OUTLINE("Đường viền", "outline"), FULL("Đầy đủ", "full")
    }

    private val prefs by lazy { vn.zeeboard.Prefs(this) }

    private val results = HashMap<Mode, Bitmap>()
    private var mode = Mode.ORIGINAL
    private var hint = ""

    private lateinit var preview: ImageView
    private lateinit var progress: ProgressBar
    private lateinit var hintView: TextView
    private lateinit var saveBtn: TextView
    private val chips = HashMap<Mode, LinearLayout>()
    private val thumbs = HashMap<Mode, ImageView>()

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
    private fun dpi(v: Int) = dp(v.toFloat()).roundToInt()

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        // ảnh dán từ clipboard: bàn phím đã chép vào thư mục tạm của app, gửi đường dẫn
        val uri = intent.data ?: intent.getStringExtra(EXTRA_PATH)?.let { Uri.fromFile(java.io.File(it)) }
        if (uri == null) { finish(); return }
        setContentView(buildUi())
        Thread { process(uri) }.start()
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        // thanh trên: Huỷ | Tạo sticker | Lưu
        val top = FrameLayout(this).apply { setPadding(dpi(12), dpi(10), dpi(12), dpi(10)) }
        top.addView(TextView(this).apply {
            text = "Huỷ"; setTextColor(Color.WHITE); textSize = 16f
            setPadding(dpi(8), dpi(8), dpi(8), dpi(8))
            setOnClickListener { finish() }
        }, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL))
        top.addView(TextView(this).apply {
            text = "Tạo sticker"; setTextColor(Color.WHITE); textSize = 17f
            paint.isFakeBoldText = true
        }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        saveBtn = TextView(this).apply {
            text = "Lưu"; setTextColor(Color.WHITE); textSize = 16f
            gravity = Gravity.CENTER
            setPadding(dpi(20), dpi(8), dpi(20), dpi(8))
            background = GradientDrawable().apply { setColor(0xFF0A84FF.toInt()); cornerRadius = dp(20f) }
            isEnabled = false; alpha = 0.4f
            setOnClickListener { save() }
        }
        top.addView(saveBtn, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL))
        root.addView(top, LinearLayout.LayoutParams(-1, -2))

        // ảnh xem trước
        val stage = FrameLayout(this).apply { setBackgroundColor(0xFF1C1C1E.toInt()) }
        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dpi(32), dpi(32), dpi(32), dpi(32))
        }
        stage.addView(preview, FrameLayout.LayoutParams(-1, -1))
        progress = ProgressBar(this)
        stage.addView(progress, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        root.addView(stage, LinearLayout.LayoutParams(-1, 0, 1f))

        hintView = TextView(this).apply {
            setTextColor(0xFFAEAEB2.toInt()); textSize = 13f
            setPadding(dpi(20), dpi(12), dpi(20), 0)
            gravity = Gravity.CENTER
        }
        root.addView(hintView, LinearLayout.LayoutParams(-1, -2))

        // 3 kiểu
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dpi(12), dpi(14), dpi(12), dpi(22))
        }
        for (m in Mode.values()) {
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dpi(6), dpi(6), dpi(6), dpi(6))
                setOnClickListener { choose(m) }
            }
            val th = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dpi(8), dpi(8), dpi(8), dpi(8))
                background = GradientDrawable().apply { setColor(0xFF2C2C2E.toInt()); cornerRadius = dp(14f) }
            }
            chip.addView(th, LinearLayout.LayoutParams(dpi(76), dpi(76)))
            chip.addView(TextView(this).apply {
                text = m.label; setTextColor(Color.WHITE); textSize = 13f
                gravity = Gravity.CENTER
                setPadding(0, dpi(6), 0, 0)
            }, LinearLayout.LayoutParams(-2, -2))
            row.addView(chip, LinearLayout.LayoutParams(0, -2, 1f))
            chips[m] = chip; thumbs[m] = th
        }
        root.addView(row, LinearLayout.LayoutParams(-1, -2))
        return root
    }

    // ---------------- xử lý ảnh (luồng phụ) ----------------
    private fun process(uri: Uri) {
        val made = StickerMaker.make(this, uri)
        if (made == null) {
            runOnUiThread {
                Toast.makeText(this, "Không mở được ảnh này", Toast.LENGTH_LONG).show(); finish()
            }
            return
        }
        val out = HashMap<Mode, Bitmap>()
        for (m in Mode.values()) made.styles[m.key]?.let { out[m] = it }
        val msg = made.msg
        runOnUiThread {
            if (isFinishing) return@runOnUiThread
            results.putAll(out)
            hint = msg
            hintView.text = msg
            progress.visibility = View.GONE
            for ((m, iv) in thumbs) {
                val b = results[m]
                iv.setImageBitmap(b)
                chips[m]?.alpha = if (b == null) 0.35f else 1f
            }
            saveBtn.isEnabled = true; saveBtn.alpha = 1f
            val want = Mode.values().firstOrNull { it.key == prefs.stickerStyle } ?: Mode.OUTLINE
            choose(if (results[want] != null) want else Mode.ORIGINAL, remember = false)
            // tạo nhanh: lưu luôn theo kiểu mặc định (nếu tách được chủ thể khi kiểu đó cần)
            if (prefs.on("stickerQuick") && results[want] != null) save()
        }
    }

    private fun choose(m: Mode, remember: Boolean = true) {
        val b = results[m]
        if (b == null) {
            if (results.isNotEmpty()) Toast.makeText(this, hint, Toast.LENGTH_LONG).show()
            return
        }
        mode = m
        if (remember) prefs.stickerStyle = m.key
        preview.setImageBitmap(b)
        for ((k, iv) in thumbs) {
            (iv.background as? GradientDrawable)?.setStroke(if (k == m) dpi(2) else 0, 0xFF0A84FF.toInt())
        }
    }

    private fun save() {
        val b = results[mode] ?: return
        saveBtn.isEnabled = false
        Thread {
            // sticker gọn nhẹ: cạnh dài tối đa 512
            val f = StickerMaker.save(this, b)
            runOnUiThread {
                Toast.makeText(this, if (f != null) "Đã lưu sticker" else "Không lưu được sticker", Toast.LENGTH_SHORT).show()
                finish()
            }
        }.start()
    }
}
