package com.ktproto.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AesIgeTest {
    @Test fun encryptDecryptRoundtrip() {
        val key = ByteArray(32) { (it * 7 + 3).toByte() }
        val iv = ByteArray(32) { (it * 11 + 5).toByte() }
        val plain = ByteArray(16 * 20) { (it * 13).toByte() }
        val enc = AesIge.encrypt(plain, key, iv)
        val dec = AesIge.decrypt(enc, key, iv)
        assertArrayEquals(plain, dec)
    }

    @Test fun ciphertextChangesWithKey() {
        val iv = ByteArray(32)
        val plain = ByteArray(64) { it.toByte() }
        val e1 = AesIge.encrypt(plain, ByteArray(32) { 1 }, iv)
        val e2 = AesIge.encrypt(plain, ByteArray(32) { 2 }, iv)
        assertTrue(!e1.contentEquals(e2))
    }
}
