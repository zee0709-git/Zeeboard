package vn.zeeboard.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CropTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun regionKeepsAspectAndStaysInsideImage() {
        for ((iw, ih) in listOf(4000 to 3000, 1080 to 2400, 500 to 500)) for (a in listOf(1.45f, 2.5f, 0.8f)) {
            for (z in listOf(1f, 2f, 5f, 9f)) for (cx in listOf(-1f, 0f, 0.3f, 0.5f, 1f, 2f)) {
                val r = KbThemes.region(iw, ih, a, BgCrop(cx, 1f - cx, z))
                assertEquals("$iw $ih $a $z", a.toDouble(), (r.width() / r.height()).toDouble(), 0.01)
                assertTrue("$r", r.left >= -0.5f && r.top >= -0.5f && r.right <= iw + 0.5f && r.bottom <= ih + 0.5f)
            }
            // zoom 1: phần lớn nhất (chạm hai cạnh của ảnh theo một chiều)
            val full = KbThemes.region(iw, ih, a, BgCrop())
            assertTrue(kotlin.math.abs(full.width() - iw) < 1f || kotlin.math.abs(full.height() - ih) < 1f)
            // zoom 2: một nửa mỗi chiều
            assertEquals(full.width() / 2, KbThemes.region(iw, ih, a, BgCrop(zoom = 2f)).width(), 1f)
        }
    }

    private fun bmp() = Bitmap.createBitmap(2000, 1500, Bitmap.Config.ARGB_8888)

    private fun view(c: BgCrop = BgCrop()): CropView {
        val v = CropView(app, bmp(), 1.45f, c, 0)
        v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1080, 1600)
        return v
    }

    @Test fun panAndZoomStayInsideImage() {
        val v = view()
        assertEquals(1.45, (v.frame.width() / v.frame.height()).toDouble(), 0.01)
        // kéo mạnh: ảnh dừng ở mép, không hở
        v.pan(100000f, 0f)
        val r = KbThemes.region(2000, 1500, 1.45f, v.crop)
        assertEquals(0f, r.left, 1f)
        // phóng to quanh tâm khung rồi thu nhỏ quá mức: dừng ở 1 và MAX_ZOOM
        v.zoomBy(100f); assertEquals(BgCrop.MAX_ZOOM, v.crop.zoom, 0.001f)
        v.zoomBy(0.0001f); assertEquals(1f, v.crop.zoom, 0.001f)
    }

    @Test fun zoomKeepsPointUnderFingers() {
        val v = view(BgCrop(0.5f, 0.5f, 1.5f))
        val fx = v.frame.left + v.frame.width() * 0.3f; val fy = v.frame.top + v.frame.height() * 0.6f
        fun imgAt(): Pair<Float, Float> {
            val r = KbThemes.region(2000, 1500, 1.45f, v.crop)
            return (r.left + (fx - v.frame.left) / v.frame.width() * r.width()) to (r.top + (fy - v.frame.top) / v.frame.height() * r.height())
        }
        val before = imgAt()
        v.zoomBy(1.6f, fx, fy)
        val after = imgAt()
        assertEquals(before.first, after.first, 1f); assertEquals(before.second, after.second, 1f)
    }

    /** bàn phím vẽ đúng phần ảnh đã chọn: ảnh trái đỏ / phải xanh, chọn góc phải thì nền bàn phím là xanh */
    @Test fun keyboardDrawsChosenPart() {
        val img = bmp().apply {
            val c = android.graphics.Canvas(this)
            c.drawColor(Color.RED)
            c.drawRect(1000f, 0f, 2000f, 1500f, android.graphics.Paint().apply { color = Color.BLUE })
        }
        for ((cx, want) in listOf(0.1f to Color.RED, 0.9f to Color.BLUE)) {
            val th = KbThemes.custom(Color.GRAY, Color.WHITE, img, 0, BgCrop(cx, 0.5f, 3f), 1.45f)
            val kv = KeyboardView(app)
            kv.applyOptions(KeyboardView.Options().apply { theme = th; dark = th.dark })
            kv.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), 0)
            kv.layout(0, 0, 1080, kv.measuredHeight)
            val out = Bitmap.createBitmap(1080, kv.measuredHeight, Bitmap.Config.ARGB_8888)
            kv.draw(android.graphics.Canvas(out))
            // góc trên trái (thanh công cụ, không có phím)
            val p = out.getPixel(3, 3)
            assertTrue("cx=$cx ${Integer.toHexString(p)}", if (want == Color.RED) Color.red(p) > 200 && Color.blue(p) < 60 else Color.blue(p) > 200 && Color.red(p) < 60)
        }
    }
}
