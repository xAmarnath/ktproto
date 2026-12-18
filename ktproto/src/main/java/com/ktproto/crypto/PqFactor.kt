package com.ktproto.crypto

import java.math.BigInteger

internal object PqFactor {

    fun factorize(pq: BigInteger): Pair<BigInteger, BigInteger>? {
        if (pq.bitLength() <= 62) {
            val n = pq.toLong()
            val (p, q) = factorizeU64(n) ?: return null
            val pp = BigInteger.valueOf(p); val qq = BigInteger.valueOf(q)
            return if (pp <= qq) pp to qq else qq to pp
        }
        val (p, q) = splitPQ(pq)
        return if (p <= q) p to q else q to p
    }

    private fun factorizeU64(n0: Long): Pair<Long, Long>? {
        if (n0 % 2L == 0L) return 2L to n0 / 2L
        if (n0 < 3L) return 1L to n0
        val n = n0
        for (c in 1L until 32L) {
            var y = 2L
            val m = 128L
            var g = 1L
            var r = 1L
            var q = 1L
            var iter = 0
            val maxIter = 1_000_000
            while (g == 1L && iter < maxIter) {
                val x = y
                var i = 0L
                while (i < r) { y = fStep(y, c, n); i++ }
                var k = 0L
                while (k < r && g == 1L && iter < maxIter) {
                    var ys = y
                    val limit = minOf(r - k, m)
                    var j = 0L
                    while (j < limit) {
                        y = fStep(y, c, n)
                        val diff = if (x > y) x - y else y - x
                        if (diff == 0L) break
                        q = mulmod(q, diff, n)
                        iter++
                        if (iter >= maxIter) break
                        j++
                    }
                    g = if (q != 0L) gcd(q, n) else {
                        val diff = if (x > ys) x - ys else ys - x
                        gcd(diff, n)
                    }
                    k += limit
                }
                r = r shl 1
            }
            if (g == n || g == 1L) continue
            val p = g
            val qq = n / g
            return if (p < qq) p to qq else qq to p
        }
        return null
    }

    private fun fStep(x0: Long, c: Long, n: Long): Long {
        var x = mulmod(x0, x0, n) + c
        if (x >= n || x < 0) x -= n
        return x
    }

    private fun mulmod(a: Long, b: Long, m: Long): Long {
        val big = (BigInteger.valueOf(a).multiply(BigInteger.valueOf(b))).mod(BigInteger.valueOf(m))
        return big.toLong()
    }

    private fun gcd(a0: Long, b0: Long): Long {
        var a = a0; var b = b0
        while (b != 0L) { val t = a % b; a = b; b = t }
        return a
    }

    private fun splitPQ(pq: BigInteger): Pair<BigInteger, BigInteger> {
        var x = BigInteger.TWO
        var y = BigInteger.TWO
        var d = BigInteger.ONE
        while (d == BigInteger.ONE) {
            x = f(x, pq)
            y = f(f(y, pq), pq)
            var t = x.subtract(y).abs()
            d = t.gcd(pq)
        }
        val p = d
        val q = pq.divide(d)
        return if (p <= q) p to q else q to p
    }

    private fun f(x: BigInteger, n: BigInteger): BigInteger = x.multiply(x).add(BigInteger.ONE).mod(n)
}
