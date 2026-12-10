package vn.zeeboard.sticker

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.SurfaceControlViewHost
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import vn.zeeboard.ui.PanelColors
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.util.concurrent.Executor

/**
 * Trình chọn ảnh của Android nhúng thẳng vào cửa sổ bàn phím (Android 14+ có SDK Extension 15). Có cả ảnh trên
 * Google Photos, và vì nằm trong bàn phím nên luôn ở trên bong bóng chat, không phải sang app khác.
 *
 * API nằm ngoài compileSdk đang dùng nên gọi qua reflection (đây là API công khai: android.widget.photopicker).
 */
@SuppressLint("ViewConstructor")
class EmbeddedPhotosPanel(
    context: Context,
    private val colors: PanelColors,
    private val dark: Boolean,
    /** ảnh đã chép về máy, hoặc video (đọc thẳng) */
    private val onPick: (Uri) -> Unit,
    onBack: () -> Unit,
) : LinearLayout(context) {
    private val main = Handler(Looper.getMainLooper())
    private val surface = SurfaceView(context)
    private val hint = TextView(context)
    private var session: Any? = null
    private var requested = false
    private var closed = false
    private var picked = false

    companion object {
        private const val PKG = "android.widget.photopicker."

        @SuppressLint("NewApi")
        fun supported(): Boolean = Build.VERSION.SDK_INT >= 34 && try {
            android.os.ext.SdkExtensions.getExtensionVersion(Build.VERSION_CODES.UPSIDE_DOWN_CAKE) >= 15 &&
                Class.forName(PKG + "EmbeddedPhotoPickerProviderFactory") != null
        } catch (_: Throwable) { false }
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(colors.bg)
        val d = resources.displayMetrics.density
        val head = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((4 * d).toInt(), (6 * d).toInt(), (8 * d).toInt(), (4 * d).toInt())
        }
        head.addView(context.headButton(colors, "‹ Quay lại") { onBack() })
        addView(head, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        hint.apply {
            text = "Đang mở ảnh…"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(colors.sub)
        }
        // trình chọn nhận chạm trực tiếp nên phải nằm trên cửa sổ bàn phím
        surface.setZOrderOnTop(true)
        surface.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            val w = r - l; val h = b - t
            if (w <= 0 || h <= 0) return@addOnLayoutChangeListener
            if (!requested) { requested = true; surface.post { open() } }
            else if (w != or - ol || h != ob - ot) call("notifyResized", Int::class.java to w, Int::class.java to h)
        }
        addView(FrameLayout(context).apply {
            addView(hint, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(surface, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    @Suppress("DEPRECATION")
    @SuppressLint("NewApi", "PrivateApi")
    private fun open() {
        if (closed) return
        try {
            val infoCls = Class.forName(PKG + "EmbeddedPhotoPickerFeatureInfo")
            val builderCls = Class.forName(PKG + "EmbeddedPhotoPickerFeatureInfo\$Builder")
            val clientCls = Class.forName(PKG + "EmbeddedPhotoPickerClient")
            val b = builderCls.getConstructor().newInstance()
            builderCls.getMethod("setMaxSelectionLimit", Int::class.java).invoke(b, 1)
            builderCls.getMethod("setThemeNightMode", Int::class.java)
                .invoke(b, if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
            val info = builderCls.getMethod("build").invoke(b)
            val client = Proxy.newProxyInstance(clientCls.classLoader ?: javaClass.classLoader, arrayOf(clientCls)) { self, m, args ->
                when (m.name) {
                    "equals" -> self === args?.get(0)
                    "hashCode" -> System.identityHashCode(self)
                    "toString" -> "ZeeboardPhotoClient"
                    "onSessionOpened" -> { opened(args!![0]); null }
                    "onSessionError" -> { failed(args?.get(0) as? Throwable); null }
                    "onUriPermissionGranted" -> { (args?.get(0) as? List<*>)?.firstOrNull()?.let { take(it as Uri) }; null }
                    else -> null
                }
            }
            val provider = Class.forName(PKG + "EmbeddedPhotoPickerProviderFactory")
                .getMethod("create", Context::class.java).invoke(null, context)
            Class.forName(PKG + "EmbeddedPhotoPickerProvider")
                .getMethod("openSession", IBinder::class.java, Int::class.java, Int::class.java, Int::class.java, infoCls, Executor::class.java, clientCls)
                .invoke(provider, surface.hostToken, surface.display.displayId, surface.width, surface.height, info,
                    Executor { main.post(it) }, client)
        } catch (e: Throwable) {
            failed((e as? InvocationTargetException)?.targetException ?: e)
        }
    }

    private fun call(name: String, vararg args: Pair<Class<*>, Any>) {
        val s = session ?: return
        try {
            Class.forName(PKG + "EmbeddedPhotoPickerSession")
                .getMethod(name, *args.map { it.first }.toTypedArray()).invoke(s, *args.map { it.second }.toTypedArray())
        } catch (e: Throwable) { Log.w("Zeeboard", "photo picker $name", e) }
    }

    @SuppressLint("NewApi")
    private fun opened(s: Any) {
        session = s
        if (closed) { close(); return }
        try {
            val pkg = Class.forName(PKG + "EmbeddedPhotoPickerSession").getMethod("getSurfacePackage").invoke(s)
            surface.setChildSurfacePackage(pkg as SurfaceControlViewHost.SurfacePackage)
            hint.text = "" // nền trình chọn trong suốt, chữ phía sau sẽ lộ ra
            call("notifyVisibilityChanged", Boolean::class.java to true)
            // chế độ mở rộng: cuộn được hết và có mục Album
            call("notifyPhotoPickerExpanded", Boolean::class.java to true)
        } catch (e: Throwable) { failed(e) }
    }

    private fun failed(e: Throwable?) {
        Log.w("Zeeboard", "photo picker", e)
        if (closed || picked) return
        close()
        surface.visibility = View.GONE
        hint.text = "Không mở được Google Photos. Bấm Quay lại rồi thử lại."
    }

    /** chạm một ảnh là xong. Ảnh trên mạng do Google Photos tải về, có thể mất vài giây. */
    private fun take(u: Uri) {
        if (picked || closed) return
        picked = true
        surface.visibility = View.GONE
        hint.text = "Đang lấy ảnh…"
        val app = context.applicationContext
        Thread {
            val out = if (VideoToGif.isVideo(app, u)) u else StickerStore.rawCopy(app, u)?.let { Uri.fromFile(it) }
            if (out != null && out !== u) StickerMaker.prefetch(app, out)
            main.post {
                if (closed) return@post
                if (out != null) onPick(out) else {
                    hint.text = "Không tải được ảnh này. Kiểm tra mạng rồi bấm Quay lại để chọn lại."
                }
            }
        }.start()
    }

    private fun close() {
        closed = true
        call("close")
        session = null
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        close()
    }
}
