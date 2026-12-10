package vn.zeeboard.ui

enum class KeyType { LETTER, CHAR, FUNC, SPACE, ENTER }

/** Một phím trong bố cục. width tính theo đơn vị 1/10 bề ngang bàn phím. */
data class KeyDef(
    val code: Int,
    val label: String,
    val width: Float = 1f,
    val type: KeyType = KeyType.CHAR,
    val variants: String = "",
    /** phím ký tự tô màu phím chức năng (phím , . hàng dưới kiểu Gboard, cho cả hàng cùng màu như Gboard) */
    val dark: Boolean = false,
) {
    val char: Char get() = code.toChar()
}

object Codes {
    const val SHIFT = -1
    const val DELETE = -2
    const val PAGE_NUM = -3
    const val PAGE_LETTERS = -4
    const val PAGE_SYM = -5
    const val EMOJI = -6
    const val SPACE = 32
    const val ENTER = 10
}

/** NUMPAD: bàn phím số lớn 4 cột cho ô số, mã PIN, OTP */
enum class Page { LETTERS, NUMBERS, SYMBOLS, NUMPAD }

object KeyboardLayout {
    private val VN_VARIANTS = mapOf(
        'a' to "âăáàảãạ", 'e' to "êéèẻẽẹ", 'o' to "ôơóòỏõọ", 'u' to "ưúùủũụ",
        'i' to "íìỉĩị", 'y' to "ýỳỷỹỵ", 'd' to "đ",
    )
    private val CHAR_VARIANTS = mapOf(
        '-' to "–—•", '.' to "…", '?' to "¿", '!' to "¡", '\'' to "‘’`", '"' to "“”„",
        '₫' to "$€£¥", '0' to "°", '/' to "\\", '&' to "§",
    )

    private val DE_VARIANTS = mapOf(
        'a' to "äàá", 'o' to "öóò", 'u' to "üúù", 's' to "ß", 'e' to "éèê", 'z' to "", 'c' to "ç", 'n' to "ñ",
    )
    private val FR_VARIANTS = mapOf(
        'e' to "éèêë", 'a' to "àâæ", 'c' to "ç", 'i' to "îï", 'o' to "ôœ", 'u' to "ùûü", 'y' to "ÿ",
    )

    private fun variants(lang: String) = when (lang) { "de" -> DE_VARIANTS; "fr" -> FR_VARIANTS; else -> VN_VARIANTS }

    private fun letters(s: String, lang: String = "vi", w: Float = 1f) =
        s.map { KeyDef(it.code, it.toString(), w, KeyType.LETTER, variants(lang)[it] ?: "") }
    private fun chars(s: String, w: Float = 1f) = s.map { KeyDef(it.code, it.toString(), w, KeyType.CHAR, CHAR_VARIANTS[it] ?: "") }

    /** punct: hiện phím , và . hai bên phím cách (kiểu Android); tắt thì phím cách dài hơn (kiểu iOS) */
    private fun bottom(pageKey: KeyDef, punct: Boolean) = if (punct) listOf(
        pageKey,
        KeyDef(Codes.EMOJI, "emoji", 1.25f, KeyType.FUNC),
        KeyDef(','.code, ",", 1f, KeyType.CHAR),
        KeyDef(Codes.SPACE, "space", 3.5f, KeyType.SPACE),
        KeyDef('.'.code, ".", 1f, KeyType.CHAR, "…"),
        KeyDef(Codes.ENTER, "enter", 2f, KeyType.ENTER),
    ) else listOf(
        pageKey,
        KeyDef(Codes.EMOJI, "emoji", 1.25f, KeyType.FUNC),
        KeyDef(Codes.SPACE, "space", 5.5f, KeyType.SPACE),
        KeyDef(Codes.ENTER, "enter", 2f, KeyType.ENTER),
    )

    /** hàng chữ theo ngôn ngữ: vi / en QWERTY, de QWERTZ (có ü ö ä), fr AZERTY */
    private fun letterRows(lang: String): List<List<KeyDef>> = when (lang) {
        "de" -> {
            val u = 10f / 11f
            listOf(
                letters("qwertzuiopü", lang, u),
                letters("asdfghjklöä", lang, u),
                listOf(KeyDef(Codes.SHIFT, "shift", 1.4f, KeyType.FUNC)) + letters("yxcvbnm", lang, u) +
                    KeyDef(Codes.DELETE, "delete", 1.4f, KeyType.FUNC),
            )
        }
        "fr" -> listOf(
            letters("azertyuiop", lang),
            letters("qsdfghjklm", lang),
            listOf(KeyDef(Codes.SHIFT, "shift", 1.5f, KeyType.FUNC)) + letters("wxcvbn", lang) +
                KeyDef('\''.code, "'", 1f, KeyType.CHAR, "’") + KeyDef(Codes.DELETE, "delete", 1.5f, KeyType.FUNC),
        )
        else -> listOf(
            letters("qwertyuiop", lang),
            letters("asdfghjkl", lang),
            listOf(KeyDef(Codes.SHIFT, "shift", 1.5f, KeyType.FUNC)) + letters("zxcvbnm", lang) +
                KeyDef(Codes.DELETE, "delete", 1.5f, KeyType.FUNC),
        )
    }

    /** 1 2 3 − / 4 5 6 cách / 7 8 9 xoá / , 0 . xong. Ô điện thoại: + * # thay cho − , . */
    private fun numpad(phone: Boolean): List<List<KeyDef>> {
        fun k(c: Char, variants: String = "") = KeyDef(c.code, c.toString(), 2.5f, KeyType.CHAR, variants)
        return listOf(
            listOf(k('1'), k('2'), k('3'), k(if (phone) '+' else '-')),
            listOf(k('4'), k('5'), k('6'), KeyDef(Codes.SPACE, "space", 2.5f, KeyType.SPACE)),
            listOf(k('7'), k('8'), k('9'), KeyDef(Codes.DELETE, "delete", 2.5f, KeyType.FUNC)),
            listOf(k(if (phone) '*' else ','), k('0', if (phone) "+" else ""), k(if (phone) '#' else '.'),
                KeyDef(Codes.ENTER, "enter", 2.5f, KeyType.ENTER)),
        )
    }

    /**
     * Hàng dưới kiểu Gboard: trang | , | emoji | cách | . | xong. Trang ký hiệu thay , . bằng < >.
     * Luôn có hai phím dấu hai bên phím cách như Gboard (không theo tuỳ chọn punct).
     */
    private fun gboardBottom(pageKey: KeyDef, left: Char = ',', right: Char = '.') = listOf(
        pageKey,
        KeyDef(left.code, left.toString(), 1f, KeyType.CHAR, CHAR_VARIANTS[left] ?: "", dark = true),
        KeyDef(Codes.EMOJI, "emoji", 1f, KeyType.FUNC),
        KeyDef(Codes.SPACE, "space", 4f, KeyType.SPACE),
        KeyDef(right.code, right.toString(), 1f, KeyType.CHAR, CHAR_VARIANTS[right] ?: "", dark = true),
        KeyDef(Codes.ENTER, "enter", 1.5f, KeyType.ENTER),
    )

    /** bố cục kiểu Gboard: trang số ?123 và trang ký hiệu =\< sắp như Gboard; hàng chữ giữ nguyên */
    private fun gboardRows(page: Page, lang: String): List<List<KeyDef>> = when (page) {
        Page.LETTERS -> letterRows(lang) + listOf(gboardBottom(KeyDef(Codes.PAGE_NUM, "?123", 1.5f, KeyType.FUNC)))
        Page.NUMBERS -> listOf(
            chars("1234567890"),
            chars("@#₫_&-+()/"),
            listOf(KeyDef(Codes.PAGE_SYM, "=\\<", 1.5f, KeyType.FUNC)) + chars("*\"':;!?") +
                KeyDef(Codes.DELETE, "delete", 1.5f, KeyType.FUNC),
            gboardBottom(KeyDef(Codes.PAGE_LETTERS, "ABC", 1.5f, KeyType.FUNC)),
        )
        Page.SYMBOLS -> listOf(
            chars("~`|•√π÷×¶∆"),
            chars("£\$€¥^°={}\\"),
            listOf(KeyDef(Codes.PAGE_NUM, "?123", 1.5f, KeyType.FUNC)) + chars("%©®™✓[]") +
                KeyDef(Codes.DELETE, "delete", 1.5f, KeyType.FUNC),
            gboardBottom(KeyDef(Codes.PAGE_LETTERS, "ABC", 1.5f, KeyType.FUNC), '<', '>'),
        )
        Page.NUMPAD -> emptyList()
    }

    /** [gboard]: bố cục kiểu Gboard; tắt là kiểu iOS như cũ. Bàn phím số lớn (NUMPAD) dùng chung. */
    fun rows(page: Page, punct: Boolean = true, lang: String = "vi", phone: Boolean = false, gboard: Boolean = false): List<List<KeyDef>> =
        if (gboard && page != Page.NUMPAD) gboardRows(page, lang) else when (page) {
        Page.NUMPAD -> numpad(phone)
        Page.LETTERS -> letterRows(lang) + listOf(
            bottom(KeyDef(Codes.PAGE_NUM, "123", 1.25f, KeyType.FUNC), punct),
        )
        Page.NUMBERS -> listOf(
            chars("1234567890"),
            chars("-/:;()₫&@\""),
            listOf(KeyDef(Codes.PAGE_SYM, "#+=", 1.5f, KeyType.FUNC)) + chars(".,?!'", 1.4f) +
                KeyDef(Codes.DELETE, "delete", 1.5f, KeyType.FUNC),
            bottom(KeyDef(Codes.PAGE_LETTERS, "ABC", 1.25f, KeyType.FUNC), punct),
        )
        Page.SYMBOLS -> listOf(
            chars("[]{}#%^*+="),
            chars("_\\|~<>€£¥•"),
            listOf(KeyDef(Codes.PAGE_NUM, "123", 1.5f, KeyType.FUNC)) + chars(".,?!'", 1.4f) +
                KeyDef(Codes.DELETE, "delete", 1.5f, KeyType.FUNC),
            bottom(KeyDef(Codes.PAGE_LETTERS, "ABC", 1.25f, KeyType.FUNC), punct),
        )
    }
}
