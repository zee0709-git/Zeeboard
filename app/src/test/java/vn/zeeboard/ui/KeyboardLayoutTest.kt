package vn.zeeboard.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardLayoutTest {
    @Test fun bottomRowWithAndWithoutPunctuation() {
        for (page in Page.values()) if (page != Page.NUMPAD) for (punct in listOf(true, false)) {
            val bottom = KeyboardLayout.rows(page, punct).last()
            assertEquals("$page punct=$punct", 10f, bottom.sumOf { it.width.toDouble() }.toFloat(), 0.001f)
            val codes = bottom.map { it.code }
            assertEquals(punct, ','.code in codes && '.'.code in codes)
        }
        // mọi ngôn ngữ: mỗi hàng vừa bề ngang (tối đa 10 đơn vị)
        for (lang in listOf("vi", "en", "de", "fr")) for (row in KeyboardLayout.rows(Page.LETTERS, true, lang)) {
            assertTrue("$lang ${row.map { it.label }}", row.sumOf { it.width.toDouble() } <= 10.001)
        }
        assertTrue(KeyboardLayout.rows(Page.LETTERS, true, "de")[0].any { it.label == "ü" })
        assertEquals("a", KeyboardLayout.rows(Page.LETTERS, true, "fr")[0][0].label)
        assertEquals("ß", KeyboardLayout.rows(Page.LETTERS, true, "de")[1].first { it.label == "s" }.variants)
        val space = { p: Boolean -> KeyboardLayout.rows(Page.LETTERS, p).last().first { it.code == Codes.SPACE }.width }
        assertTrue(space(false) > space(true))
        assertFalse(KeyboardLayout.rows(Page.LETTERS, false).last().any { it.code == '.'.code })
    }

    /** kiểu Gboard: mọi hàng vừa bề ngang, hàng dưới đủ 10 đơn vị, chuyển qua lại được giữa các trang */
    @Test fun gboardLayout() {
        for (lang in listOf("vi", "en", "de", "fr")) for (page in listOf(Page.LETTERS, Page.NUMBERS, Page.SYMBOLS)) for (punct in listOf(true, false)) {
            val rows = KeyboardLayout.rows(page, punct, lang, gboard = true)
            assertEquals(4, rows.size)
            for (row in rows) assertTrue("$lang $page ${row.map { it.label }}", row.sumOf { it.width.toDouble() } <= 10.001)
            assertEquals(10f, rows.last().sumOf { it.width.toDouble() }.toFloat(), 0.001f)
            val codes = rows.flatten().map { it.code }
            assertTrue(Codes.EMOJI in codes && Codes.SPACE in codes && Codes.ENTER in codes)
            if (page != Page.LETTERS) assertTrue(Codes.DELETE in codes && Codes.PAGE_LETTERS in codes)
        }
        val letters = KeyboardLayout.rows(Page.LETTERS, false, gboard = true)
        assertEquals(listOf("?123", ",", "emoji", "space", ".", "enter"), letters.last().map { it.label })
        // hàng dưới cùng màu: chỉ phím cách là phím trắng
        for (r in listOf(letters, KeyboardLayout.rows(Page.NUMBERS, gboard = true), KeyboardLayout.rows(Page.SYMBOLS, gboard = true)))
            assertEquals(listOf(Codes.SPACE), r.last().filter { (it.type == KeyType.CHAR && !it.dark) || it.type == KeyType.SPACE }.map { it.code })
        // hàng chữ giữ nguyên như kiểu iOS (bộ gõ, gõ chạm không đổi)
        assertEquals(KeyboardLayout.rows(Page.LETTERS).dropLast(1), letters.dropLast(1))
        val num = KeyboardLayout.rows(Page.NUMBERS, gboard = true)
        assertEquals("1234567890", num[0].joinToString("") { it.label })
        assertEquals("@#₫_&-+()/", num[1].joinToString("") { it.label })
        assertEquals("=\\<", num[2].first().label)
        assertEquals(Codes.PAGE_SYM, num[2].first().code)
        val sym = KeyboardLayout.rows(Page.SYMBOLS, gboard = true)
        assertEquals(Codes.PAGE_NUM, sym[2].first().code)
        assertEquals(listOf("ABC", "<", "emoji", "space", ">", "enter"), sym.last().map { it.label })
        // ký tự in ra đúng một chữ, không trùng giữa trang số và ký hiệu
        val chars = (num + sym).flatten().filter { it.type == KeyType.CHAR }.map { it.label }
        assertTrue(chars.all { it.length == 1 })
        assertEquals(chars.filter { it != "," && it != "." }.size, chars.filter { it != "," && it != "." }.toSet().size)
        // bàn phím số lớn không đổi
        assertEquals(KeyboardLayout.rows(Page.NUMPAD), KeyboardLayout.rows(Page.NUMPAD, gboard = true))
    }
}
