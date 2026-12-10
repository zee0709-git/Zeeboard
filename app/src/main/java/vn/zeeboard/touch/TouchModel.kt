package vn.zeeboard.touch

import android.content.SharedPreferences
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Học cách chạm riêng của người dùng: với mỗi phím chữ, lưu "tâm thật" (độ lệch so với tâm hình học)
 * và độ toả, tính theo đơn vị bề rộng / chiều cao phím. Chỉ lưu số, không lưu ký tự đã gõ theo thứ tự.
 */
class TouchModel(private val sp: SharedPreferences, private val orientationKey: String) {

    class Stat(var mx: Float = 0f, var my: Float = 0f, var vx: Float = DEF_SX * DEF_SX, var vy: Float = DEF_SY * DEF_SY, var n: Int = 0)

    companion object {
        const val DEF_SX = 0.40f
        const val DEF_SY = 0.38f
        private const val RATE = 0.02f
        private const val MAX_SHIFT = 0.5f
        private const val MIN_SAMPLES = 30
        fun clearAll(sp: SharedPreferences) {
            sp.edit().remove("touch_portrait").remove("touch_landscape").apply()
        }
        fun totalSamples(sp: SharedPreferences): Int {
            var total = 0
            for (k in listOf("touch_portrait", "touch_landscape")) {
                val s = sp.getString(k, "") ?: ""
                for (part in s.split(';')) {
                    val f = part.split(',')
                    if (f.size == 6) total += f[5].toIntOrNull() ?: 0
                }
            }
            return total
        }
    }

    private val stats = HashMap<Char, Stat>()
    private var dirty = 0

    init { load() }

    private fun prefKey() = "touch_$orientationKey"

    private fun load() {
        val s = sp.getString(prefKey(), "") ?: ""
        for (part in s.split(';')) {
            val f = part.split(',')
            if (f.size != 6 || f[0].isEmpty()) continue
            stats[f[0][0]] = Stat(f[1].toFloat(), f[2].toFloat(), f[3].toFloat(), f[4].toFloat(), f[5].toInt())
        }
    }

    fun save() {
        if (dirty == 0) return
        val s = stats.entries.joinToString(";") { (k, v) -> "$k,${v.mx},${v.my},${v.vx},${v.vy},${v.n}" }
        sp.edit().putString(prefKey(), s).apply()
        dirty = 0
    }

    private fun globalMean(): Pair<Float, Float> {
        var sx = 0f; var sy = 0f; var w = 0f
        for (s in stats.values) { val k = min(s.n, 200).toFloat(); sx += s.mx * k; sy += s.my * k; w += k }
        return if (w > 0) (sx / w) to (sy / w) else 0f to 0f
    }

    /** Tâm hiệu dụng và độ lệch chuẩn của phím (đơn vị: bề rộng/chiều cao phím). */
    fun params(key: Char): FloatArray {
        val s = stats[key]
        val (gx, gy) = globalMean()
        if (s == null) return floatArrayOf(gx * 0.5f, gy * 0.5f, DEF_SX, DEF_SY)
        // phím ít dữ liệu: mượn độ lệch chung của các phím khác
        val a = min(1f, s.n / MIN_SAMPLES.toFloat())
        val mx = s.mx * a + gx * (1 - a)
        val my = s.my * a + gy * (1 - a)
        val sx = (sqrt(s.vx) * a + DEF_SX * (1 - a)).coerceIn(0.25f, 0.6f)
        val sy = (sqrt(s.vy) * a + DEF_SY * (1 - a)).coerceIn(0.25f, 0.6f)
        return floatArrayOf(mx, my, sx, sy)
    }

    /** Ghi một lần chạm đã được xác nhận là phím [key]; nx, ny = độ lệch so với tâm hình học. */
    fun add(key: Char, nx: Float, ny: Float) {
        if (abs(nx) > 1f || abs(ny) > 1f) return
        val s = stats.getOrPut(key) { Stat() }
        s.n++
        val r = max(RATE, 1f / (s.n + 1))
        val dx = nx - s.mx; val dy = ny - s.my
        s.mx = (s.mx + r * dx).coerceIn(-MAX_SHIFT, MAX_SHIFT)
        s.my = (s.my + r * dy).coerceIn(-MAX_SHIFT, MAX_SHIFT)
        s.vx = (1 - r) * s.vx + r * dx * dx
        s.vy = (1 - r) * s.vy + r * dy * dy
        dirty++
        if (dirty >= 40) save()
    }

    fun samples(): Int = stats.values.sumOf { it.n }
}
