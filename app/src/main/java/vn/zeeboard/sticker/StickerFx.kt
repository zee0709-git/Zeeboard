package vn.zeeboard.sticker

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Xử lý ảnh sticker trên mảng điểm ảnh ARGB (không nhân alpha), không phụ thuộc Android để kiểm thử được.
 *
 *  - Ảnh đã tách nền (vd. giữ lâu chủ thể trong Ảnh OPPO rồi chia sẻ / sao chép) có sẵn vùng trong suốt.
 *  - Ảnh nền trơn (nền trắng, nền một màu): tự tách bằng cách loang từ mép ảnh.
 *  - Ảnh nền phức tạp: không tự tách (cần AI), chỉ có Gốc / Đầy đủ.
 */
object StickerFx {
    class Img(val w: Int, val h: Int, val px: IntArray)

    private fun a(c: Int) = c ushr 24
    private fun r(c: Int) = (c shr 16) and 0xFF
    private fun g(c: Int) = (c shr 8) and 0xFF
    private fun b(c: Int) = c and 0xFF

    /** Ảnh có vùng trong suốt đáng kể (đã tách nền sẵn). */
    fun hasTransparency(img: Img): Boolean {
        var n = 0
        for (c in img.px) if (a(c) < 200) n++
        return n > img.px.size * 0.03
    }

    private fun dist2(c: Int, rr: Int, gg: Int, bb: Int): Int {
        val dr = r(c) - rr; val dg = g(c) - gg; val db = b(c) - bb
        return dr * dr + dg * dg + db * db
    }

    /**
     * Tách nền trơn: nền phải là một màu gần như đồng nhất quanh mép ảnh. Loang từ mép qua các điểm gần màu nền.
     * Trả về ảnh mới có nền trong suốt, hoặc null nếu nền không trơn / tách ra quá ít hoặc quá nhiều.
     */
    fun removePlainBackground(img: Img, tol: Int = 40): Img? {
        val w = img.w; val h = img.h; val px = img.px
        if (w < 8 || h < 8) return null
        // màu nền = trung bình các điểm mép
        var sr = 0L; var sg = 0L; var sb = 0L; var cnt = 0
        fun edge(action: (Int) -> Unit) {
            for (x in 0 until w) { action(x); action((h - 1) * w + x) }
            for (y in 1 until h - 1) { action(y * w); action(y * w + w - 1) }
        }
        edge { i -> val c = px[i]; sr += r(c); sg += g(c); sb += b(c); cnt++ }
        val br = (sr / cnt).toInt(); val bg = (sg / cnt).toInt(); val bb = (sb / cnt).toInt()
        val t2 = tol * tol
        var near = 0
        edge { i -> if (dist2(px[i], br, bg, bb) <= t2) near++ }
        if (near < cnt * 0.85) return null

        val bgMask = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0; var tail = 0
        edge { i -> if (!bgMask[i] && a(px[i]) > 0 && dist2(px[i], br, bg, bb) <= t2) { bgMask[i] = true; queue[tail++] = i } }
        while (head < tail) {
            val i = queue[head++]
            val x = i % w; val y = i / w
            fun visit(j: Int) {
                if (!bgMask[j] && dist2(px[j], br, bg, bb) <= t2) { bgMask[j] = true; queue[tail++] = j }
            }
            if (x > 0) visit(i - 1)
            if (x < w - 1) visit(i + 1)
            if (y > 0) visit(i - w)
            if (y < h - 1) visit(i + w)
        }
        val removed = tail.toDouble() / (w * h)
        if (removed < 0.08 || removed > 0.92) return null

        val out = IntArray(w * h)
        val soft = tol * 1.8
        for (i in 0 until w * h) {
            val c = px[i]
            if (bgMask[i]) { out[i] = 0; continue }
            val x = i % w; val y = i / w
            val touchesBg = (x > 0 && bgMask[i - 1]) || (x < w - 1 && bgMask[i + 1]) ||
                (y > 0 && bgMask[i - w]) || (y < h - 1 && bgMask[i + w])
            if (touchesBg) {
                // điểm mép: càng giống màu nền càng trong, cho viền mượt
                val d = sqrt(dist2(c, br, bg, bb).toDouble())
                val k = ((d - tol) / (soft - tol)).coerceIn(0.35, 1.0)
                out[i] = ((a(c) * k).toInt() shl 24) or (c and 0xFFFFFF)
            } else out[i] = c
        }
        return Img(w, h, out)
    }

    /** Khung bao quanh phần không trong suốt: [left, top, right, bottom) hoặc null nếu ảnh trống. */
    fun bounds(img: Img, minAlpha: Int = 16): IntArray? {
        var l = img.w; var t = img.h; var r = -1; var b = -1
        for (y in 0 until img.h) for (x in 0 until img.w) {
            if (a(img.px[y * img.w + x]) >= minAlpha) {
                if (x < l) l = x; if (x > r) r = x
                if (y < t) t = y; if (y > b) b = y
            }
        }
        if (r < 0) return null
        return intArrayOf(l, t, r + 1, b + 1)
    }

    fun crop(img: Img, rect: IntArray, pad: Int = 0): Img {
        val w = rect[2] - rect[0] + 2 * pad; val h = rect[3] - rect[1] + 2 * pad
        val out = IntArray(w * h)
        for (y in rect[1] until rect[3]) for (x in rect[0] until rect[2])
            out[(y - rect[1] + pad) * w + (x - rect[0] + pad)] = img.px[y * img.w + x]
        return Img(w, h, out)
    }

    /** Cắt sát phần chủ thể. */
    fun trim(img: Img): Img = bounds(img)?.let { crop(img, it) } ?: img

    // ---- khoảng cách Euclid (Felzenszwalb & Huttenlocher), bình phương ----
    private const val INF = 1e20

    private fun edt1d(f: DoubleArray, n: Int, d: DoubleArray, v: IntArray, z: DoubleArray) {
        var k = 0
        v[0] = 0; z[0] = -INF; z[1] = INF
        for (q in 1 until n) {
            var s = ((f[q] + q * q) - (f[v[k]] + v[k] * v[k])) / (2.0 * q - 2.0 * v[k])
            while (s <= z[k]) {
                k--
                s = ((f[q] + q * q) - (f[v[k]] + v[k] * v[k])) / (2.0 * q - 2.0 * v[k])
            }
            k++
            v[k] = q; z[k] = s; z[k + 1] = INF
        }
        k = 0
        for (q in 0 until n) {
            while (z[k + 1] < q) k++
            val dq = (q - v[k]).toDouble()
            d[q] = dq * dq + f[v[k]]
        }
    }

    /** Khoảng cách từ mỗi điểm tới điểm "có hình" gần nhất (0 trong hình). */
    fun distanceField(solid: BooleanArray, w: Int, h: Int): DoubleArray {
        val grid = DoubleArray(w * h) { if (solid[it]) 0.0 else INF }
        val n = max(w, h)
        val f = DoubleArray(n); val d = DoubleArray(n); val v = IntArray(n); val z = DoubleArray(n + 1)
        for (x in 0 until w) {
            for (y in 0 until h) f[y] = grid[y * w + x]
            edt1d(f, h, d, v, z)
            for (y in 0 until h) grid[y * w + x] = d[y]
        }
        for (y in 0 until h) {
            for (x in 0 until w) f[x] = grid[y * w + x]
            edt1d(f, w, d, v, z)
            for (x in 0 until w) grid[y * w + x] = sqrt(d[x])
        }
        return grid
    }

    /** Ghép màu c (không nhân alpha) lên nền dst. */
    private fun over(src: Int, dst: Int): Int {
        val sa = a(src) / 255.0; val da = a(dst) / 255.0
        val oa = sa + da * (1 - sa)
        if (oa <= 0.0) return 0
        fun ch(s: Int, d: Int) = ((s * sa + d * da * (1 - sa)) / oa).toInt().coerceIn(0, 255)
        return ((oa * 255).toInt().coerceIn(0, 255) shl 24) or (ch(r(src), r(dst)) shl 16) or
            (ch(g(src), g(dst)) shl 8) or ch(b(src), b(dst))
    }

    /**
     * Viền trắng quanh chủ thể như sticker Messenger: viền dày [radius] điểm ảnh, thêm bóng xám rất nhẹ
     * ở mép ngoài để vẫn thấy viền trên nền chat trắng.
     */
    fun outline(img: Img, radius: Int): Img {
        val src = trim(img)
        val pad = radius + 3
        val w = src.w + 2 * pad; val h = src.h + 2 * pad
        val canvas = crop(src, intArrayOf(0, 0, src.w, src.h), pad)
        val solid = BooleanArray(w * h) { a(canvas.px[it]) >= 128 }
        if (solid.none { it }) return src
        val dist = distanceField(solid, w, h)
        val out = IntArray(w * h)
        val rad = radius.toDouble()
        for (i in 0 until w * h) {
            val d = dist[i]
            val shadowA = ((rad + 1.6 - d).coerceIn(0.0, 1.0) * 0.22 * 255).toInt()
            val whiteA = ((rad + 0.5 - d).coerceIn(0.0, 1.0) * 255).toInt()
            var c = shadowA shl 24
            c = over((whiteA shl 24) or 0xFFFFFF, c)
            out[i] = over(canvas.px[i], c)
        }
        return Img(w, h, out)
    }

    /** độ dày viền hợp lý theo cỡ ảnh */
    fun outlineRadius(w: Int, h: Int): Int = max(5, (min(w, h) * 0.045).toInt())
}
