package vn.zeeboard.engine

/**
 * Mô hình âm tiết tiếng Việt (không thanh): phụ âm đầu + vần.
 * Dùng để (1) biết một chuỗi có thể là đầu của âm tiết hợp lệ không,
 * (2) đếm số âm tiết còn có thể ghép tiếp -> làm "xác suất" cho bộ nhận phím.
 */
object Syllable {
    private val ONSETS = listOf(
        "", "b", "c", "ch", "d", "đ", "g", "gh", "gi", "h", "k", "kh", "l", "m", "n",
        "ng", "ngh", "nh", "p", "ph", "qu", "r", "s", "t", "th", "tr", "v", "x",
    )

    private val RHYMES = """
        a ac ach ai am an ang anh ao ap at au ay
        ăc ăm ăn ăng ăp ăt
        âc âm ân âng âp ât âu ây
        e ec em en eng eo ep et
        ê êch êm ên ênh êp êt êu
        i ia ich im in inh ip it iu
        iêc iêm iên iêng iêp iêt iêu
        yêm yên yêng yêt yêu
        o oc oi om on ong op ot oong ooc
        oa oac oach oai oam oan oang oanh oao oap oat oay
        oăc oăm oăn oăng oăt
        oe oen oeo oet
        ô ôc ôi ôm ôn ông ôp ôt
        ơ ơi ơm ơn ơp ơt
        u ua uc ui um un ung up ut
        uân uâng uât uây
        uê uêch uên uênh
        uôc uôi uôm uôn uông uôt
        uơ uy uya uych uynh uyt uyu uyên uyêt
        ư ưa ưc ưi ưm ưn ưng ưt ưu
        ươc ươi ươm ươn ương ươp ươt ươu
        y
    """.trim().split(Regex("\\s+"))

    private val FRONT = setOf('i', 'e', 'ê', 'y')

    private fun allowed(onset: String, rhyme: String): Boolean {
        val f = rhyme.first()
        return when (onset) {
            "k" -> f in FRONT
            "c" -> f !in FRONT
            "gh", "ngh" -> f == 'i' || f == 'e' || f == 'ê'
            "ng" -> !(f == 'i' || f == 'e' || f == 'ê')
            "gi" -> f != 'i' && f != 'y'
            "qu" -> f != 'u' && f != 'o' && !rhyme.startsWith("uy")
            "" -> true
            else -> !rhyme.startsWith("yê")
        } && !(onset.isNotEmpty() && rhyme.startsWith("yê"))
    }

    /** tất cả âm tiết hợp lệ (chữ thường, không thanh) */
    val all: Set<String> by lazy {
        val s = HashSet<String>()
        for (o in ONSETS) for (r in RHYMES) if (allowed(o, r)) s.add(o + r)
        // "gi" đứng một mình (gì, gỉ) và "qu" + y
        s.add("gi"); s.add("quy"); s.add("quynh"); s.add("quych"); s.add("quyt"); s.add("quyên"); s.add("quyêt")
        s
    }

    /** tiền tố -> số âm tiết bắt đầu bằng tiền tố đó */
    private val prefixCount: Map<String, Int> by lazy {
        val m = HashMap<String, Int>()
        for (syl in all) for (i in 0..syl.length) {
            val p = syl.substring(0, i)
            m[p] = (m[p] ?: 0) + 1
        }
        m
    }

    /** như trên nhưng bỏ cả mũ/móc (â->a, ư->u, đ->d): Telex thêm dấu sau nên phải so "lỏng" */
    private val looseCount: Map<String, Int> by lazy {
        val m = HashMap<String, Int>()
        for (syl in all) {
            val a = VietChars.toAscii(syl)
            for (i in 0..a.length) {
                val p = a.substring(0, i)
                m[p] = (m[p] ?: 0) + 1
            }
        }
        m
    }

    /** Số âm tiết hợp lệ còn bắt đầu bằng chuỗi này (chuỗi đã bỏ thanh, chữ thường). */
    fun completions(prefixNoTone: String): Int = prefixCount[prefixNoTone] ?: 0

    /** Số âm tiết còn có thể ghép tiếp, cho phép thêm mũ/móc về sau. */
    fun looseCompletions(prefix: String): Int = looseCount[VietChars.toAscii(prefix)] ?: 0

    fun isPrefix(prefix: String) = looseCompletions(prefix) > 0

    fun isComplete(wordNoTone: String) = wordNoTone in all

    /** Âm tiết tắc (kết thúc c, ch, p, t) chỉ đi với thanh sắc hoặc nặng. */
    fun toneAllowed(wordNoTone: String, tone: Int): Boolean {
        if (tone == 0 || tone == 1 || tone == 5) return true
        val stop = wordNoTone.endsWith("c") || wordNoTone.endsWith("ch") ||
            wordNoTone.endsWith("p") || wordNoTone.endsWith("t")
        return !stop
    }

    fun warmUp() { prefixCount.size; looseCount.size }
}
