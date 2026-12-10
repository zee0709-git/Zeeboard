package vn.zeeboard

import android.os.SystemClock
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import vn.zeeboard.ui.KeyboardView
import java.time.Duration

/** chạm ngẫu nhiên lên bàn phím thật: bấm, kéo, giữ lâu (chọn dấu, di con trỏ), nhiều ngón, mọi trang, cả hai bố cục, tách đôi */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TouchFuzzTest {
    @Test fun randomTouchesNeverCrash() {
        val app = RuntimeEnvironment.getApplication()
        val sp = app.getSharedPreferences("zeeboard", 0)
        for ((gb, split) in listOf(false to "off", true to "off", false to "on", true to "on")) {
            sp.edit().putBoolean("gboardLayout", gb).putString("splitMode", split).commit()
            val ctrl = Robolectric.buildService(ZeeboardService::class.java).create()
            val svc = ctrl.get()
            val root = svc.onCreateInputView() as ViewGroup
            val kv = root.getChildAt(0) as KeyboardView
            val et = EditText(app)
            var typed = 0
            et.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { if (c > b) typed += c - b }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
            val info = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
            val ic = et.onCreateInputConnection(info)
            val ims = android.inputmethodservice.InputMethodService::class.java
            ims.getDeclaredField("mStartedInputConnection").apply { isAccessible = true }.set(svc, ic)
            ims.getDeclaredField("mInputEditorInfo").apply { isAccessible = true }.set(svc, info)
            svc.onStartInputView(info, false)
            val w = 1233
            kv.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), 0)
            kv.layout(0, 0, w, kv.measuredHeight)
            val h = kv.measuredHeight.toFloat()
            val rnd = java.util.Random(if (gb) 7L else 3L)
            val down = HashMap<Int, Pair<Float, Float>>()
            var t0 = SystemClock.uptimeMillis()
            fun send(action: Int) {
                val ids = down.keys.sorted()
                if (ids.isEmpty()) return
                val props = Array(ids.size) { i -> MotionEvent.PointerProperties().apply { id = ids[i]; toolType = MotionEvent.TOOL_TYPE_FINGER } }
                val coords = Array(ids.size) { i -> MotionEvent.PointerCoords().apply { x = down[ids[i]]!!.first; y = down[ids[i]]!!.second; pressure = 1f; size = 0.3f } }
                val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), action, ids.size, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0)
                kv.dispatchTouchEvent(e); e.recycle()
            }
            fun idx(id: Int) = down.keys.sorted().indexOf(id)
            repeat(3000) {
                when (rnd.nextInt(10)) {
                    in 0..3 -> if (down.size < 3) {
                        val id = (0..4).first { it !in down }
                        down[id] = (rnd.nextFloat() * w) to (h * 0.2f + rnd.nextFloat() * h * 0.8f)
                        if (down.size == 1) { t0 = SystemClock.uptimeMillis(); send(MotionEvent.ACTION_DOWN) }
                        else send(MotionEvent.ACTION_POINTER_DOWN or (idx(id) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT))
                    }
                    in 4..5 -> if (down.isNotEmpty()) {
                        for (k in down.keys.toList()) down[k] = (down[k]!!.first + rnd.nextFloat() * 120 - 60).coerceIn(-20f, w + 20f) to
                            (down[k]!!.second + rnd.nextFloat() * 80 - 40).coerceIn(-20f, h + 20f)
                        send(MotionEvent.ACTION_MOVE)
                    }
                    in 6..8 -> if (down.isNotEmpty()) {
                        val id = down.keys.random(kotlin.random.Random(rnd.nextLong()))
                        if (down.size == 1) send(MotionEvent.ACTION_UP)
                        else send(MotionEvent.ACTION_POINTER_UP or (idx(id) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT))
                        down.remove(id)
                    }
                    else -> shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(rnd.nextInt(900).toLong()))
                }
                if (rnd.nextInt(200) == 0) { down.clear(); val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, 0f, 0f, 0); kv.dispatchTouchEvent(e); e.recycle() }
                shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
            }
            if (down.isNotEmpty()) send(MotionEvent.ACTION_UP)
            org.junit.Assert.assertTrue("gb=$gb split=$split typed=$typed", typed > 100)
            svc.onFinishInputView(true)
            ctrl.destroy()
        }
    }
}
