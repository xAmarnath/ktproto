package com.ktproto.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.math.BigInteger

class PqFactorTest {
    @Test fun factorsSmallSemiprime() {
        val pq = BigInteger.valueOf(15L)
        val res = PqFactor.factorize(pq)
        assertNotNull(res)
        val (p, q) = res!!
        assertEquals(pq, p.multiply(q))
        assert(p <= q)
    }

    @Test fun factorsTypicalTelegramPq() {
        val pq = BigInteger("17ED48941A08F981", 16)
        val res = PqFactor.factorize(pq)
        assertNotNull(res)
        val (p, q) = res!!
        assertEquals(pq, p.multiply(q))
        assert(p.bitLength() > 8)
        assert(q.bitLength() > 8)
    }

    @Test fun factorsUint64() {
        val pq = BigInteger.valueOf(1234567891L * 987654323L)
        val res = PqFactor.factorize(pq)
        assertNotNull(res)
        val (p, q) = res!!
        assertEquals(pq, p.multiply(q))
    }
}
