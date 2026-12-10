package vn.zeeboard

import android.text.InputType
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Gõ tiếng Anh khi bàn phím đang để tiếng Việt. Trong chuỗi phím: '<' = xoá, '\n' = Enter. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EnglishInVietnameseTest {
    @org.junit.Before fun dict() = vn.zeeboard.engine.EnglishDict.load(RuntimeEnvironment.getApplication().assets.open("en/words.txt"))

    private fun type(keys: String, prefill: String = "", at: Int = prefill.length): String {
        val ctrl = Robolectric.buildService(ZeeboardService::class.java)
        val svc = ctrl.create().get()
        svc.onCreateInputView()
        val et = EditText(RuntimeEnvironment.getApplication())
        et.setText(prefill); et.setSelection(at)
        val info = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE }
        val ic = et.onCreateInputConnection(info)
        info.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        info.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION
        info.initialSelStart = at; info.initialSelEnd = at
        android.inputmethodservice.InputMethodService::class.java.getDeclaredField("mStartedInputConnection")
            .apply { isAccessible = true }.set(svc, ic)
        svc.onStartInputView(info, false)
        var last = at
        for (c in keys) {
            when {
                c == ' ' -> svc.onSpace()
                c == '<' -> svc.onDelete()
                c == '\n' -> svc.onEnter()
                c.isLetter() -> svc.onLetter(c, c.lowercaseChar(), 0f, 0f)
                else -> svc.onText(c.toString())
            }
            val now = et.selectionStart
            svc.onUpdateSelection(last, last, now, now,
                BaseInputConnection.getComposingSpanStart(et.text), BaseInputConnection.getComposingSpanEnd(et.text))
            last = now
        }
        ctrl.destroy()
        return et.text.toString()
    }

    private fun check(vararg cases: Pair<String, String>) {
        val bad = cases.mapNotNull { (k, want) -> type(k).let { if (it == want) null else "[$k] -> [$it], phải là [$want]" } }
        assertEquals("", bad.joinToString("\n"))
    }

    @Test fun reportedMasterise() = check(
        "masterise " to "masterise ",
        "massterise " to "masterise ",
        // bấm cách, xoá về "mast" rồi gõ tiếp (có hoặc không gõ đôi r để thoát dấu)
        "masterise <<<<<<erise " to "masterise ",
        "massterise <<<<<<erise " to "masterise ",
        "masterise<<<<<erise " to "masterise ",
    )

    @Test fun escapedWordsStayAsShown() = check(
        "thiss " to "this ", "hiss " to "his ", "iss " to "is ", "carr " to "car ", "herr " to "her ", "noww " to "now ",
    )

    /** từ có sẵn chữ đôi không phải ngoại lệ: gõ đôi là bỏ dấu, gõ ba lần mới ra chữ đôi */
    @Test fun naturalDoubleLetters() = check(
        "lawwn " to "lawn ", "pas " to "pá ", "pass " to "pas ", "passs " to "pass ", "bosss " to "boss ", "misss " to "miss ", "mass " to "mas ", "masss " to "mass ",
        "message " to "mesage ", "messsage " to "message ", "errror " to "error ", "isssue " to "issue ", "sorrry " to "sorry ", "corrrect " to "correct ",
        "passsword " to "password ", "posssible " to "possible ", "offfice " to "office ", "offfer " to "offer ", "offfline " to "offline ",
        "cofffee " to "coffee ", "warrrant " to "warrant ", "carrries " to "carries ", "carries " to "caries ",
        // phím dấu không đứng liền sau nguyên âm kiểu Việt, hoặc không gõ đôi: gõ bình thường
        "class " to "class ", "address " to "address ", "success " to "success ", "process " to "process ", "access " to "access ",
        "tests " to "tests ", "deepen " to "deepen ", "book " to "book ", "need " to "need ", "apple " to "apple ", "hello " to "hello ", "wall " to "wall ",
    )

    @Test fun plainLettersAfterEscape() = check(
        "dooor " to "door ", "cooordinator " to "coordinator ", "choose " to "choose ", "chooose " to "choose ", "dooorknob " to "doorknob ",
        "xooong " to "xoong ", "mooocs " to "moóc ", "thuowr " to "thuở ", "thuowngr " to "thưởng ",
        "there " to "thể ", "down " to "dơn ", "ddown " to "đơn ",
    )

    /** từ ngắn: chữ đang hiện phải giữ nguyên khi bấm cách */
    @Test fun shortWords() {
        check("of " to "ò ", "off " to "of ", "Off " to "Of ", "offf " to "off ", "Offf " to "Off ", "off\n" to "of\n", "off," to "of,", "offf," to "off,",
            "if " to "ì ", "iff " to "if ", "or " to "ỏ ", "orr " to "or ", "offfer " to "offer ", "offfice " to "office ",
            "we " to "we ", "wifi " to "wifi ", "wwww." to "www.", "parr " to "par ", "ass " to "as ", "uss " to "us ",
            "week " to "week ", "went " to "went ", "order " to "order ",
            "warr " to "war ", "two " to "two ", "far " to "far ")
        val bad = ("of off if iff or orr we ex ux wifi iss ass uss hass hiss herr thiss howw noww loww tooo seee carr barr warr forr ourr " +
            "to do go no so my by it in on at an am be he me hi ok up us the and for you not but can all any out day get him new old two way who boy " +
            "its let put say she add odd egg ill app web net key job yet off far few got own try ask why men run big end set").split(' ')
            .plus(vn.zeeboard.engine.AutoCorrect.SHORT_ENGLISH).distinct()
            .map { it to type(it) }.filter { (k, live) -> type("$k ") != "$live " }.map { (k, live) -> "$k: $live -> ${type("$k ")}" }
        assertEquals("", bad.joinToString("; "))
    }

    /** từ thông dụng, gõ thường và gõ đôi phím để bỏ dấu: hiện đúng từ rồi thì bấm cách không được đổi */
    @Test fun commonWordsDoNotChangeOnSpace() {
        val bad = ArrayList<String>()
        for (w in vn.zeeboard.engine.EnglishWords.COMMON + vn.zeeboard.engine.EnglishWords.BUILTIN + vn.zeeboard.engine.AutoCorrect.SHORT_ENGLISH) {
            val tries = listOf(w) + w.indices.filter { w[it] in "sfrxjwaeod" }.map { w.substring(0, it + 1) + w.substring(it) }
            for (k in tries) if (type(k) == w && type("$k ") != "$w ") bad.add("$k: $w -> ${type("$k ")}")
        }
        assertEquals("", bad.joinToString("; "))
    }

    /** mọi từ 2-3 chữ: gõ thường hoặc gõ đôi một phím phải ra đúng từ, cả trước và sau khi bấm cách (có tự sửa chính tả) */
    @Test fun everyShortWordCanBeTyped() {
        val words = (java.io.File("src/main/assets/en/words.txt").readLines().filter { it.length in 2..3 } + vn.zeeboard.engine.AutoCorrect.SHORT_ENGLISH).distinct()
        val bad = ArrayList<String>()
        for (w in words) {
            val tries = listOf(w) + w.indices.map { w.substring(0, it + 1) + w.substring(it) }
            val ok = tries.firstOrNull { type(it) == w && type("$it ") == "$w " }
            // gõ thường: chữ đang hiện cũng không được đổi khi bấm cách
            if (type("$w ") != type(w) + " ") bad.add("$w: ${type(w)} -> ${type("$w ")}")
            if (ok == null) bad.add("$w: ${type(w)} / ${type("$w ")}")
        }
        assertEquals("", bad.joinToString("; "))
    }

    @Test fun vietnameseNearShortWords() = check(
        "owi " to "ơi ", "owr " to "ở ", "oir " to "ỏi ", "ofm " to "òm ", "oongf " to "ồng ", "wngf " to "ừng ", "uwf " to "ừ ", "wf " to "ừ ",
    )

    /** các quy tắc riêng đã thống nhất, ngoài ra là Telex chuẩn */
    @Test fun agreedRules() = check(
        // kéo dài chữ cuối
        "ddosooo " to "đóoo ", "chuwaaaa " to "chưaaaa ", "mafaaaa " to "màaaa ", "chuwaa " to "chưaa ", "owoo " to "ơoo ", "phuwowngggg " to "phươngggg ",
        "lawsmmmm " to "lắmmmm ", "nhiufuuu " to "nhìuuuu ",
        // viết tắt có đ
        "ddc " to "đc ", "ddk " to "đk ", "ddt " to "đt ",
        // z và gi như d
        "zuwx " to "zữ ", "zij " to "zị ", "zaayj " to "zậy ", "giwax " to "giữa ", "giwx " to "giữ ",
        // w là ư, gõ đôi ra w
        "nhw " to "như ", "nhuowng " to "nhương ", "ww " to "w ", "tww " to "tw ",
        // giữ từ tiếng Anh
        "user " to "user ", "code " to "code ", "work " to "work ", "hook " to "hook ", "merge " to "merge ",
    )

    /** Telex chuẩn: một phím dấu ra dấu, hai lần bỏ dấu và giữ một chữ, ba lần ra chữ đôi */
    @Test fun standardTelex() = check(
        "as " to "á ", "af " to "à ", "ar " to "ả ", "ax " to "ã ", "aj " to "ạ ", "aa " to "â ", "aw " to "ă ", "ee " to "ê ",
        "oo " to "ô ", "ow " to "ơ ", "uw " to "ư ", "ddi " to "đi ", "asz " to "a ", "asf " to "à ",
        "ass " to "as ", "asss " to "ass ", "iss " to "is ", "aaa " to "aa ", "eee " to "ee ", "ooo " to "oo ", "uww " to "uw ", "dddi " to "ddi ",
        "rest " to "rét ", "these " to "thế ", "more " to "mỏe ", "lost " to "lót ", "songs " to "sóng ", "carrs " to "cars ", "carss " to "cas ", "aaw " to "ă ", "awa " to "â ", "oow " to "ơ ", "owo " to "ô ", "laawms " to "lắm ", "seee " to "see ", "tooo " to "too ",
        "messsage " to "message ", "carrries " to "carries ", "desssert " to "dessert ", "dessert " to "desert ",
    )

    /** từ Anh trùng phím chữ Việt: gõ một lần ra chữ Việt, gõ đôi phím dấu ra từ Anh */
    @Test fun ambiguousWordsFollowTelex() = check(
        "rest " to "rét ", "resst " to "rest ", "lost " to "lót ", "losst " to "lost ", "trust " to "trút ", "trusst " to "trust ",
        "these " to "thế ", "thesse " to "these ", "there " to "thể ", "therre " to "there ", "more " to "mỏe ", "morre " to "more ",
        "down " to "dơn ", "dowwn " to "down ", "this " to "thí ", "thiss " to "this ", "car " to "cả ", "carr " to "car ",
        "songs " to "sóng ", "songss " to "songs ", "been " to "bên ", "beeen " to "been ", "meet " to "mêt ", "meeet " to "meet ",
        "test " to "tét ", "tesst " to "test ", "post " to "pót ", "posst " to "post ", "last " to "lát ", "lasst " to "last ", "room " to "rôm ", "rooom " to "room ",
        "box " to "bõ ", "boxx " to "box ", "zoom " to "zôm ", "zooom " to "zoom ", "was " to "ứa ", "wass " to "was ", "data " to "dât ", "dataa " to "data ", "virus " to "víu ", "virrus " to "virus ",
    )

    @Test fun enterAndPunctuation() = check(
        "user\n" to "user\n", "(user)" to "(user)", "user/" to "user/", "user-" to "user-", "user?" to "user?", "thiss\n" to "this\n",
    )

    @Test fun deletingAndContinuing() = check(
        "user <s " to "users ", "tesst <s " to "tests ", "mas<aster " to "master ",
        "toan <s " to "toán ", "tieengs <<<n " to "tiến ", "nguwowif <<i " to "người ",
    )

    @Test fun cursorInsideExistingWord() {
        assertEquals("masterise ", type("erise ", prefill = "mast"))
        assertEquals("toán", type("s", prefill = "toan"))
        assertEquals("2024 xin chào", type("f", prefill = "2024 xin chao"))
    }

    @Test fun vietnameseUnchanged() = check(
        "xin chaof cacs banj " to "xin chào các bạn ", "bee n" to "bê n", "been " to "bên ", "uees oair " to "uế oải ",
        "ddc khoong " to "đc không ", "lawsmmm " to "lắmmm ",
    )
}
