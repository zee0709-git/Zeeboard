package vn.zeeboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShortcutsTest {
    private val list = listOf(
        Shortcut("ss", "ß", instant = true, fast = true),
        Shortcut("ko", "không", instant = false, fast = false),
        Shortcut("btw", "by the way", instant = true, fast = false),
    )

    @Test fun fastDoubleSOnly() {
        assertEquals("ß", Shortcuts.matchInstant(list, "ss", listOf(1000L, 1120L))?.replace)
        assertNull(Shortcuts.matchInstant(list, "ss", listOf(1000L, 1600L)))       // gõ chậm: giữ ss
        assertEquals("ß", Shortcuts.matchInstant(list, "Strass", listOf(0L, 400L, 800L, 1200L, 1600L, 1700L))?.replace)
        assertNull(Shortcuts.matchInstant(list, "s", listOf(0L)))
    }

    @Test fun customFastThreshold() {
        val t = listOf(1000L, 1300L) // cách nhau 300 ms
        assertNull(Shortcuts.matchInstant(list, "ss", t))                      // mặc định 250 ms: chậm
        assertEquals("ß", Shortcuts.matchInstant(list, "ss", t, 350L)?.replace) // nới lên 350 ms: nhanh
        assertNull(Shortcuts.matchInstant(list, "ss", listOf(1000L, 1120L), 100L))
    }

    @Test fun instantWithoutSpeed() {
        assertEquals("by the way", Shortcuts.matchInstant(list, "btw", listOf(0L, 900L, 2000L))?.replace)
    }

    @Test fun wholeWord() {
        assertEquals("không", Shortcuts.matchWord(list, "ko")?.replace)
        assertEquals("không", Shortcuts.matchWord(list, "Ko")?.replace)
        assertNull(Shortcuts.matchWord(list, "kok"))
        assertNull(Shortcuts.matchInstant(list, "ko", listOf(0L, 10L)))  // chỉ thay khi bấm cách
    }

    @Test fun roundTrip() {
        assertEquals(list, Shortcuts.parse(Shortcuts.encode(list)))
        assertEquals(emptyList<Shortcut>(), Shortcuts.parse(""))
    }
}
