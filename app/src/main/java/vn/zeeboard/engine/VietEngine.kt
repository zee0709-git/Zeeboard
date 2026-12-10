package vn.zeeboard.engine

import kotlin.math.ln

/**
 * Bộ gõ Telex / VNI. Không phụ thuộc Android.
 * Đầu vào là chuỗi phím thô của từ đang gõ; đầu ra là chữ đã ghép dấu.
 * Dấu được đặt tự do: "chuwa", "chuaw", "vietej" đều cho kết quả đúng.
 */
class VietEngine(
    var method: Method = Method.TELEX,
    /** true: hoà, thuỷ (kiểu mới); false: hòa, thủy (kiểu cũ) */
    var newToneStyle: Boolean = false,
) {
    enum class Method { TELEX, VNI }

    /** teencode: z đứng đầu từ thay cho d / gi / v (zữ, zị, zằn, zui) */
    var teenZ: Boolean = true

    private fun norm(s: String) = if (teenZ && s.isNotEmpty() && s[0] == 'z') "d" + s.substring(1) else s
    private fun isPre(s: String) = Syllable.isPrefix(norm(s))
    private fun isComp(s: String) = Syllable.isComplete(norm(s))
    private fun loose(s: String) = Syllable.looseCompletions(norm(s))

    /** fromW: chữ ư sinh ra từ phím w đứng riêng (không có u gõ trước) -> gõ w lần nữa thì thành chữ w */
    private class L(var base: Char, val upper: Boolean, val fromW: Boolean = false) {
        /** chữ ô vừa đổi từ ơ (owo -> ô): gõ o lần nữa là kéo dài chữ ơ (owoo -> ơoo) */
        var fromHorn = false
    }

    private inner class State {
        val letters = ArrayList<L>()
        var tone = 0
        var transformed = false
        /** người dùng gõ lặp phím dấu để thoát (ass -> as): giữ nguyên, không kiểm tra chính tả */
        var escaped = false

        fun isV(l: L) = VietChars.isVowelBase(l.base)
        fun hasVowel() = letters.any { isV(it) }
        /** chỉ mới gõ phụ âm "gi" (chữ i ở đây thuộc phụ âm đầu) */
        fun giOnly() = letters.size == 2 && letters[0].base == 'g' && letters[1].base == 'i' && tone == 0

        fun appendLit(c: Char) {
            letters.add(L(c.lowercaseChar(), c.isUpperCase()))
        }

        /** chỉ số các nguyên âm làm "lõi" (bỏ u của qu, i của gi) */
        fun cluster(): List<Int> {
            var i = letters.indexOfFirst { isV(it) }
            if (i < 0) return emptyList()
            if (i > 0 && i + 1 < letters.size && isV(letters[i + 1])) {
                val prev = letters[i - 1].base
                if ((prev == 'q' && letters[i].base == 'u') || (prev == 'g' && letters[i].base == 'i')) i++
            }
            val out = ArrayList<Int>()
            var j = i
            while (j < letters.size && isV(letters[j])) { out.add(j); j++ }
            return out
        }

        /** chữ đã có sẵn trên màn hình: lấy đúng như đang hiện, không coi là phím dấu (s trong "mast" là chữ s) */
        fun seed(c: Char) {
            val (b, t) = VietChars.decompose(c.lowercaseChar())
            letters.add(L(b, c.isUpperCase()))
            if (t > 0) tone = t
            if (t > 0 || b in "ăâêôơưđ") transformed = true
        }

        fun feed(c: Char) {
            val lc = c.lowercaseChar()
            // chữ đã có dấu (từ giữ lâu phím) hoặc chữ Việt gõ sẵn
            val (b, t) = VietChars.decompose(lc)
            if (lc != b || lc in "ăâêôơưđ") {
                letters.add(L(b, c.isUpperCase()))
                if (t > 0) tone = t
                transformed = true
                return
            }
            // từ đã không còn là tiếng Việt (gõ tiếng Anh): mọi phím sau đó là chữ thường
            if (letters.isNotEmpty() && !escaped && !isPre(noTone())) { appendLit(c); return }
            // chụp trạng thái: nếu phím dấu làm từ không còn là tiếng Việt thì coi phím đó là chữ thường
            val snapBases = letters.map { it.base }
            val snapTone = tone
            val snapTransformed = transformed
            val wasEscaped = escaped
            if (method == Method.TELEX) telex(c, lc) else vni(c, lc)
            if (escaped && !wasEscaped) return
            val modified = tone != snapTone ||
                snapBases.indices.any { letters[it].base != snapBases[it] } ||
                (letters.size == snapBases.size + 1 && letters.last().base != lc)
            if (modified && !isPre(noTone())) {
                for (i in snapBases.indices) letters[i].base = snapBases[i]
                while (letters.size > snapBases.size) letters.removeAt(letters.size - 1)
                tone = snapTone
                transformed = snapTransformed
                appendLit(c)
            }
        }

        fun noTone(): String = buildString { for (l in letters) append(l.base) }

        private fun telex(c: Char, lc: Char) {
            when (lc) {
                's', 'f', 'r', 'x', 'j' ->
                    if (hasVowel()) applyTone("sfrxj".indexOf(lc) + 1, c) else appendLit(c)
                'z' -> if (hasVowel() && tone != 0) { tone = 0; transformed = true } else appendLit(c)
                'w' -> when (horn(c)) {
                    // "gi" là phụ âm đầu như d, z, r: giw -> giư (giwax -> giữa)
                    Res.NONE -> if ((!hasVowel() || giOnly()) && !escaped) {
                        letters.add(L('ư', c.isUpperCase(), fromW = true)); transformed = true
                    } else appendLit(c)
                    else -> {}
                }
                // kéo dài nguyên âm kiểu teencode (đóooo, nhaaa): sau khi đã thoát dấu mũ, gõ tiếp cùng chữ là chữ thường
                'a', 'e', 'o' -> if (escaped && letters.lastOrNull()?.base == lc) appendLit(c)
                    else if (!circumflex(lc, c)) appendLit(c)
                'd' -> if (!stroke(c)) appendLit(c)
                else -> appendLit(c)
            }
        }

        private fun vni(c: Char, lc: Char) {
            when (lc) {
                in '1'..'5' -> if (hasVowel()) applyTone(lc - '0', c) else appendLit(c)
                '0' -> if (hasVowel() && tone != 0) { tone = 0; transformed = true } else appendLit(c)
                '6' -> {
                    val cl = cluster()
                    val idx = cl.firstOrNull { letters[it].base in "aeoâêô" }
                    if (idx == null) appendLit(c) else {
                        val l = letters[idx]
                        when (l.base) {
                            'a' -> l.base = 'â'; 'e' -> l.base = 'ê'; 'o' -> l.base = 'ô'
                            'â' -> { l.base = 'a'; appendLit(c); escaped = true; return }
                            'ê' -> { l.base = 'e'; appendLit(c); escaped = true; return }
                            'ô' -> { l.base = 'o'; appendLit(c); escaped = true; return }
                        }
                        transformed = true
                    }
                }
                '7' -> if (horn(c, breve = false) == Res.NONE) appendLit(c)
                '8' -> {
                    val idx = cluster().firstOrNull { letters[it].base == 'a' || letters[it].base == 'ă' }
                    if (idx == null) appendLit(c) else {
                        val l = letters[idx]
                        if (l.base == 'ă') { l.base = 'a'; appendLit(c); escaped = true } else { l.base = 'ă'; transformed = true }
                    }
                }
                '9' -> if (!stroke(c)) appendLit(c)
                else -> appendLit(c)
            }
        }

        private fun applyTone(t: Int, c: Char) {
            if (tone == t) { tone = 0; appendLit(c); escaped = true } else { tone = t; transformed = true }
        }

        /** d -> đ (chỉ ở phụ âm đầu) */
        private fun stroke(c: Char): Boolean {
            if (letters.isEmpty()) return false
            val first = letters[0]
            return when (first.base) {
                'd' -> { first.base = 'đ'; transformed = true; true }
                'đ' -> { first.base = 'd'; appendLit(c); escaped = true; true }
                else -> false
            }
        }

        private fun circumflex(plain: Char, c: Char): Boolean {
            val circ = when (plain) { 'a' -> 'â'; 'e' -> 'ê'; else -> 'ô' }
            val cl = cluster()
            if (cl.isEmpty()) return false
            // không có vần "ưâ": a gõ sau "ưa" là kéo dài (chuwaaaa -> chưaaaa)
            if (plain == 'a' && cl.any { letters[it].base == 'ư' }) return false
            cl.firstOrNull { letters[it].base == 'ô' && letters[it].fromHorn && plain == 'o' }?.let {
                letters[it].base = 'ơ'; letters[it].fromHorn = false
                appendLit(c); appendLit(c); escaped = true; return true
            }
            cl.firstOrNull { letters[it].base == plain }?.let {
                letters[it].base = circ; transformed = true; return true
            }
            cl.firstOrNull { letters[it].base == circ }?.let {
                letters[it].base = plain; appendLit(c); escaped = true; return true
            }
            // đổi dấu: ă -> â (lawa -> lâ), ơ -> ô (owo -> ô)
            if (!escaped) {
                val other = if (plain == 'a') 'ă' else if (plain == 'o') 'ơ' else return false
                cl.firstOrNull { letters[it].base == other && !(other == 'ơ' && cl.any { k -> letters[k].base == 'ư' }) }?.let {
                    letters[it].base = circ; letters[it].fromHorn = other == 'ơ'; transformed = true; return true
                }
            }
            return false
        }

        /** w (Telex) hoặc 7 (VNI): móc/trăng. */
        fun horn(c: Char, breve: Boolean = true): Res {
            val cl = cluster()
            if (cl.isEmpty()) return Res.NONE
            val bases = cl.map { letters[it].base }
            // cặp u-o: ghép thành ươ (kể cả khi một nửa đã có móc: "ưo" + w)
            for (k in 0 until bases.size - 1) {
                if ((bases[k] == 'u' || bases[k] == 'ư') && (bases[k + 1] == 'o' || bases[k + 1] == 'ô' || bases[k + 1] == 'ơ')) {
                    if (bases[k] == 'ư' && bases[k + 1] == 'ơ') {
                        letters[cl[k]].base = 'u'; letters[cl[k + 1]].base = 'o'; appendLit(c); escaped = true
                        return Res.UNDONE
                    }
                    letters[cl[k]].base = 'ư'; letters[cl[k + 1]].base = 'ơ'; transformed = true
                    return Res.APPLIED
                }
            }
            // ư sinh ra từ phím w đứng riêng: gõ w lần nữa thì trả lại đúng một chữ w (ww -> w, tww -> tw)
            cl.firstOrNull { letters[it].base == 'ư' && letters[it].fromW }?.let { wi ->
                letters[wi] = L('w', letters[wi].upper)
                escaped = true
                return Res.UNDONE
            }
            // đã có móc/trăng -> gõ lần nữa là bỏ dấu
            if (bases.any { it == 'ư' || it == 'ơ' || (breve && it == 'ă') }) {
                for (i in cl) letters[i].base = when (letters[i].base) {
                    'ư' -> 'u'; 'ơ' -> 'o'; 'ă' -> if (breve) 'a' else 'ă'; else -> letters[i].base
                }
                appendLit(c); escaped = true
                return Res.UNDONE
            }
            if (bases.size >= 2 && bases[0] == 'u' && bases[1] == 'a') {
                letters[cl[0]].base = 'ư'; transformed = true; return Res.APPLIED
            }
            if (breve && bases.size >= 2 && bases[0] == 'o' && bases[1] == 'a') {
                letters[cl[1]].base = 'ă'; transformed = true; return Res.APPLIED
            }
            val order = if (breve) listOf('u', 'o', 'a') else listOf('u', 'o')
            for (target in order) {
                val k = bases.indexOf(target)
                if (k >= 0) {
                    letters[cl[k]].base = when (target) { 'u' -> 'ư'; 'o' -> 'ơ'; else -> 'ă' }
                    transformed = true
                    return Res.APPLIED
                }
            }
            // đổi dấu: ô -> ơ (oow -> ơ), â -> ă (aaw -> ă)
            if (!escaped) for (target in if (breve) listOf('ô', 'â') else listOf('ô')) {
                val k = bases.indexOf(target)
                if (k >= 0) {
                    letters[cl[k]].base = if (target == 'ô') 'ơ' else 'ă'
                    transformed = true
                    return Res.APPLIED
                }
            }
            return Res.NONE
        }

        fun tonePos(): Int {
            val cl = cluster().toMutableList()
            if (cl.isEmpty()) return -1
            // phụ âm cuối thật: sau nguyên âm cuối cùng (kể cả phần kéo dài), không phải chữ lặp (nhìuuuu)
            val codaAfter = cl.last() + 1 < letters.size
            // vần oong, ooc: dấu nằm ở chữ o thứ hai (goòng, moóc, soóc)
            if (codaAfter && cl.size == 2 && cl.all { letters[it].base == 'o' }) return cl[1]
            // nguyên âm kéo dài (đóooo): đặt dấu như khi chưa kéo dài
            while (cl.size > 1 && letters[cl.last()].base == letters[cl[cl.size - 2]].base) cl.removeAt(cl.size - 1)
            val bases = cl.map { letters[it].base }
            if ('ơ' in bases) return cl[bases.indexOf('ơ')]
            val mod = bases.indexOfFirst { it in "ăâêôư" }
            if (mod >= 0) return cl[mod]
            return when (cl.size) {
                1 -> cl[0]
                2 -> {
                    val hasCoda = codaAfter
                    val pair = "${bases[0]}${bases[1]}"
                    if (hasCoda) cl[1]
                    else if (newToneStyle && (pair == "oa" || pair == "oe" || pair == "uy")) cl[1]
                    else cl[0]
                }
                else -> cl[1]
            }
        }

        fun output(): String {
            val pos = if (tone != 0) tonePos() else -1
            val sb = StringBuilder(letters.size)
            letters.forEachIndexed { i, l ->
                val ch = if (i == pos) VietChars.withTone(l.base, tone) else l.base
                sb.append(if (l.upper) ch.uppercaseChar() else ch)
            }
            return sb.toString()
        }
    }

    private enum class Res { APPLIED, UNDONE, NONE }

    /**
     * [escaped]: người dùng gõ lặp phím dấu để lấy chữ thường (thiss -> this). [tone]: thanh đang đặt, 0 = không.
     * [doubled]: hai phím lặp đó liền nhau (pass), khác với phím dấu gặp lại sau chữ khác (tests, deepen).
     */
    class Typed(val text: String, val escaped: Boolean, val tone: Int, val doubled: Boolean)

    /**
     * Chuỗi phím thô -> chữ hiển thị. Không ra âm tiết tiếng Việt thì trả lại nguyên phím đã gõ.
     * [lit]: số chữ đầu của [raw] là chữ đã hiện sẵn (còn lại sau khi xoá, hoặc có từ trước), không phải phím bấm.
     */
    fun render(raw: String, lit: Int = 0): String = type(raw, lit).text

    /** [plainAfterEscape]: sau khi người dùng đã thoát dấu, mọi phím còn lại là chữ thường */
    fun type(raw: String, lit: Int = 0, plainAfterEscape: Boolean = false): Typed {
        val st = State()
        var doubled = false
        raw.forEachIndexed { i, c ->
            val before = st.escaped
            if (i < lit) st.seed(c) else if (plainAfterEscape && st.escaped) st.appendLit(c) else st.feed(c)
            if (!before && st.escaped) doubled = i > 0 && raw[i - 1].equals(c, ignoreCase = true)
        }
        return Typed(finish(st, raw), st.escaped, st.tone, doubled)
    }

    private fun finish(st: State, raw: String): String {
        if (raw.isEmpty()) return ""
        val out = st.output()
        if (!st.transformed || st.escaped) return out
        val key = VietChars.stripTones(out).lowercase()
        if (isPre(key)) return out
        // kéo dài chữ cuối kiểu teencode (ừuuu, zậyyy, đóooo): bỏ phần lặp mà vẫn là tiếng Việt thì giữ dấu
        if (isPre(collapseTail(key, vowelsOnly = false))) return out
        // chữ viết tắt không có nguyên âm (đc, đt, đk, đg...): giữ chữ đ như iOS
        if (key.none { VietChars.isVowelBase(it) }) return out
        return raw
    }

    /**
     * "ưuuu" -> "ưu", "đoooo" -> "đo", "lămmmm" -> "lăm": gộp chuỗi chữ giống nhau ở cuối thành một chữ.
     * vowelsOnly: chỉ gộp nguyên âm (khi xét chính tả cho tự sửa: phụ âm lặp một lần như "trongg" là gõ nhầm).
     */
    private fun collapseTail(s: String, vowelsOnly: Boolean = true): String {
        if (s.length < 2) return s
        val last = s.last()
        if (vowelsOnly && !VietChars.isVowelBase(last)) return s
        var i = s.length - 1
        while (i > 0 && s[i - 1] == last) i--
        return if (s.length - i >= 2) s.substring(0, i + 1) else s
    }

    /** Số âm tiết tiếng Việt còn có thể ghép tiếp từ chuỗi phím này (0 = không còn là tiếng Việt). */
    fun completions(raw: String, lit: Int = 0): Int =
        loose(VietChars.stripTones(render(raw, lit)).lowercase())

    /** từ kéo dài kiểu teencode (lắmmmm, ngonnn, đóoo): bỏ phần lặp ở cuối thì là âm tiết trọn vẹn */
    fun isStretchedWord(raw: String, lit: Int = 0): Boolean {
        val key = VietChars.stripTones(render(raw, lit)).lowercase()
        val c = collapseTail(key, vowelsOnly = false)
        return c != key && isComp(c)
    }

    /** Chuỗi phím thô có phải là một âm tiết tiếng Việt trọn vẹn không. */
    fun isCompleteWord(raw: String, lit: Int = 0): Boolean {
        val key = VietChars.stripTones(render(raw, lit)).lowercase()
        return isComp(key) || isComp(collapseTail(key))
    }

    /**
     * Log-xác suất cho từng phím ứng viên là phím bấm tiếp theo.
     * Trả về null nếu từ đang gõ đã không còn là tiếng Việt (khi đó không đoán).
     * [english]: chuỗi này có thể là đầu một từ tiếng Anh không; nếu có thì không dìm phím đó xuống
     * (trước đây gõ "mast" rồi chạm e hơi lệch là bị kéo sang r, vì "mate" không phải tiếng Việt).
     */
    fun keyLogPriors(raw: String, keys: List<Char>, lit: Int = 0, english: (String) -> Boolean = { false }): DoubleArray? {
        if (raw.isNotEmpty() && completions(raw, lit) == 0) return null
        val cur = VietChars.stripTones(render(raw, lit)).lowercase()
        val curComplete = isComp(cur)
        val w = DoubleArray(keys.size) { i ->
            val next = VietChars.stripTones(render(raw + keys[i], lit)).lowercase()
            val c = loose(next)
            when {
                c == 0 -> if (raw.length >= 3 && english((raw + keys[i]).lowercase())) 0.5 else 0.02
                // phím dấu thanh: chữ không đổi, chỉ thêm thanh -> thường bấm khi đã đủ âm tiết
                next == cur && raw.isNotEmpty() -> if (curComplete) 1.5 else 0.3
                else -> ln(1.0 + c) + 1.0
            }
        }
        val sum = w.sum()
        return DoubleArray(keys.size) { ln(w[it] / sum) }
    }
}
