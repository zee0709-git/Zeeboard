package vn.zeeboard.sticker

import java.io.OutputStream

/**
 * Ghi ảnh GIF động (GIF89a, lặp vô hạn). Mỗi khung có bảng màu riêng 256 màu.
 * Không phụ thuộc Android để kiểm thử được.
 */
class GifEncoder(private val out: OutputStream, private val width: Int, private val height: Int) {

    init {
        require(width in 1..65535 && height in 1..65535)
        writeAscii("GIF89a")
        short(width); short(height)
        out.write(0x00)  // không có bảng màu chung
        out.write(0); out.write(0)
        // lặp vô hạn (NETSCAPE2.0)
        out.write(0x21); out.write(0xFF); out.write(11); writeAscii("NETSCAPE2.0")
        out.write(3); out.write(1); short(0); out.write(0)
    }

    /** pixels: ARGB, đúng width*height; delayCs: thời gian hiện khung, phần trăm giây */
    fun addFrame(pixels: IntArray, delayCs: Int) {
        require(pixels.size == width * height)
        val (palette, index) = quantize(pixels)
        // điều khiển khung: không trong suốt, giữ khung cũ khi vẽ khung mới
        out.write(0x21); out.write(0xF9); out.write(4)
        out.write(0x04); short(delayCs.coerceIn(2, 65535)); out.write(0); out.write(0)
        // mô tả khung + bảng màu riêng 256 màu
        out.write(0x2C); short(0); short(0); short(width); short(height)
        out.write(0x80 or 0x07)
        for (i in 0 until 256) {
            val c = palette[i]
            out.write((c shr 16) and 0xFF); out.write((c shr 8) and 0xFF); out.write(c and 0xFF)
        }
        lzw(index)
    }

    fun finish() {
        out.write(0x3B)
        out.flush()
    }

    private fun writeAscii(s: String) { for (ch in s) out.write(ch.code) }
    private fun short(v: Int) { out.write(v and 0xFF); out.write((v shr 8) and 0xFF) }

    // ---------------- giảm màu: chọn 256 ô màu (5 bit mỗi kênh) xuất hiện nhiều nhất ----------------
    private val count = IntArray(32768)
    private val sumR = LongArray(32768); private val sumG = LongArray(32768); private val sumB = LongArray(32768)
    private val lookup = IntArray(32768)

    private fun quantize(px: IntArray): Pair<IntArray, ByteArray> {
        count.fill(0); sumR.fill(0); sumG.fill(0); sumB.fill(0)
        for (c in px) {
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            val k = ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
            count[k]++; sumR[k] += r.toLong(); sumG[k] += g.toLong(); sumB[k] += b.toLong()
        }
        val used = (0 until 32768).filter { count[it] > 0 }.toIntArray()
        val pr: IntArray; val pg: IntArray; val pb: IntArray
        val palette = IntArray(256)
        lookup.fill(-1)
        if (used.size <= 256) {
            val n = used.size
            pr = IntArray(n); pg = IntArray(n); pb = IntArray(n)
            for (i in 0 until n) {
                val k = used[i]; val cnt = count[k]
                pr[i] = (sumR[k] / cnt).toInt(); pg[i] = (sumG[k] / cnt).toInt(); pb[i] = (sumB[k] / cnt).toInt()
                lookup[k] = i
            }
        } else {
            // median cut trên các ô màu: chia hộp có nhiều điểm ảnh nhất theo cạnh dài nhất
            val boxes = ArrayList<IntArray>()
            boxes.add(used)
            while (boxes.size < 256) {
                var bi = -1; var bw = -1L
                for (i in boxes.indices) {
                    val bx = boxes[i]
                    if (bx.size < 2) continue
                    var w = 0L; for (k in bx) w += count[k]
                    if (w > bw) { bw = w; bi = i }
                }
                if (bi < 0) break
                val bx = boxes[bi]
                var r0 = 31; var r1 = 0; var g0 = 31; var g1 = 0; var b0 = 31; var b1 = 0
                for (k in bx) {
                    val r = k shr 10; val g = (k shr 5) and 31; val b = k and 31
                    if (r < r0) r0 = r; if (r > r1) r1 = r; if (g < g0) g0 = g; if (g > g1) g1 = g; if (b < b0) b0 = b; if (b > b1) b1 = b
                }
                val shift = if (r1 - r0 >= g1 - g0 && r1 - r0 >= b1 - b0) 10 else if (g1 - g0 >= b1 - b0) 5 else 0
                val sorted = bx.sortedBy { (it shr shift) and 31 }.toIntArray()
                var half = 0L; for (k in sorted) half += count[k]; half /= 2
                var acc = 0L; var cut = 1
                for (i in 0 until sorted.size - 1) { acc += count[sorted[i]]; if (acc >= half) { cut = i + 1; break } }
                boxes[bi] = sorted.copyOfRange(0, cut)
                boxes.add(sorted.copyOfRange(cut, sorted.size))
            }
            val n = boxes.size
            pr = IntArray(n); pg = IntArray(n); pb = IntArray(n)
            for (i in 0 until n) {
                var sr = 0L; var sg = 0L; var sb = 0L; var cnt = 0L
                for (k in boxes[i]) { sr += sumR[k]; sg += sumG[k]; sb += sumB[k]; cnt += count[k] }
                pr[i] = (sr / cnt).toInt(); pg[i] = (sg / cnt).toInt(); pb[i] = (sb / cnt).toInt()
            }
        }
        val n = pr.size
        for (i in 0 until n) palette[i] = (pr[i] shl 16) or (pg[i] shl 8) or pb[i]

        val idx = ByteArray(px.size)
        for (j in px.indices) {
            val c = px[j]
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            val k = ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
            var p = lookup[k]
            if (p < 0) {
                var best = 0; var bd = Int.MAX_VALUE
                for (i in 0 until n) {
                    val dr = pr[i] - r; val dg = pg[i] - g; val db = pb[i] - b
                    val d = dr * dr * 3 + dg * dg * 4 + db * db * 2
                    if (d < bd) { bd = d; best = i }
                }
                p = best; lookup[k] = p
            }
            idx[j] = p.toByte()
        }
        return palette to idx
    }

    // ---------------- nén LZW (theo cách của bộ mã GIF kinh điển) ----------------
    private val codeOf = IntArray(4096 * 256)
    private val stamp = IntArray(4096 * 256)
    private var gen = 0

    private fun lzw(indices: ByteArray) {
        val minCode = 8
        out.write(minCode)
        val clear = 1 shl minCode
        val eoi = clear + 1
        var nBits = minCode + 1
        var maxCode = (1 shl nBits) - 1
        var free = clear + 2
        var clearFlag = false
        val block = ByteArray(255)
        var blockLen = 0
        var acc = 0; var accBits = 0

        fun flushBlock() {
            if (blockLen > 0) { out.write(blockLen); out.write(block, 0, blockLen); blockLen = 0 }
        }
        fun byteOut(b: Int) { block[blockLen++] = b.toByte(); if (blockLen == 255) flushBlock() }
        fun output(code: Int) {
            acc = acc or (code shl accBits); accBits += nBits
            while (accBits >= 8) { byteOut(acc and 0xFF); acc = acc ushr 8; accBits -= 8 }
            if (free > maxCode || clearFlag) {
                if (clearFlag) { nBits = minCode + 1; maxCode = (1 shl nBits) - 1; clearFlag = false }
                else { nBits++; maxCode = if (nBits == 12) 4096 else (1 shl nBits) - 1 }
            }
        }

        gen++
        output(clear)
        var prefix = indices[0].toInt() and 0xFF
        for (i in 1 until indices.size) {
            val k = indices[i].toInt() and 0xFF
            val key = (prefix shl 8) or k
            if (stamp[key] == gen) { prefix = codeOf[key]; continue }
            output(prefix)
            if (free < 4096) {
                codeOf[key] = free++; stamp[key] = gen
            } else {
                gen++; free = clear + 2; clearFlag = true
                output(clear)
            }
            prefix = k
        }
        output(prefix)
        output(eoi)
        if (accBits > 0) byteOut(acc and 0xFF)
        flushBlock()
        out.write(0) // hết dữ liệu khung
    }
}
