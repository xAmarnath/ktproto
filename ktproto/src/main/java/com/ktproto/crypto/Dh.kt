package com.ktproto.crypto

import java.math.BigInteger
import java.security.SecureRandom

internal object Dh {
    private val rng = SecureRandom()

    fun validateParams(g: Int, gA: BigInteger, dhPrime: BigInteger) {
        require(dhPrime.bitLength() == 2048) { "dh_prime not 2048 bits" }
        require(dhPrime.isProbablePrime(20)) { "dh_prime not prime" }
        require(g in 2..7) { "g out of range" }
        val two = BigInteger.TWO
        val upper = dhPrime.subtract(two)
        require(gA >= two && gA <= upper) { "g_a out of [2, dh_prime-2]" }
        val lowerSafe = BigInteger.ONE.shiftLeft(1984)
        val upperSafe = dhPrime.subtract(lowerSafe)
        require(gA >= lowerSafe && gA <= upperSafe) { "g_a outside recommended range" }
    }

    fun validateGb(gB: BigInteger, dhPrime: BigInteger) {
        val two = BigInteger.TWO
        val upper = dhPrime.subtract(two)
        require(gB >= two && gB <= upper) { "g_b out of range" }
    }

    fun makeGabGb(g: Int, gA: BigInteger, dhPrime: BigInteger): Triple<BigInteger, BigInteger, BigInteger> {
        val bytes = ByteArray(256).also { rng.nextBytes(it) }
        val b = BigInteger(1, bytes).mod(BigInteger.ONE.shiftLeft(2048))
        val gB = BigInteger.valueOf(g.toLong()).modPow(b, dhPrime)
        val gAb = gA.modPow(b, dhPrime)
        return Triple(b, gB, gAb)
    }
}
