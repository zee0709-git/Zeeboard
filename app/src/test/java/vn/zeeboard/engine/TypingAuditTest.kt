package vn.zeeboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Rà cả từ điển tiếng Anh và mọi âm tiết tiếng Việt qua bộ gõ. */
class TypingAuditTest {
    private val e = VietEngine()
    private val file = File("src/main/assets/en/words.txt")
    private fun show(raw: String, end: Boolean, lit: Int = 0) =
        EnglishWords.display(e, raw, lit, emptySet(), emptySet(), end)

    @Before fun load() = EnglishDict.load(file.inputStream())

    @Test fun dictionaryLookup() {
        for (w in listOf("master", "keyboard", "message")) assertTrue(w, EnglishDict.contains(w))
        for (w in listOf("massterise", "qzx", "")) assertFalse(w, EnglishDict.contains(w))
        assertTrue(EnglishDict.hasPrefix("maste")); assertFalse(EnglishDict.hasPrefix("masste"))
    }

    /** Từ Anh gõ thường chỉ bị đổi khi phím trùng một âm tiết Việt, hoặc khi có hai phím dấu liền nhau (pass -> pas). */
    @Test fun englishTypedNaturally() {
        val bad = file.readLines().filter { it.length >= 3 && it != "dds" }.filter { w ->
            val r = show(w, true)
            r != w && !e.isCompleteWord(w) && !e.type(w).doubled && !EnglishWords.known(r) && !vietPrefix(w)
        }
        assertEquals(emptyList<String>(), bad)
    }

    /** Telex ra đầu một âm tiết Việt có thanh hợp lệ (că, lă, bâ, míc) */
    private fun vietPrefix(w: String): Boolean {
        val t = e.type(w)
        val k = VietChars.stripTones(t.text).lowercase()
        return Syllable.completions(k) > 0 && Syllable.toneAllowed(k, t.tone)
    }

    /** Telex chuẩn cả khi chữ Việt chưa đủ âm tiết: caw -> că, caww -> caw; chữ không thể là tiếng Việt thì giữ từ Anh. */
    @Test fun telexPrefixBeatsEnglish() {
        for ((raw, want) in listOf("caw" to "că", "caww" to "caw", "law" to "lă", "laww" to "law", "saw" to "să",
                "baa" to "bâ", "baaa" to "baa", "misc" to "míc", "missc" to "misc", "user" to "user", "hurt" to "hurt")) {
            assertEquals(raw, want, show(raw, false)); assertEquals(raw, want, show(raw, true))
        }
    }

    /** Nhìn màn hình mà gõ, thấy dấu thì gõ lặp phím đó: mọi từ phải gõ ra được, và bấm cách không đổi chữ. */
    @Test fun englishTypedWithEscapes() {
        val bad = file.readLines().filter { it.length >= 4 }.mapNotNull { w ->
            var raw = ""
            for (i in w.indices) {
                raw += w[i]
                val want = w.substring(0, i + 1)
                if (show(raw, false) != want && show(raw + w[i], false) == want) raw += w[i]
            }
            // dấu hiện muộn (law đúng, thêm n mới thành lăn): gõ đôi phím dấu trong từ (lawwn)
            val tries = listOf(raw) + w.indices.map { w.substring(0, it + 1) + w.substring(it) }
            if (tries.any { show(it, true) == w && show(it, false) == w }) null else "$w: $raw -> ${show(raw, false)} / ${show(raw, true)}"
        }
        assertEquals(emptyList<String>(), bad)
    }

    /** Gõ đôi phím dấu: chữ đang hiện là chữ cuối cùng. */
    @Test fun doubledKeysNeverChangeAtSpace() {
        val bad = file.readLines().filter { e.type(it).doubled && show(it, false) != show(it, true) }
        assertEquals(emptyList<String>(), bad)
    }

    /** Âm tiết Việt gõ đủ dấu không bị đổi, trừ danh sách từ Anh cài sẵn. */
    @Test fun vietnameseSyllables() {
        val mark = mapOf('â' to "aa", 'ê' to "ee", 'ô' to "oo", 'ă' to "aw", 'ơ' to "ow", 'ư' to "uw", 'đ' to "dd")
        val bad = ArrayList<String>()
        for (syl in Syllable.all) for (t in 0..5) {
            if (!Syllable.toneAllowed(syl, t)) continue
            val raw = syl.map { mark[it] ?: it.toString() }.joinToString("") + (if (t == 0) "" else "sfrxj"[t - 1].toString())
            val v = e.render(raw)
            if (!e.isCompleteWord(raw) || raw in EnglishWords.BUILTIN) continue
            if (show(raw, true) != v || show(raw, false) != v) bad.add("$raw: $v -> ${show(raw, true)}")
        }
        assertEquals(emptyList<String>(), bad)
    }

    /** Telex gõ dấu tự do: phím thanh đặt ở bất kỳ chỗ nào sau nguyên âm, dấu mũ/móc gõ ngay hay gõ cuối từ, đều ra cùng một chữ. */
    @Test fun freeToneAndMarkPosition() {
        val mark = mapOf('â' to "aa", 'ê' to "ee", 'ô' to "oo", 'ă' to "aw", 'ơ' to "ow", 'ư' to "uw", 'đ' to "dd")
        val bad = ArrayList<String>()
        for (syl in Syllable.all) for (t in 1..5) {
            if (!Syllable.toneAllowed(syl, t)) continue
            val keys = syl.map { mark[it] ?: it.toString() }.joinToString("")
            val late = VietChars.toAscii(syl) + syl.mapNotNull { mark[it]?.last() }.distinct().joinToString("")
            val tone = "sfrxj"[t - 1].toString()
            for (k in setOf(keys, late)) {
                val want = e.render(k + tone)
                if (!e.isCompleteWord(k + tone)) continue
                for (p in k.indexOfFirst { it in "aeiouy" } + 1..k.length) {
                    val raw = k.substring(0, p) + tone + k.substring(p)
                    if (raw !in EnglishWords.BUILTIN && show(raw, true) != want) bad.add("$raw: $want -> ${show(raw, true)}")
                }
            }
        }
        assertEquals(emptyList<String>(), bad)
    }
}
