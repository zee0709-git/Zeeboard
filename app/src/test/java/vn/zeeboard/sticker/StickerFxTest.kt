package vn.zeeboard.sticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StickerFxTest {
    private val red = 0xFFE02020.toInt()
    private val white = 0xFFFFFFFF.toInt()

    /** ảnh 60x60 nền trắng, hình tròn đỏ bán kính 15 ở giữa */
    private fun circleOnWhite(): StickerFx.Img {
        val w = 60; val h = 60
        val px = IntArray(w * h) { i ->
            val x = i % w - 30; val y = i / w - 30
            if (x * x + y * y <= 15 * 15) red else white
        }
        return StickerFx.Img(w, h, px)
    }

    @Test fun plainBackgroundRemoved() {
        val img = circleOnWhite()
        assertFalse(StickerFx.hasTransparency(img))
        val cut = StickerFx.removePlainBackground(img)
        assertNotNull(cut)
        assertEquals(0, cut!!.px[0] ushr 24)            // góc trong suốt
        assertEquals(red, cut.px[30 * 60 + 30])          // tâm giữ nguyên
        assertTrue(StickerFx.hasTransparency(cut))
        val t = StickerFx.trim(cut)
        assertTrue(t.w in 29..32 && t.h in 29..32)
    }

    @Test fun busyBackgroundNotRemoved() {
        val w = 40; val h = 40
        val px = IntArray(w * h) { i -> if ((i % w + i / w) % 2 == 0) red else 0xFF2050E0.toInt() }
        assertNull(StickerFx.removePlainBackground(StickerFx.Img(w, h, px)))
    }

    @Test fun outlineAddsWhiteRing() {
        val cut = StickerFx.trim(StickerFx.removePlainBackground(circleOnWhite())!!)
        val r = 5
        val o = StickerFx.outline(cut, r)
        assertEquals(cut.w + 2 * (r + 3), o.w)
        val cx = o.w / 2; val cy = o.h / 2
        assertEquals(red, o.px[cy * o.w + cx])
        // ngay ngoài mép hình tròn là viền trắng đặc
        val ring = o.px[cy * o.w + cx + 15 + 3]
        assertEquals(255, ring ushr 24)
        assertEquals(0xFFFFFF, ring and 0xFFFFFF)
        // góc xa thì trong suốt
        assertEquals(0, o.px[0] ushr 24)
    }

    @Test fun distanceFieldExact() {
        val w = 7; val h = 1
        val solid = BooleanArray(w) { it == 0 }
        val d = StickerFx.distanceField(solid, w, h)
        for (x in 0 until w) assertEquals(x.toDouble(), d[x], 1e-9)
    }
}
