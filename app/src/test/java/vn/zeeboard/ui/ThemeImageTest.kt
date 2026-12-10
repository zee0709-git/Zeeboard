package vn.zeeboard.ui

import android.graphics.Bitmap
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Chọn ảnh nền: đi đúng đường của màn hình Cài đặt (KbThemes.saveImage với Uri), Android 8 tới 14 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [26, 28, 34])
class ThemeImageTest {
    private val app get() = RuntimeEnvironment.getApplication()

    private fun file(name: String, w: Int, h: Int, fmt: Bitmap.CompressFormat): Uri {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF4A90E2.toInt()) }
        val f = File(app.cacheDir, name)
        f.outputStream().use { b.compress(fmt, 90, it) }
        return Uri.fromFile(f)
    }

    @Suppress("DEPRECATION")
    @Test fun savesCommonFormats() {
        for ((uri, w, h) in listOf(
            Triple(file("a.jpg", 4000, 3000, Bitmap.CompressFormat.JPEG), 4000, 3000),
            Triple(file("b.png", 800, 1200, Bitmap.CompressFormat.PNG), 800, 1200),
            Triple(file("c.webp", 1080, 2400, Bitmap.CompressFormat.WEBP), 1080, 2400),
        )) {
            KbThemes.removeImage(app)
            assertTrue("$uri", KbThemes.saveImage(app, uri))
            val b = KbThemes.loadImage(app)
            assertNotNull("$uri", b)
            assertTrue("$uri ${b!!.width}x${b.height}", maxOf(b.width, b.height) <= 2048)
            // giữ tỉ lệ ảnh
            assertEquals("$uri", w.toDouble() / h, b.width.toDouble() / b.height, 0.02)
        }
        // chọn ảnh khác: ảnh mới thay ảnh cũ
        assertTrue(KbThemes.saveImage(app, file("d.png", 300, 300, Bitmap.CompressFormat.PNG)))
        assertEquals(300, KbThemes.loadImage(app)!!.width)
        KbThemes.removeImage(app)
    }

    @Test fun rejectsNonImage() {
        val f = File(app.cacheDir, "x.txt").apply { writeText("không phải ảnh") }
        assertFalse(KbThemes.saveImage(app, Uri.fromFile(f)))
        assertFalse(KbThemes.saveImage(app, Uri.fromFile(File(app.cacheDir, "missing.jpg"))))
    }
}
