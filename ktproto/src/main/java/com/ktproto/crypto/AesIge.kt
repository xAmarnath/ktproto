package com.ktproto.crypto

import com.ktproto.util.xor
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

// AES-IGE (Infinite Garble Extension) built over AES-256 in ECB. Block size 16 bytes.
// IV is 32 bytes: prev_ciphertext(16) || prev_plaintext(16).
internal object AesIge {

    private fun cipher(mode: Int, key: ByteArray): Cipher {
        require(key.size == 32) { "AES-IGE requires 32-byte key" }
        val c = Cipher.getInstance("AES/ECB/NoPadding")
        c.init(mode, SecretKeySpec(key, "AES"))
        return c
    }

    fun encrypt(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        require(data.size % 16 == 0) { "AES-IGE input must be 16-byte aligned" }
        require(iv.size == 32)
        val c = cipher(Cipher.ENCRYPT_MODE, key)
        var x = iv.copyOfRange(0, 16) // prev cipher block
        var y = iv.copyOfRange(16, 32) // prev plain block
        val out = ByteArray(data.size)
        var i = 0
        while (i < data.size) {
            val block = data.copyOfRange(i, i + 16)
            val xored = block.xor(x)
            val enc = c.doFinal(xored)
            val cipherBlock = enc.xor(y)
            System.arraycopy(cipherBlock, 0, out, i, 16)
            x = cipherBlock
            y = block
            i += 16
        }
        return out
    }

    fun decrypt(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        require(data.size % 16 == 0) { "AES-IGE input must be 16-byte aligned" }
        require(iv.size == 32)
        val c = cipher(Cipher.DECRYPT_MODE, key)
        var x = iv.copyOfRange(0, 16)
        var y = iv.copyOfRange(16, 32)
        val out = ByteArray(data.size)
        var i = 0
        while (i < data.size) {
            val block = data.copyOfRange(i, i + 16)
            val xored = block.xor(y)
            val dec = c.doFinal(xored)
            val plainBlock = dec.xor(x)
            System.arraycopy(plainBlock, 0, out, i, 16)
            x = block
            y = plainBlock
            i += 16
        }
        return out
    }
}

internal object Sha1 {
    fun of(vararg parts: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-1")
        for (p in parts) md.update(p)
        return md.digest()
    }
}

internal object Sha256 {
    fun of(vararg parts: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        for (p in parts) md.update(p)
        return md.digest()
    }
}
