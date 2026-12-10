package vn.zeeboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Gõ thật vào một ô nhập qua đúng đường bàn phím ghi chữ (thay đoạn chữ khác nhau trong một lần sửa). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TypingTest {
    private fun type(keys: String, prefill: String = "", inputType: Int = InputType.TYPE_CLASS_TEXT): String {
        val ctrl = Robolectric.buildService(ZeeboardService::class.java)
        val svc = ctrl.get()
        ctrl.create()
        svc.onCreateInputView()
        val et = EditText(RuntimeEnvironment.getApplication())
        et.setText(prefill)
        et.setSelection(prefill.length)
        val info = EditorInfo().apply { this.inputType = inputType }
        val ic = et.onCreateInputConnection(info)
        info.initialSelStart = prefill.length; info.initialSelEnd = prefill.length
        val f = android.inputmethodservice.InputMethodService::class.java.getDeclaredField("mStartedInputConnection")
        f.isAccessible = true
        f.set(svc, ic)
        svc.onStartInputView(info, false)
        for (c in keys) if (c == ' ') svc.onSpace() else svc.onLetter(c, c.lowercaseChar(), 0f, 0f)
        ctrl.destroy()
        return et.text.toString()
    }

    @Test fun englishWordsWithDoubleLettersStayClean() {
        assertEquals("hook ", type("hook "))
        assertEquals("work ", type("work "))
        assertEquals("book look good ", type("book look good "))
        assertEquals("week keep need ", type("week keeep need "))
        assertEquals("would world word ", type("would world word "))
        assertEquals("merge error mirror ", type("merge errror mirrror "))
        assertEquals("giữa ", type("giwax "))
    }

    @Test fun shortcuts() {
        val sp = RuntimeEnvironment.getApplication().getSharedPreferences("zeeboard", 0)
        sp.edit().putString("shortcuts", vn.zeeboard.engine.Shortcuts.encode(listOf(
            vn.zeeboard.engine.Shortcut("ss", "ß", instant = true, fast = true),
            vn.zeeboard.engine.Shortcut("ko", "không", instant = false, fast = false),
        ))).commit()
        // các phím trong test được gõ liền tay (nhanh) nên ss -> ß
        assertEquals("Straße ", type("Strasse "))
        assertEquals("không sao ", type("ko sao "))
        assertEquals("kok ", type("kok "))
    }

    @Test fun chinesePinyin() {
        val sp = RuntimeEnvironment.getApplication().getSharedPreferences("zeeboard", 0)
        sp.edit().putString("languages", "vi,en,zh").putString("language", "zh").commit()
        try {
            assertEquals("你好", type("nihao "))
            assertEquals("你好吗", type("nihaoma  "))
            assertEquals("中国", type("zhongguo "))
        } finally {
            sp.edit().putString("language", "vi").commit()
        }
    }

    @Test fun vietnameseStillTypes() {
        assertEquals("tiếng người đẹp ", type("tieengs nguwowif ddepj "))
        assertEquals("đẹpppp lắmmmm ", type("ddepjppp lawsmmmm "))
        assertEquals("nhìuuuu thòiii ", type("nhiufuuu thoifii "))
        assertEquals("anh ơi tiếng ", type("tieengs ", prefill = "anh ơi "))
    }
}
