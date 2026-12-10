package vn.zeeboard.engine

/**
 * Gõ tắt do người dùng tự đặt (kiểu AutoHotkey):
 *  - [trigger]: các phím bấm (vd. "ss", "ko"), so không phân biệt hoa thường
 *  - [instant]: thay ngay khi vừa gõ xong trigger (không chờ dấu cách); tắt thì chỉ thay khi cả từ đúng bằng trigger rồi bấm cách
 *  - [fast]: chỉ thay khi các phím của trigger được gõ liền nhau nhanh (vd. ss nhanh = ß, ss chậm = ss)
 */
data class Shortcut(val trigger: String, val replace: String, val instant: Boolean, val fast: Boolean)

object Shortcuts {
    /** "gõ nhanh": các phím cách nhau không quá chừng này (ms) */
    const val FAST_MS = 250L

    /** lưu dạng mỗi dòng: trigger \t replace \t cờ (i = ngay, f = nhanh) */
    fun encode(list: List<Shortcut>): String = list.joinToString("\n") {
        "${clean(it.trigger)}\t${clean(it.replace)}\t" + (if (it.instant) "i" else "") + (if (it.fast) "f" else "")
    }

    fun parse(s: String?): List<Shortcut> = (s ?: "").split('\n').mapNotNull { line ->
        val p = line.split('\t')
        if (p.size < 2 || p[0].isEmpty() || p[1].isEmpty()) null
        else {
            val flags = p.getOrElse(2) { "" }
            Shortcut(p[0], p[1], 'i' in flags, 'f' in flags && 'i' in flags)
        }
    }

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')

    /**
     * Gõ tắt "thay ngay" khớp với đuôi chuỗi phím [raw]. [times]: thời điểm bấm từng phím của [raw]
     * (cùng độ dài; khác độ dài thì không xét được điều kiện gõ nhanh). Trigger dài hơn được ưu tiên.
     */
    fun matchInstant(list: List<Shortcut>, raw: CharSequence, times: List<Long>, fastMs: Long = FAST_MS): Shortcut? {
        val low = raw.toString().lowercase()
        return list.filter { it.instant && low.endsWith(it.trigger.lowercase()) }
            .sortedByDescending { it.trigger.length }
            .firstOrNull { s -> !s.fast || isFast(times, raw.length, s.trigger.length, fastMs) }
    }

    private fun isFast(times: List<Long>, rawLen: Int, n: Int, fastMs: Long): Boolean {
        if (n < 2) return true
        if (times.size != rawLen || times.size < n) return false
        for (i in times.size - n + 1 until times.size) if (times[i] - times[i - 1] > fastMs) return false
        return true
    }

    /** gõ tắt cả từ: [raw] đúng bằng trigger (bấm cách thì thay) */
    fun matchWord(list: List<Shortcut>, raw: CharSequence): Shortcut? {
        val low = raw.toString().lowercase()
        return list.firstOrNull { !it.instant && it.trigger.lowercase() == low }
    }
}
