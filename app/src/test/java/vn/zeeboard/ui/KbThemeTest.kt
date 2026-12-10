package vn.zeeboard.ui

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KbThemeTest {
    private fun lin(c: Int): Double {
        fun ch(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
        return 0.2126 * ch(Color.red(c)) + 0.7152 * ch(Color.green(c)) + 0.0722 * ch(Color.blue(c))
    }
    /** tỉ lệ tương phản WCAG */
    private fun contrast(a: Int, b: Int): Double { val x = lin(a); val y = lin(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }

    private fun check(t: KbTheme, where: String) {
        assertTrue("$where chữ trên phím", contrast(t.text, t.key) >= 3.0)
        assertTrue("$where chữ trên phím chức năng", contrast(t.text, t.func) >= 3.0)
        assertTrue("$where chữ trên nền", contrast(t.barText, t.bg) >= 3.0)
        assertTrue("$where biểu tượng trên nền", contrast(t.sub, t.bg) >= 2.5)
        val p = PanelColors(t)
        assertTrue("$where chữ trong khung emoji", contrast(p.text, p.key) >= 3.0 && contrast(p.text, p.bg) >= 3.0)
    }

    @Test fun lightAndDarkKeepOldColors() {
        val l = PanelColors(false); val d = PanelColors(true)
        assertEquals(0xFFD3D6DC.toInt(), l.bg); assertEquals(0xFFFFFFFF.toInt(), l.key); assertEquals(0xFFAAB0BA.toInt(), l.func)
        assertEquals(Color.BLACK, l.text); assertEquals(0xFF5A5D63.toInt(), l.sub)
        assertEquals(0xFF2B2B2D.toInt(), d.bg); assertEquals(0xFF6A6A6E.toInt(), d.key); assertEquals(0xFF464649.toInt(), d.func)
        assertEquals(Color.WHITE, d.text); assertEquals(0xFFB0B0B5.toInt(), d.sub)
    }

    @Test fun everyThemeIsReadable() {
        for (t in KbThemes.all()) check(t, t.id)
        assertEquals(KbThemes.all().size, KbThemes.all().map { it.id }.toSet().size)
        // mọi cặp màu nền / phím anh có thể chọn
        for (bg in KbThemes.PALETTE) for (key in KbThemes.PALETTE) check(KbThemes.custom(bg, key, null, 0), "%06X/%06X".format(bg and 0xFFFFFF, key and 0xFFFFFF))
    }
}
