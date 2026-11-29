package org.olcbox.app.ui.auth

import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

/** SHA-256 in plain Kotlin (PKCE needs it in common code; every platform's own API differs). */
internal object Sha256 {
    private val primes: List<Int> = buildList {
        var c = 2
        while (size < 64) {
            if (none { c % it == 0 }) add(c)
            c++
        }
    }
    private fun frac32(x: Double): Int = ((x - floor(x)) * 4294967296.0).toLong().toInt()
    private val k = IntArray(64) { frac32(primes[it].toDouble().pow(1.0 / 3.0)) }
    private val h0 = IntArray(8) { frac32(sqrt(primes[it].toDouble())) }

    fun digest(data: ByteArray): ByteArray {
        val bitLen = data.size.toLong() * 8
        var padded = data + 0x80.toByte()
        while (padded.size % 64 != 56) padded += 0.toByte()
        padded += ByteArray(8) { ((bitLen ushr (56 - 8 * it)) and 0xff).toByte() }
        val h = h0.copyOf()
        val w = IntArray(64)
        for (block in padded.indices step 64) {
            for (j in 0 until 16) {
                val o = block + 4 * j
                w[j] = ((padded[o].toInt() and 0xff) shl 24) or ((padded[o + 1].toInt() and 0xff) shl 16) or
                    ((padded[o + 2].toInt() and 0xff) shl 8) or (padded[o + 3].toInt() and 0xff)
            }
            for (j in 16 until 64) {
                val s0 = w[j - 15].rotateRight(7) xor w[j - 15].rotateRight(18) xor (w[j - 15] ushr 3)
                val s1 = w[j - 2].rotateRight(17) xor w[j - 2].rotateRight(19) xor (w[j - 2] ushr 10)
                w[j] = w[j - 16] + s0 + w[j - 7] + s1
            }
            var a = h[0]; var b = h[1]; var c = h[2]; var d = h[3]
            var e = h[4]; var f = h[5]; var g = h[6]; var hh = h[7]
            for (j in 0 until 64) {
                val s1 = e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)
                val ch = (e and f) xor (e.inv() and g)
                val t1 = hh + s1 + ch + k[j] + w[j]
                val s0 = a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)
                val maj = (a and b) xor (a and c) xor (b and c)
                val t2 = s0 + maj
                hh = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2
            }
            h[0] += a; h[1] += b; h[2] += c; h[3] += d; h[4] += e; h[5] += f; h[6] += g; h[7] += hh
        }
        return ByteArray(32) { ((h[it / 4] ushr (24 - 8 * (it % 4))) and 0xff).toByte() }
    }
}
