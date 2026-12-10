package vn.zeeboard.sticker

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.random.Random

class GifEncoderTest {

    /** Bộ giải mã GIF tối giản để kiểm tra: trả về danh sách khung (màu RGB). */
    private fun decode(data: ByteArray): Triple<Int, Int, List<IntArray>> {
        var p = 0
        fun u8() = data[p++].toInt() and 0xFF
        fun u16() = u8() or (u8() shl 8)
        assertEquals("GIF89a", String(data, 0, 6, Charsets.US_ASCII)); p = 6
        val w = u16(); val h = u16(); val flags = u8(); u8(); u8()
        assertEquals(0, flags and 0x80)
        val frames = ArrayList<IntArray>()
        while (true) {
            when (u8()) {
                0x21 -> { u8(); while (true) { val n = u8(); if (n == 0) break; p += n } }
                0x2C -> {
                    u16(); u16(); val fw = u16(); val fh = u16(); val f = u8()
                    val size = 1 shl ((f and 7) + 1)
                    val pal = IntArray(size) { (u8() shl 16) or (u8() shl 8) or u8() }
                    val minCode = u8()
                    val bytes = ByteArrayOutputStream()
                    while (true) { val n = u8(); if (n == 0) break; bytes.write(data, p, n); p += n }
                    val idx = lzwDecode(bytes.toByteArray(), minCode, fw * fh)
                    frames.add(IntArray(fw * fh) { pal[idx[it]] })
                }
                0x3B -> return Triple(w, h, frames)
                else -> error("bad block")
            }
        }
    }

    private fun lzwDecode(src: ByteArray, minCode: Int, count: Int): IntArray {
        val clear = 1 shl minCode; val eoi = clear + 1
        val prefix = IntArray(4096); val suffix = IntArray(4096); val first = IntArray(4096)
        for (i in 0 until clear) { suffix[i] = i; first[i] = i; prefix[i] = -1 }
        var size = minCode + 1; var next = clear + 2; var old = -1
        val out = IntArray(count); var o = 0
        var acc = 0L; var bits = 0; var p = 0
        val stack = IntArray(4097)
        fun emit(code: Int) {
            var c = code; var sp = 0
            while (c >= 0) { stack[sp++] = suffix[c]; c = prefix[c] }
            while (sp > 0 && o < count) out[o++] = stack[--sp]
        }
        while (true) {
            while (bits < size && p < src.size) { acc = acc or ((src[p++].toLong() and 0xFF) shl bits); bits += 8 }
            if (bits < size) break
            val code = (acc and ((1L shl size) - 1)).toInt(); acc = acc ushr size; bits -= size
            if (code == clear) { size = minCode + 1; next = clear + 2; old = -1; continue }
            if (code == eoi) break
            if (old < 0) { emit(code); old = code; continue }
            if (code < next) {
                emit(code)
                if (next < 4096) { prefix[next] = old; suffix[next] = first[code]; first[next] = first[old]; next++ }
            } else {
                if (next < 4096) { prefix[next] = old; suffix[next] = first[old]; first[next] = first[old]; next++ }
                emit(code)
            }
            if (next == (1 shl size) && size < 12) size++
            old = code
        }
        assertEquals(count, o)
        return out
    }

    @Test fun roundTripExactColors() {
        val w = 200; val h = 150
        val rnd = Random(7)
        // 200 màu khác nhau, mỗi màu nằm riêng một ô 5 bit -> giải mã phải ra đúng màu
        val colors = IntArray(200) { i -> ((i % 32) * 8 shl 16) or (((i / 32) * 8 + 40) shl 8) or ((i * 37 % 32) * 8) }
        val f1 = IntArray(w * h) { 0xFF000000.toInt() or colors[rnd.nextInt(200)] }
        val f2 = IntArray(w * h) { i -> 0xFF000000.toInt() or colors[(i / 7) % 200] }
        val bos = ByteArrayOutputStream()
        val enc = GifEncoder(bos, w, h)
        enc.addFrame(f1, 10); enc.addFrame(f2, 10); enc.finish()
        val (dw, dh, frames) = decode(bos.toByteArray())
        assertEquals(w, dw); assertEquals(h, dh); assertEquals(2, frames.size)
        assertArrayEquals(IntArray(w * h) { f1[it] and 0xFFFFFF }, frames[0])
        assertArrayEquals(IntArray(w * h) { f2[it] and 0xFFFFFF }, frames[1])
    }

    @Test fun manyColorsStayClose() {
        val w = 64; val h = 64
        val px = IntArray(w * h) { i -> 0xFF000000.toInt() or ((i % 64) * 4 shl 16) or ((i / 64) * 4 shl 8) or 128 }
        val bos = ByteArrayOutputStream()
        GifEncoder(bos, w, h).apply { addFrame(px, 5); finish() }
        val got = decode(bos.toByteArray()).third[0]
        for (i in px.indices) {
            val a = px[i]; val b = got[i]
            val d = maxOf(Math.abs(((a shr 16) and 255) - ((b shr 16) and 255)), Math.abs(((a shr 8) and 255) - ((b shr 8) and 255)))
            assert(d <= 40) { "pixel $i lệch $d" }
        }
    }
}
