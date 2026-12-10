package vn.zeeboard.engine

/**
 * Tự sửa từ khi bấm cách. Chỉ sửa khi:
 *  - từ vừa gõ KHÔNG phải âm tiết tiếng Việt trọn vẹn,
 *  - có đúng một cách sửa nhỏ (đổi 1 phím sang phím bên cạnh, bỏ 1 phím thừa, đảo 2 phím liền nhau)
 *    cho ra âm tiết tiếng Việt, và cách đó rõ ràng tốt hơn các cách khác,
 *  - với cách "đổi phím": chỗ chạm thật phải nằm gần phím mới (ngón tay chạm lệch), không sửa
 *    khi người dùng chạm chính giữa phím.
 * Không phụ thuộc Android để kiểm thử được.
 */
object AutoCorrect {

    /** Phím thay thế cho một lần chạm: phím bên cạnh và log(tỉ lệ khả năng) so với phím đã nhận (thường <= 0). */
    class Alt(val key: Char, val logRatio: Double)

    /** Ngưỡng: chạm phải đủ gần phím bên cạnh mới được đổi. -2.2 ~ chạm lệch quá 1/4 phím về phía phím đó. */
    const val MIN_SUB_SCORE = -2.2
    const val DELETE_SCORE = -3.0
    const val SWAP_SCORE = -3.0
    /** cách tốt nhất phải hơn cách thứ hai ít nhất chừng này, nếu không thì không sửa (không chắc). */
    const val MARGIN = 0.7

    /** Từ viết tắt, tiếng Anh hay gặp khi chat: không bao giờ sửa. */
    val NEVER = setOf(
        "ok", "oke", "okay", "okie", "hi", "hello", "bye", "the", "and", "you", "me", "lol", "haha", "hihi", "hehe", "kk",
        "ko", "k", "dc", "đc", "j", "z", "vs", "vk", "ck", "nx", "ns", "mk", "mn", "ae", "ny", "cx", "bh", "nc", "ntn",
        "bn", "bnh", "r", "rùi", "hok", "hem", "wa", "qa", "ms", "tks", "thx", "pls", "plz", "omg", "wtf", "bro", "sis",
        "app", "web", "fb", "zalo", "like", "share", "post", "link", "email", "mail", "phone", "game", "file", "video",
    )

    /** Từ tiếng Anh 2-3 chữ hay dùng không bị sửa kể cả khi từ điển chưa nạp xong: two không thành tơ, far không thành ả. */
    val SHORT_ENGLISH: Set<String> = (
        "ad am an as at be by do ex go he hi if in is it me my no of oh ok on or so to up us we ace act add ads age ago " +
        "aid aim air all and ant any app apt arc are arm art ash ask ate axe bad bag ban bar bat bay bed bee beg bet " +
        "bid big bin bio bit bob bot bow box boy bra bro bug bum bun bus but buy bye cab cam can cap car cat cod cop " +
        "cow cry cub cue cup cut dad dam day den dew did die dig dim dip doc dog dot dry due dug duo dye ear eat egg " +
        "ego end era eve eye fan far fat fax fed fee few fig fin fit fix flu fly foe fog for fox fry fun fur gap gas " +
        "gay gem get gig god got gum gun gut guy gym had ham has hat hay hen her hey hid him hip his hit hop hot how " +
        "hub hug hum hut ice icy ill ink inn ion its ivy jam jar jaw jet job jog joy jug key kid kin kit lab lap law " +
        "lay led leg let lid lie lip lit log lot low mad man map mat max may men met mic mid mix mob mod mom mop mud " +
        "mug mum nap net new nod nor not now nun nut oak odd off oil old one opt our out owe owl own pad pal pan pay " +
        "pea pen per pet pic pie pig pin pit pop pot pro pub put ram ran rap rat raw ray red ref rib rid rim rip rob " +
        "rod rot row rub rug run sad sat saw say sea see set sew sex she shy sim sin sip sir sit six ski sky son spa " +
        "spy sub sue sum sun tab tag tan tap tax tea ten the tie tin tip toe ton too top toy try two use van vet via " +
        "vow war was wax way web wed wet who why win won wow yep yes yet you zip zoo"
    ).split(' ').toSet()

    /**
     * @param raw các phím đã gõ của từ (đúng thứ tự)
     * @param alts alts[i] = các phím có thể thay cho phím thứ i (rỗng nếu không biết chỗ chạm)
     * @param userNever những từ người dùng đã từ chối sửa trước đây (so sánh chữ thường)
     * @return chuỗi phím mới nếu nên sửa, null nếu giữ nguyên
     */
    fun correct(engine: VietEngine, raw: String, alts: List<List<Alt>>, userNever: Set<String> = emptySet()): String? {
        // hai phím thì quá ít để đoán (aw là ă, không phải ưa)
        if (raw.length < 3 || alts.size != raw.length) return null
        if (!raw.all { it.isLetter() || (engine.method == VietEngine.Method.VNI && it in '0'..'9') }) return null
        val low = raw.lowercase()
        val shownLow = engine.render(raw).lowercase()
        if (shownLow.length < 2) return null
        if (low in NEVER || shownLow in NEVER || low in userNever || shownLow in userNever) return null
        // từ tiếng Anh thông dụng (code, node, mode...): không bao giờ sửa thành chữ Việt
        if (low in EnglishWords.COMMON || low in EnglishWords.BUILTIN) return null
        if (low in SHORT_ENGLISH) return null
        if (low.length >= 3 && EnglishDict.contains(low)) return null
        // gõ lặp phím dấu để lấy chữ thường (thiss -> this): cố ý, không phải chạm trúng hai lần
        if (engine.type(raw).escaped) return null
        if (engine.isCompleteWord(raw)) return null
        // viết tắt có đ mà không có nguyên âm (đc, đt, đk...): cố ý gõ, không sửa
        if ('đ' in shownLow && VietChars.stripTones(shownLow).none { VietChars.isVowelBase(it) }) return null
        // viết hoa toàn bộ (tên viết tắt, mã...) thì không sửa
        if (raw.length >= 2 && raw.all { !it.isLetter() || it.isUpperCase() }) return null

        val best = HashMap<String, Pair<String, Double>>() // chữ hiển thị -> (phím, điểm)
        fun consider(cand: String, score: Double) {
            if (cand.isEmpty() || !engine.isCompleteWord(cand)) return
            val out = engine.render(cand)
            if (out == shownLow || out == engine.render(raw)) return
            val prev = best[out]
            if (prev == null || score > prev.second) best[out] = cand to score
        }

        // 1. đổi một phím sang phím bên cạnh
        for (i in raw.indices) {
            for (a in alts[i]) {
                if (a.logRatio < MIN_SUB_SCORE) continue
                val c = if (raw[i].isUpperCase()) a.key.uppercaseChar() else a.key
                consider(raw.substring(0, i) + c + raw.substring(i + 1), a.logRatio)
            }
        }
        // 2. bỏ một phím thừa: chỉ khi thật sự giống chạm trúng 2 lần / 2 phím cùng lúc:
        //    cùng phím với chữ bên cạnh (trongg), hoặc chỗ chạm nằm sát phím của chữ bên cạnh.
        //    Không bỏ chữ chạm chính giữa phím (code -> coe là sai).
        if (raw.length >= 3) for (i in raw.indices) {
            val c = raw[i].lowercaseChar()
            val prev = if (i > 0) raw[i - 1].lowercaseChar() else null
            val next = if (i + 1 < raw.length) raw[i + 1].lowercaseChar() else null
            val doubleTap = c == prev || c == next
            val between = alts[i].any { it.logRatio >= MIN_SUB_SCORE && (it.key == prev || it.key == next) }
            if (doubleTap || between) consider(raw.removeRange(i, i + 1), DELETE_SCORE)
        }
        // 3. đảo hai phím liền nhau
        for (i in 0 until raw.length - 1) {
            if (raw[i] == raw[i + 1]) continue
            val sb = StringBuilder(raw)
            sb[i] = raw[i + 1]; sb[i + 1] = raw[i]
            consider(sb.toString(), SWAP_SCORE)
        }

        if (best.isEmpty()) return null
        val sorted = best.values.sortedByDescending { it.second }
        val top = sorted[0]
        if (sorted.size > 1 && top.second - sorted[1].second < MARGIN) return null
        return top.first
    }
}
