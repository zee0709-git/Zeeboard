package vn.zeeboard.engine

import java.io.InputStream

/**
 * Từ điển tiếng Anh (assets/en/words.txt: chữ thường a-z, mỗi dòng một từ, xếp theo ABC).
 * Giữ nguyên dạng byte và tìm nhị phân: khoảng 1 MB bộ nhớ thay vì hàng chục MB nếu dùng HashSet.
 * Nguồn: từ điển kiểm tra chính tả en đi kèm trình soạn thảo Vim.
 */
object EnglishDict {
    @Volatile private var data = ByteArray(0)

    val loaded get() = data.isNotEmpty()

    fun load(input: InputStream) {
        val b = input.use { it.readBytes() }
        data = b
    }

    fun contains(word: String) = find(word, prefix = false)

    /** có từ nào bắt đầu bằng [p] không (kể cả chính nó) */
    fun hasPrefix(p: String) = find(p, prefix = true)

    private fun find(w: String, prefix: Boolean): Boolean {
        val d = data
        if (d.isEmpty() || w.isEmpty() || !w.all { it in 'a'..'z' }) return false
        // lo, hi luôn là đầu dòng; tìm dòng đầu tiên >= w
        var lo = 0
        var hi = d.size
        while (lo < hi) {
            var s = (lo + hi) ushr 1
            while (s > lo && d[s - 1] != NL) s--
            if (compare(d, s, w) < 0) {
                while (s < d.size && d[s] != NL) s++
                lo = s + 1
            } else hi = s
        }
        if (lo + w.length > d.size) return false
        for (i in w.indices) if (d[lo + i] != w[i].code.toByte()) return false
        return prefix || lo + w.length == d.size || d[lo + w.length] == NL
    }

    private fun compare(d: ByteArray, start: Int, w: String): Int {
        for (i in w.indices) {
            val c = if (start + i < d.size) d[start + i].toInt() else NL.toInt()
            if (c != w[i].code) return c - w[i].code // hết dòng (NL) nhỏ hơn mọi chữ cái
        }
        return if (start + w.length >= d.size || d[start + w.length] == NL) 0 else 1
    }

    private const val NL: Byte = 10
}
