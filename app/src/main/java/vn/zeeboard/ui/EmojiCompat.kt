package vn.zeeboard.ui

/**
 * Chỉ cho dùng emoji mà máy người nhận hiện được, để không thấy ô vuông.
 * Phiên bản emoji ghi dạng số x10: 131 = Emoji 13.1, 151 = 15.1, 160 = 16.0.
 *  - 131: iPhone iOS 14.5+, Android 12+ (rộng nhất)
 *  - 151: iPhone iOS 17.4+ / iOS 18, Android 15+
 *  - 160: iPhone iOS 18.4+, Android 16+ (mới nhất)
 * Màu da là chuẩn Unicode từ 2015; chỉ màu da trên vài emoji mới cần máy mới.
 */
object EmojiCompat {
    const val WIDE = 131
    const val IOS18 = 151
    const val LATEST = 160

    /** mức đang dùng, bàn phím đặt theo cài đặt */
    @Volatile var level: Int = LATEST

    private val V140: Set<Int> = setOf(
        0x1FAE0, 0x1FAE1, 0x1FAE2, 0x1FAE3, 0x1FAE4, 0x1FAE5, 0x1FAE6, 0x1FAE7, 0x1F979,
        0x1FAF0, 0x1FAF1, 0x1FAF2, 0x1FAF3, 0x1FAF4, 0x1FAF5, 0x1FAF6, 0x1FAC3, 0x1FAC4, 0x1FAC5,
        0x1F9CC, 0x1FAB7, 0x1FAB8, 0x1FAB9, 0x1FABA, 0x1FAD7, 0x1FAD8, 0x1FAD9, 0x1F6DD, 0x1F6DE, 0x1F6DF,
        0x1FAA9, 0x1FAAA, 0x1FAAB, 0x1FAAC, 0x1FA7B, 0x1FA7C, 0x1F7F0,
    )
    private val V150: Set<Int> = setOf(
        0x1FAE8, 0x1FA75, 0x1FA76, 0x1FA77, 0x1FAF7, 0x1FAF8, 0x1FACE, 0x1FACF, 0x1FABB, 0x1FABC, 0x1FABD,
        0x1FABF, 0x1FADA, 0x1FADB, 0x1FAAD, 0x1FAAE, 0x1FA87, 0x1FA88, 0x1FAAF, 0x1F6DC,
    )
    private val V160: Set<Int> = setOf(0x1FAE9, 0x1FAC6, 0x1FABE, 0x1FADC, 0x1FA89, 0x1FA8F, 0x1FADF)

    /** ký tự đứng sau dấu nối ZWJ trong emoji ghép mới 15.1 (🍋‍🟩 🍄‍🟫 ⛓️‍💥 🙂‍↔️ 🚶‍➡️) */
    private val ZWJ_151: Set<Int> = setOf(0x1F7E9, 0x1F7EB, 0x1F4A5, 0x2194, 0x2195, 0x27A1)
    private const val BIRD = 0x1F426

    /** màu da: phiên bản cần có để hiện đúng màu da trên emoji gốc này */
    val TONE_VERSION: Map<Int, Int> = mapOf(
        0x1F48F to 131, 0x1F491 to 131, // 💏 💑
        0x1F91D to 140,                 // 🤝
        0x1FAF1 to 140, 0x1FAF2 to 140, 0x1FAF3 to 140, 0x1FAF4 to 140, 0x1FAF0 to 140, 0x1FAF5 to 140, 0x1FAF6 to 140,
        0x1FAC3 to 140, 0x1FAC4 to 140, 0x1FAC5 to 140,
        0x1FAF7 to 150, 0x1FAF8 to 150,
    )

    private fun isMod(cp: Int) = cp in 0x1F3FB..0x1F3FF

    private fun codePoints(s: String): List<Int> {
        val out = ArrayList<Int>()
        var i = 0
        while (i < s.length) { val cp = s.codePointAt(i); out.add(cp); i += Character.charCount(cp) }
        return out
    }

    /** phiên bản emoji tối thiểu để hiện được [emoji] (0 = rất cũ, máy nào cũng có) */
    fun versionOf(emoji: String): Int {
        val cps = codePoints(emoji)
        var v = 0
        for ((i, cp) in cps.withIndex()) {
            when (cp) {
                in V160 -> v = maxOf(v, 160)
                in V150 -> v = maxOf(v, 150)
                in V140 -> v = maxOf(v, 140)
            }
            if (i > 0 && cps[i - 1] == 0x200D) {
                if (cp in ZWJ_151) v = maxOf(v, 151)
                // chim đen 🐦‍⬛ (15.0), phượng hoàng 🐦‍🔥 (15.1); mèo đen 🐈‍⬛ và ❤️‍🔥 là emoji cũ
                if (i > 1 && cps[i - 2] == BIRD && cp == 0x2B1B) v = maxOf(v, 150)
                if (i > 1 && cps[i - 2] == BIRD && cp == 0x1F525) v = maxOf(v, 151)
            }
            if (isMod(cp) && i > 0) TONE_VERSION[cps[i - 1]]?.let { v = maxOf(v, it) }
        }
        // gia đình dùng 🧑 + 🧒 (15.1)
        if (0x200D in cps && 0x1F9D1 in cps && 0x1F9D2 in cps) v = maxOf(v, 151)
        return v
    }

    /** emoji này gửi đi thì máy người nhận (theo mức [lvl]) hiện được */
    fun safe(emoji: String, lvl: Int = level): Boolean = versionOf(emoji) <= lvl
}
