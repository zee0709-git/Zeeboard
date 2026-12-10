package vn.zeeboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VietEngineTest {
    private val telex = VietEngine(VietEngine.Method.TELEX)
    private val vni = VietEngine(VietEngine.Method.VNI)

    private fun t(raw: String, expect: String) = assertEquals(raw, expect, telex.render(raw))
    private fun v(raw: String, expect: String) = assertEquals(raw, expect, vni.render(raw))

    @Test fun telexBasic() {
        t("vieetj", "việt"); t("vietej", "việt"); t("nam", "nam")
        t("tieengs", "tiếng"); t("ddi", "đi"); t("dduwowngf", "đường")
        t("duowngf", "dường"); t("nguowif", "người"); t("muoons", "muốn")
        t("hocj", "học"); t("chuwa", "chưa"); t("chuaw", "chưa")
        t("cuar", "của"); t("quas", "quá"); t("gif", "gì"); t("giaf", "già")
        t("quys", "quý"); t("khuyeen", "khuyên"); t("hoawcj", "hoặc")
        t("Vieetj", "Việt"); t("VIEETJ", "VIỆT")
        // viết tắt có đ
        t("ddc", "đc"); t("DDc", "Đc"); t("ddt", "đt"); t("ddk", "đk"); t("ddg", "đg"); t("ddcs", "đcs")
        t("booking", "booking"); t("ddi", "đi")
        t("nhw", "như"); t("nhuowng", "nhương"); t("nhwowng", "nhương"); t("trwowngf", "trường"); t("nhwngx", "những")
        // w đứng riêng: gõ 2 lần ra chữ w
        t("ww", "w"); t("WW", "W"); t("tww", "tw"); t("Tww", "Tw"); t("www", "ww"); t("nhww", "nhw")
        t("uww", "uw"); t("tuww", "tuw") // có gõ u thì vẫn trả lại u như cũ
        // teencode z thay d / gi / v
        t("zuwx", "zữ"); t("zij", "zị"); t("zawfn", "zằn"); t("zui", "zui"); t("zaayj", "zậy"); t("Zij", "Zị"); t("zooom", "zoom")
        // gi là phụ âm đầu như d, z, r
        t("giwax", "giữa"); t("Giwax", "Giữa"); t("giwx", "giữ"); t("giuwax", "giữa"); t("dwax", "dữa"); t("rwax", "rữa")
        t("w", "ư"); t("tuw", "tư"); t("uwu", "ưu"); t("cuwus", "cứu")
        // kéo dài nguyên âm cuối: dấu giữ nguyên chỗ
        t("nhiufuuu", "nhìuuuu"); t("thoifii", "thòiii")
        t("hoaf", "hòa"); t("nhieeuf", "nhiều")
        t("bawts", "bắt"); t("toans", "toán"); t("nhaaf", "nhầ") // dở dang vẫn hợp lệ
    }

    @Test fun stretchedVowels() {
        t("ddoso", "đố")            // vẫn gõ được ô sau dấu
        t("ddosoo", "đóo")
        t("ddosoooo", "đóooo")      // không còn thành đốôoo
        t("uwfuuu", "ừuuu")
        t("zaajyyyy", "zậyyyy")
        t("nhaaa", "nhaa")
        t("ddaay", "đây")
        assertTrue(telex.isCompleteWord("ddosoooo"))
        assertTrue(telex.isCompleteWord("uwfuuu"))
        // phụ âm kéo dài
        t("lawsmmmm", "lắmmmm")
        t("laswmmm", "lắmmm")
        t("ngonnnn", "ngonnnn")
        t("ddepjppp", "đẹpppp")
        t("nhieeufuuu", "nhiềuuuu")
        assertTrue(telex.isStretchedWord("lawsmmmm"))
        // từ tiếng Anh có phụ âm đôi vẫn giữ nguyên
        t("will", "will"); t("pass", "pas"); t("staff", "staff")
    }

    @Test fun teenZOff() {
        val e = VietEngine().apply { teenZ = false }
        assertEquals("zuwx", e.render("zuwx"))
        assertEquals("zoom", e.render("zoom"))
    }

    @Test fun telexToneStyle() {
        t("hoaf", "hòa"); t("thuyr", "thủy")
        val newStyle = VietEngine(VietEngine.Method.TELEX, newToneStyle = true)
        assertEquals("hoà", newStyle.render("hoaf"))
        assertEquals("thuỷ", newStyle.render("thuyr"))
        assertEquals("hoàn", newStyle.render("hoanf"))
    }

    @Test fun telexUndoAndEnglish() {
        t("ass", "as"); t("aaa", "aa"); t("ddd", "dd")
        t("class", "class"); t("windows", "windows"); t("facebook", "facebook")
        t("vieetjz", "viêt")
    }

    @Test fun telexPrecomposedFromLongPress() {
        t("việt", "việt"); t("vệt", "vệt")
        t("viêtj", "việt")
    }

    @Test fun vniBasic() {
        v("vie65t", "việt"); v("vie6t5", "việt"); v("d9i", "đi"); v("chu7a", "chưa")
        v("ngu7o7i2", "người"); v("hoc5", "học"); v("a8n", "ăn")
        v("d9c", "đc"); v("d9t", "đt")
    }

    @Test fun priors() {
        val keys = listOf('e', 'r', 'w', 'd')
        val p = telex.keyLogPriors("vi", keys)
        assertNotNull(p)
        // "vie" (đầu của việt, viên, viết...) phải được ưu tiên hơn "vir"
        assertTrue(p!![0] > p[1])
        assertTrue(p[0] > p[3])
        assertNull(telex.keyLogPriors("xyzq", keys))
    }

    @Test fun syllables() {
        assertTrue(Syllable.isComplete("viêt"))
        assertTrue(Syllable.isComplete("nghiêng"))
        assertTrue(Syllable.isComplete("quyên"))
        assertTrue(Syllable.isComplete("gi"))
        assertTrue(!Syllable.isPrefix("vir"))
    }
}
