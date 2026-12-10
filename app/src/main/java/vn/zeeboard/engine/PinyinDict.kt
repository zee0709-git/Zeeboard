package vn.zeeboard.engine

import java.io.BufferedReader

/**
 * Từ điển pinyin -> chữ Hán (giản thể), dựng từ CC-CEDICT (tools/BuildPinyin.java).
 * Mỗi dòng: pinyin không dấu viết liền \t điểm thông dụng \t các từ cách nhau dấu cách (thông dụng trước).
 */
class PinyinDict(reader: BufferedReader) {
    private val keys: Array<String>
    private val vals: Array<String>
    private val scores: IntArray

    init {
        val k = ArrayList<String>(90_000); val v = ArrayList<String>(90_000); val s = ArrayList<Int>(90_000)
        reader.useLines { lines ->
            for (line in lines) {
                val t = line.indexOf('\t')
                if (t <= 0) continue
                val t2 = line.indexOf('\t', t + 1)
                k.add(line.substring(0, t))
                if (t2 > 0) { s.add(line.substring(t + 1, t2).toIntOrNull() ?: 0); v.add(line.substring(t2 + 1)) }
                else { s.add(0); v.add(line.substring(t + 1)) }
            }
        }
        // tự xếp lại cho chắc (tìm nhị phân cần đúng thứ tự)
        val order = k.indices.sortedBy { k[it] }
        keys = Array(order.size) { k[order[it]] }
        vals = Array(order.size) { v[order[it]] }
        scores = IntArray(order.size) { s[order[it]] }
    }

    val size get() = keys.size

    /** một lựa chọn trên thanh chữ: [word] thay cho [consumed] chữ cái đầu của chuỗi pinyin đang gõ */
    data class Cand(val word: String, val consumed: Int)

    private fun indexOf(key: String): Int = keys.binarySearch(key)

    fun exact(key: String): List<String> {
        val i = indexOf(key)
        return if (i >= 0) vals[i].split(' ') else emptyList()
    }

    /** các pinyin bắt đầu bằng [prefix] (không kể chính nó), thông dụng trước */
    private fun longer(prefix: String, limit: Int): List<Int> {
        var i = indexOf(prefix).let { if (it >= 0) it + 1 else -it - 1 }
        val out = ArrayList<Int>()
        while (i < keys.size && keys[i].startsWith(prefix) && out.size < 3000) { out.add(i); i++ }
        return out.sortedWith(compareBy({ -scores[it] }, { keys[it].length })).take(limit)
    }

    /**
     * Các lựa chọn cho chuỗi pinyin [buf] (vd. "nihaoma"): khớp cả chuỗi trước, rồi từ dài hơn đang gõ dở,
     * rồi các từ khớp phần đầu (chọn xong phần đầu thì phần còn lại gõ tiếp: 你好 + "ma").
     */
    fun candidates(buf: String, max: Int = 80): List<Cand> {
        val b = buf.lowercase()
        if (b.isEmpty()) return emptyList()
        val out = LinkedHashMap<String, Cand>()
        fun add(w: String, n: Int) { if (w.isNotEmpty() && out.size < max) out.putIfAbsent("$w|$n", Cand(w, n)) }
        val ex = exact(b)
        // khớp cả chuỗi: vài lựa chọn đầu trước, phần còn lại để sau từ gõ dở
        ex.take(12).forEach { add(it, b.length) }
        for (i in longer(b, 10)) add(vals[i].substringBefore(' '), b.length)
        ex.drop(12).forEach { add(it, b.length) }
        // khớp phần đầu: phần đầu dài nhất trước
        var first = true
        for (len in b.length - 1 downTo 1) {
            val words = exact(b.substring(0, len))
            if (words.isEmpty()) continue
            (if (first) words else words.take(8)).forEach { add(it, len) }
            first = false
        }
        return out.values.toList()
    }
}
