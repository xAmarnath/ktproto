package com.ktproto.crypto

import org.junit.Assert.assertEquals
import org.junit.Test

class AesIgeVectorTest {
    @Test fun matchesGogramCiphertext() {
        val key = ByteArray(32) { it.toByte() }
        val iv = ByteArray(32) { (it + 32).toByte() }
        val plain = ByteArray(48) { (it * 3).toByte() }
        val expected = "b2cdb56ec94b728c67835ede49a247ecc19e958acb8078099165f157db4895fc5e7ce4867d8359ffda113debc2a47451"
        val got = AesIge.encrypt(plain, key, iv).joinToString("") { "%02x".format(it) }
        assertEquals(expected, got)
    }
}
