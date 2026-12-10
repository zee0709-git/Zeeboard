package vn.zeeboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import vn.zeeboard.engine.AutoCorrect.Alt

class AutoCorrectTest {
    private val e = VietEngine()

    /** không biết chỗ chạm ở các vị trí khác */
    private fun alts(n: Int, vararg at: Pair<Int, List<Alt>>): List<List<Alt>> =
        List(n) { i -> at.firstOrNull { it.first == i }?.second ?: emptyList() }

    @Test fun fixesNeighborKeyWhenTouchWasOffCenter() {
        // muốn gõ "nam", chạm lệch xuống trúng z
        val a = alts(3, 1 to listOf(Alt('a', -0.5), Alt('s', -1.5), Alt('x', -1.2)))
        assertEquals("nam", AutoCorrect.correct(e, "nzm", a))
        assertEquals("Nam", AutoCorrect.correct(e, "Nzm", a))
    }

    @Test fun keepsWhenTouchWasCenteredOnKey() {
        val a = alts(3, 1 to listOf(Alt('a', -3.5)))
        assertNull(AutoCorrect.correct(e, "nzm", a))
    }

    @Test fun neverTouchesValidWords() {
        val a = alts(3, 1 to listOf(Alt('o', -0.1)))
        assertNull(AutoCorrect.correct(e, "ban", a))
        assertNull(AutoCorrect.correct(e, "vieejt", alts(6)))
    }

    @Test fun neverTouchesChatAbbreviationsAndUserRejected() {
        val a = alts(2, 1 to listOf(Alt('j', -0.2), Alt('l', -0.2)))
        assertNull(AutoCorrect.correct(e, "ok", a))
        assertNull(AutoCorrect.correct(e, "ko", alts(2, 0 to listOf(Alt('j', -0.1)))))
        val b = alts(3, 1 to listOf(Alt('a', -0.5)))
        assertNull(AutoCorrect.correct(e, "nzm", b, userNever = setOf("nzm")))
    }

    @Test fun ambiguousMeansNoChange() {
        // a và o đều gần như nhau -> "can" hay "con"? không chắc thì không sửa
        val a = alts(3, 1 to listOf(Alt('a', -0.5), Alt('o', -0.6)))
        assertNull(AutoCorrect.correct(e, "cqn", a))
    }

    @Test fun removesDoubleHitKey() {
        assertEquals("trong", AutoCorrect.correct(e, "trongg", alts(6)))
    }

    @Test fun englishWordsNotTurnedIntoVietnamese() {
        assertNull(AutoCorrect.correct(e, "code", alts(4)))
        assertNull(AutoCorrect.correct(e, "Code", alts(4)))
        // chữ lạ không có trong danh sách: chạm giữa phím thì không bỏ chữ
        assertNull(AutoCorrect.correct(e, "cxde", alts(4)))
    }

    @Test fun deletesOnlyWhenTouchWasBetweenKeys() {
        // "nhanm": m chạm chính giữa phím -> không bỏ; chạm sát phím n bên cạnh -> bỏ m
        assertNull(AutoCorrect.correct(e, "nhanm", alts(5)))
        assertEquals("nhan", AutoCorrect.correct(e, "nhanm", alts(5, 4 to listOf(Alt('n', -0.8)))))
    }

    @Test fun allCapsLeftAlone() {
        val a = alts(3, 1 to listOf(Alt('a', -0.5)))
        assertNull(AutoCorrect.correct(e, "NZM", a))
    }
}
