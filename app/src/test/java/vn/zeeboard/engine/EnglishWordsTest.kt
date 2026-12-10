package vn.zeeboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnglishWordsTest {
    private val e = VietEngine()

    private fun restored(raw: String, vi: Set<String> = emptySet()) =
        EnglishWords.display(e, raw, 0, emptySet(), vi, atEnd = true) == raw && e.render(raw) != raw

    @Test fun noExceptionsToTelex() {
        for (w in listOf("we", "wifi", "Wifi"))
            assertTrue(w, EnglishWords.keepLiteral(w, emptySet(), emptySet()))
        // chữ Việt hay gõ thì không giữ
        for (w in listOf("test", "zoom", "post", "room", "box", "las", "this", "now", "tree", "sex", "max", "tieengs"))
            assertFalse(w, EnglishWords.keepLiteral(w, emptySet(), emptySet()))
    }

    @Test fun memoryWins() {
        assertTrue(EnglishWords.keepLiteral("thanks", setOf("thanks"), emptySet()))
        assertFalse(EnglishWords.keepLiteral("test", emptySet(), setOf("test")))
    }

    @Test fun restoreNonVietnameseAtSpace() {
        for (w in listOf("user", "users", "yes"))
            assertTrue("$w -> ${e.render(w)}", restored(w))
    }

    @Test fun keepVietnameseAtSpace() {
        for (w in listOf("vieetj", "nguwowif", "dduwowcj", "khoong", "ddc", "ddt", "zij", "las", "tieengs"))
            assertFalse(w, restored(w))
        // người dùng đã chọn chữ Việt cho một từ lạ thì giữ; từ tiếng Anh thật thì không (trước đây bấm xoá là bị nhớ nhầm)
        assertFalse(restored("uerx", setOf("uerx")))
    }

    @Test fun shownMatchesRawNothingToDo() {
        assertEquals("hello", e.render("hello"))
        assertFalse(restored("hello"))
    }
}
