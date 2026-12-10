package vn.zeeboard.engine

/** Bảng chữ cái tiếng Việt: nguyên âm gốc (kể cả có mũ/móc/trăng) và 6 thanh. */
object VietChars {
    // thanh: 0 ngang, 1 sắc, 2 huyền, 3 hỏi, 4 ngã, 5 nặng
    private val TABLE: Map<Char, String> = mapOf(
        'a' to "aáàảãạ", 'ă' to "ăắằẳẵặ", 'â' to "âấầẩẫậ",
        'e' to "eéèẻẽẹ", 'ê' to "êếềểễệ",
        'i' to "iíìỉĩị",
        'o' to "oóòỏõọ", 'ô' to "ôốồổỗộ", 'ơ' to "ơớờởỡợ",
        'u' to "uúùủũụ", 'ư' to "ưứừửữự",
        'y' to "yýỳỷỹỵ",
    )

    /** ký tự có dấu -> (gốc, thanh) */
    private val DECOMPOSE: Map<Char, Pair<Char, Int>> = buildMap {
        for ((base, forms) in TABLE) forms.forEachIndexed { t, c -> put(c, base to t) }
    }

    fun isVowelBase(c: Char) = TABLE.containsKey(c)

    fun withTone(base: Char, tone: Int): Char = TABLE[base]?.get(tone) ?: base

    /** Tách một ký tự (thường) thành (gốc có mũ/móc, thanh). Không phải nguyên âm thì thanh = 0. */
    fun decompose(c: Char): Pair<Char, Int> = DECOMPOSE[c] ?: (c to 0)

    /** Bỏ thanh, giữ mũ/móc: "việt" -> "viêt" */
    fun stripTones(s: String): String = buildString(s.length) {
        for (c in s) {
            val lower = c.lowercaseChar()
            val (b, _) = decompose(lower)
            append(if (c.isUpperCase()) b.uppercaseChar() else b)
        }
    }

    /** Bỏ mọi dấu: "việt đẹp" -> "viet dep" (dùng cho tìm kiếm emoji) */
    fun toAscii(s: String): String = buildString(s.length) {
        for (c in s.lowercase()) {
            val (b, _) = decompose(c)
            append(
                when (b) {
                    'ă', 'â' -> 'a'; 'ê' -> 'e'; 'ô', 'ơ' -> 'o'; 'ư' -> 'u'; 'đ' -> 'd'
                    else -> b
                }
            )
        }
    }
}
