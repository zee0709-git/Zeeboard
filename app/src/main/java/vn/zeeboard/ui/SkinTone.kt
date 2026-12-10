package vn.zeeboard.ui

/**
 * Màu da emoji theo chuẩn Unicode (dấu điều chỉnh Fitzpatrick U+1F3FB..U+1F3FF).
 * Font emoji của máy tự vẽ màu tương ứng. tone 0 = vàng mặc định, 1..5 = sáng -> tối.
 */
object SkinTone {
    val LABELS = listOf("Mặc định", "Sáng", "Sáng vừa", "Vừa", "Tối vừa", "Tối")

    private const val FIRST_MOD = 0x1F3FB
    private const val LAST_MOD = 0x1F3FF

    /**
     * Các emoji người / bàn tay nhận màu da từ lâu (máy nào cũng hiện đúng).
     * Loại mới hơn (🤝 💏 💑 🫶 🫰 🫵 🫱…) chỉ có màu da khi mức tương thích đủ cao, xem EmojiCompat.TONE_VERSION.
     */
    private val BASES: Set<Int> by lazy {
        val s = "👋🤚🖐✋🖖👌🤌🤏✌🤞🤟🤘🤙👈👉👆🖕👇☝👍👎✊👊🤛🤜👏🙌👐🤲🙏✍💅🤳💪🦵🦶👂🦻👃" +
            "👶🧒👦👧🧑👱👨🧔👩🧓👴👵🙍🙎🙅🙆💁🙋🧏🙇🤦🤷👮🕵💂🥷👷🤴👸👳👲🧕🤵👰🤰🤱👼🎅🤶" +
            "🦸🦹🧙🧚🧛🧜🧝💆💇🚶🧍🧎🏃💃🕺🕴🧖🧗🏇🏂🏌🏄🚣🏊⛹🏋🚴🚵🤸🤽🤾🤹🧘🛀🛌👭👫👬"
        val out = HashSet<Int>()
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            if (cp != 0xFE0F) out.add(cp)
            i += Character.charCount(cp)
        }
        out
    }

    private fun isMod(cp: Int) = cp in FIRST_MOD..LAST_MOD

    fun supports(emoji: String, level: Int = EmojiCompat.level): Boolean {
        if (emoji.isEmpty()) return false
        val cp = emoji.codePointAt(0)
        if (cp in BASES) return true
        val need = EmojiCompat.TONE_VERSION[cp] ?: return false
        // emoji gốc cũng phải hiện được ở mức này (vd. 🫶 cần 14.0)
        return need <= level && EmojiCompat.versionOf(strip(emoji)) <= level
    }

    /** Bỏ màu da (để lấy emoji gốc). */
    fun strip(emoji: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < emoji.length) {
            val cp = emoji.codePointAt(i)
            if (!isMod(cp)) sb.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return sb.toString()
    }

    /** Gắn màu da [tone] vào emoji (nếu emoji nhận màu da). */
    fun apply(emoji: String, tone: Int, level: Int = EmojiCompat.level): String {
        if (tone !in 1..5 || !supports(emoji, level)) return emoji
        val base = strip(emoji)
        val first = base.codePointAt(0)
        var rest = Character.charCount(first)
        // bỏ ký tự chọn kiểu (FE0F) ngay sau gốc: có màu da thì không cần
        if (rest < base.length && base[rest] == '️') rest++
        return StringBuilder().appendCodePoint(first).appendCodePoint(FIRST_MOD + tone - 1)
            .append(base, rest, base.length).toString()
    }
}
