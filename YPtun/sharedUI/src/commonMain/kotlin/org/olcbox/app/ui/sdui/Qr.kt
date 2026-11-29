package org.olcbox.app.ui.sdui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * QR code generator (byte mode, error correction M, versions 1-10 = up to 213 bytes, mask 0). Written for the eSIM
 * activation string (LPA:1$...): the code is drawn on the device, so the activation code never goes to a QR web service.
 * Checked against a real decoder for every version 1..10.
 */
internal object Qr {
    private val DATA = intArrayOf(0, 16, 28, 44, 64, 86, 108, 124, 154, 182, 216)
    private val BLOCKS = intArrayOf(0, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5)
    private val ECC = intArrayOf(0, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26)
    private val ALIGN = arrayOf(
        intArrayOf(), intArrayOf(), intArrayOf(6, 18), intArrayOf(6, 22), intArrayOf(6, 26), intArrayOf(6, 30),
        intArrayOf(6, 34), intArrayOf(6, 22, 38), intArrayOf(6, 24, 42), intArrayOf(6, 26, 46), intArrayOf(6, 28, 50),
    )
    private val EXP = IntArray(512)
    private val LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            EXP[i] = x
            LOG[x] = i
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) EXP[i] = EXP[i - 255]
    }

    private fun gmul(a: Int, b: Int): Int = if (a == 0 || b == 0) 0 else EXP[LOG[a] + LOG[b]]

    private fun rsGen(n: Int): IntArray {
        var g = intArrayOf(1)
        for (i in 0 until n) {
            val ng = IntArray(g.size + 1)
            for (j in g.indices) {
                ng[j] = ng[j] xor g[j]
                ng[j + 1] = ng[j + 1] xor gmul(g[j], EXP[i])
            }
            g = ng
        }
        return g
    }

    private fun rsEcc(data: IntArray, n: Int): IntArray {
        val g = rsGen(n)
        val res = IntArray(n)
        for (b in data) {
            val f = b xor res[0]
            for (i in 0 until n - 1) res[i] = res[i + 1]
            res[n - 1] = 0
            for (i in 0 until n) res[i] = res[i] xor gmul(g[i + 1], f)
        }
        return res
    }

    /** Dark modules of the code (row, column), or null when the text is too long (> 213 bytes). */
    fun encode(text: String): Array<BooleanArray>? {
        val data = text.encodeToByteArray()
        var v = 0
        for (cand in 1..10) {
            val cc = if (cand <= 9) 8 else 16
            if (4 + cc + 8 * data.size <= DATA[cand] * 8) { v = cand; break }
        }
        if (v == 0) return null
        val cc = if (v <= 9) 8 else 16
        val bits = ArrayList<Int>()
        fun put(value: Int, n: Int) { for (i in n - 1 downTo 0) bits.add((value shr i) and 1) }
        put(4, 4)
        put(data.size, cc)
        for (b in data) put(b.toInt() and 0xFF, 8)
        val cap = DATA[v] * 8
        put(0, minOf(4, cap - bits.size))
        while (bits.size % 8 != 0) bits.add(0)
        val cw = ArrayList<Int>()
        for (i in bits.indices step 8) {
            var byte = 0
            for (k in 0 until 8) byte = (byte shl 1) or bits[i + k]
            cw.add(byte)
        }
        var pi = 0
        while (cw.size < DATA[v]) { cw.add(if (pi % 2 == 0) 0xEC else 0x11); pi++ }

        val nb = BLOCKS[v]
        val ne = ECC[v]
        val total = DATA[v]
        val short = nb - total % nb
        val slen = total / nb
        val dataBlocks = ArrayList<IntArray>()
        val eccBlocks = ArrayList<IntArray>()
        var k = 0
        for (b in 0 until nb) {
            val l = slen + (if (b < short) 0 else 1)
            val d = IntArray(l) { cw[k + it] }
            k += l
            dataBlocks.add(d)
            eccBlocks.add(rsEcc(d, ne))
        }
        val out = ArrayList<Int>()
        for (i in 0..slen) for (d in dataBlocks) if (i < d.size) out.add(d[i])
        for (i in 0 until ne) for (e in eccBlocks) out.add(e[i])

        val size = 17 + 4 * v
        val m = Array(size) { arrayOfNulls<Boolean>(size) }
        fun setf(x: Int, y: Int, value: Boolean) { if (x in 0 until size && y in 0 until size) m[y][x] = value }
        fun finder(cx: Int, cy: Int) {
            for (dy in -4..4) for (dx in -4..4) {
                val d = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                setf(cx + dx, cy + dy, d != 2 && d != 4)
            }
        }
        finder(3, 3); finder(size - 4, 3); finder(3, size - 4)
        for (i in 0 until size) {
            if (m[6][i] == null) m[6][i] = i % 2 == 0
            if (m[i][6] == null) m[i][6] = i % 2 == 0
        }
        val pos = ALIGN[v]
        for ((i, cy) in pos.withIndex()) for ((j, cx) in pos.withIndex()) {
            if ((i == 0 && j == 0) || (i == 0 && j == pos.size - 1) || (i == pos.size - 1 && j == 0)) continue
            for (dy in -2..2) for (dx in -2..2) setf(cx + dx, cy + dy, maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1)
        }
        val res = Array(size) { BooleanArray(size) }
        for (i in 0 until 9) { res[i][8] = true; res[8][i] = true }
        for (i in 0 until 8) { res[8][size - 1 - i] = true; res[size - 1 - i][8] = true }
        if (v >= 7) for (i in 0 until 6) for (j in 0 until 3) { res[i][size - 11 + j] = true; res[size - 11 + j][i] = true }
        setf(8, size - 8, true)
        val isFn = Array(size) { y -> BooleanArray(size) { x -> m[y][x] != null || res[y][x] } }

        val bitsOut = ArrayList<Boolean>()
        for (b in out) for (i in 0 until 8) bitsOut.add(((b shr (7 - i)) and 1) == 1)
        var idx = 0
        var x = size - 1
        var up = true
        while (x > 0) {
            if (x == 6) x -= 1
            val ys = if (up) (size - 1 downTo 0) else (0 until size)
            for (y in ys) for (xx in intArrayOf(x, x - 1)) {
                if (!isFn[y][xx]) {
                    val bit = if (idx < bitsOut.size) bitsOut[idx] else false
                    idx++
                    m[y][xx] = bit != ((xx + y) % 2 == 0)      // mask 0
                }
            }
            up = !up
            x -= 2
        }
        // format information: error correction M, mask 0
        val fmt = 0x5412
        fun fbit(i: Int) = ((fmt shr i) and 1) == 1
        for (i in 0 until 6) m[i][8] = fbit(i)
        m[7][8] = fbit(6); m[8][8] = fbit(7); m[8][7] = fbit(8)
        for (i in 9 until 15) m[8][14 - i] = fbit(i)
        for (i in 0 until 8) m[8][size - 1 - i] = fbit(i)
        for (i in 8 until 15) m[size - 15 + i][8] = fbit(i)
        m[size - 8][8] = true
        if (v >= 7) {
            var r = v
            for (i in 0 until 12) r = (r shl 1) xor ((r shr 11) * 0x1F25)
            val vi = (v shl 12) or r
            for (i in 0 until 18) {
                val b = ((vi shr i) and 1) == 1
                val a = size - 11 + i % 3
                val c = i / 3
                m[c][a] = b
                m[a][c] = b
            }
        }
        return Array(size) { y -> BooleanArray(size) { x -> m[y][x] == true } }
    }
}

/** The code on a white tile with the 4-module quiet zone every scanner needs. */
@Composable
internal fun QrCodeView(text: String, sizeDp: Int, modifier: Modifier = Modifier) {
    val matrix = remember(text) { Qr.encode(text) } ?: return
    val n = matrix.size
    androidx.compose.foundation.Canvas(modifier.size(sizeDp.dp).background(Color.White)) {
        val cell = size.minDimension / (n + 8)
        for (y in 0 until n) for (x in 0 until n) {
            if (matrix[y][x]) drawRect(Color.Black, Offset((x + 4) * cell, (y + 4) * cell), Size(cell + 0.6f, cell + 0.6f))
        }
    }
}
