package vn.zeeboard.ui

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EmojiBarTest {
    /** hàng dưới khung emoji: ABC, Sticker ngay cạnh, rồi các nhóm emoji, cuối là ⌫ */
    @Test fun stickerNextToAbc() {
        var opened = 0
        val p = EmojiPanel(RuntimeEnvironment.getApplication(), PanelColors(false), false, { emptyList() }, {}, {}, {}, {}, { 0 }, {},
            onStickers = { opened++ })
        val bar = p.getChildAt(p.childCount - 1) as ViewGroup
        fun label(i: Int) = (bar.getChildAt(i) as? TextView)?.text?.toString()
        assertEquals("ABC", label(0))
        assertEquals("Sticker", label(1))
        assertEquals("⌫", label(bar.childCount - 1))
        bar.getChildAt(1).performClick()
        assertEquals(1, opened)
    }

    /** các nhóm emoji chia đều phần giữa Sticker và ⌫, không vuốt, vừa cả màn hẹp (360 dp) lẫn rộng */
    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun categoriesSpreadEvenly() {
        for (w in listOf(1080, 1233, 2400)) {
            val p = EmojiPanel(RuntimeEnvironment.getApplication(), PanelColors(true), false, { emptyList() }, {}, {}, {}, {}, { 0 }, {}, onStickers = {})
            p.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY))
            p.layout(0, 0, w, 800)
            val bar = p.getChildAt(p.childCount - 1) as ViewGroup
            val cats = bar.getChildAt(2) as ViewGroup
            assertEquals(8, cats.childCount)
            // kín đúng khoảng giữa Sticker và ⌫
            assertEquals(bar.getChildAt(1).right.toFloat(), cats.left.toFloat(), 20f)
            assertEquals(bar.getChildAt(3).left, cats.right)
            val widths = (0 until cats.childCount).map { cats.getChildAt(it).width }
            org.junit.Assert.assertTrue("$widths", widths.max() - widths.min() <= 1)
            // biểu tượng không bị cắt: chữ vừa trong ô
            for (i in 0 until cats.childCount) {
                val t = cats.getChildAt(i) as TextView
                val need = t.paint.measureText(t.text.toString())
                org.junit.Assert.assertTrue("w=$w ô ${t.width} cần $need", need <= t.width - t.paddingLeft - t.paddingRight + 0.5f)
            }
        }
    }
}
