package vn.zeeboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PinyinDictTest {
    private val dict by lazy { PinyinDict(File("src/main/assets/zh/pinyin.txt").bufferedReader()) }

    private fun top(buf: String) = dict.candidates(buf).first()

    @Test fun commonWordsComeFirst() {
        assertTrue(dict.size > 50_000)
        assertEquals("你", top("ni").word)
        assertEquals("我", top("wo").word)
        assertEquals("的", top("de").word)
        assertEquals("是", top("shi").word)
        assertEquals("你好", top("nihao").word)
        assertEquals("我们", top("women").word)
        assertEquals("中国", top("zhongguo").word)
        assertEquals("谢谢", top("xiexie").word)
        assertEquals("喜欢", top("xihuan").word)
        assertEquals("绿", top("lv").word)
    }

    @Test fun prefixAndUnfinished() {
        // chưa khớp cả chuỗi: phần đầu dài nhất, chọn xong thì gõ tiếp phần sau
        val c = dict.candidates("nihaoma")
        assertTrue(c.any { it.word == "你好" && it.consumed == 5 })
        // đang gõ dở: gợi ý từ dài hơn
        assertTrue(dict.candidates("nih").any { it.word == "你好" && it.consumed == 3 })
        assertTrue(dict.candidates("zhongg").take(5).any { it.word == "中国" })
        assertEquals(emptyList<PinyinDict.Cand>(), dict.candidates(""))
    }
}
