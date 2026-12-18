package com.ktproto.mtproto

import com.ktproto.crypto.AesIge
import com.ktproto.crypto.Sha256
import com.ktproto.util.putLeLong
import com.ktproto.util.toLeBytes
import java.security.SecureRandom

internal object MtCrypto {
    private val rng = SecureRandom()

    fun encrypt(authKey: AuthKey, plaintext: ByteArray): ByteArray {
        val pad = 16 + ((16 - (plaintext.size % 16)) and 15)
        val data = ByteArray(plaintext.size + pad)
        System.arraycopy(plaintext, 0, data, 0, plaintext.size)
        val padBytes = ByteArray(pad).also { rng.nextBytes(it) }
        System.arraycopy(padBytes, 0, data, plaintext.size, pad)

        val msgKey = messageKey(authKey.key, data, decode = false)
        val (aesKey, aesIv) = aesKeysV2(msgKey, authKey.key, decode = false)
        val encrypted = AesIge.encrypt(data, aesKey, aesIv)

        val out = ByteArray(8 + 16 + encrypted.size)
        putLeLong(out, 0, authKey.id)
        System.arraycopy(msgKey, 0, out, 8, 16)
        System.arraycopy(encrypted, 0, out, 24, encrypted.size)
        return out
    }

    fun decrypt(authKey: AuthKey, frame: ByteArray): ByteArray {
        require(frame.size >= 24) { "encrypted frame too short: ${frame.size}" }
        val recvKeyId = run {
            var v = 0L
            for (i in 0 until 8) v = v or ((frame[i].toLong() and 0xff) shl (i * 8))
            v
        }
        require(recvKeyId == authKey.id) { "auth key id mismatch: expected ${authKey.id}, got $recvKeyId" }
        val msgKey = frame.copyOfRange(8, 24)
        val payload = frame.copyOfRange(24, frame.size)
        val (aesKey, aesIv) = aesKeysV2(msgKey, authKey.key, decode = true)
        val decrypted = AesIge.decrypt(payload, aesKey, aesIv)
        val expected = messageKey(authKey.key, decrypted, decode = true)
        require(expected.contentEquals(msgKey)) { "msg_key mismatch" }
        return decrypted
    }

    private fun messageKey(authKey: ByteArray, msg: ByteArray, decode: Boolean): ByteArray {
        val x = if (decode) 8 else 0
        val substr = authKey.copyOfRange(88 + x, 88 + x + 32)
        val large = Sha256.of(substr, msg)
        return large.copyOfRange(8, 8 + 16)
    }

    private fun aesKeysV2(msgKey: ByteArray, authKey: ByteArray, decode: Boolean): Pair<ByteArray, ByteArray> {
        val x = if (decode) 8 else 0
        val a = Sha256.of(msgKey, authKey.copyOfRange(x, x + 36))
        val b = Sha256.of(authKey.copyOfRange(40 + x, 40 + x + 36), msgKey)
        val aesKey = ByteArray(32)
        System.arraycopy(a, 0, aesKey, 0, 8)
        System.arraycopy(b, 8, aesKey, 8, 16)
        System.arraycopy(a, 24, aesKey, 24, 8)
        val aesIv = ByteArray(32)
        System.arraycopy(b, 0, aesIv, 0, 8)
        System.arraycopy(a, 8, aesIv, 8, 16)
        System.arraycopy(b, 24, aesIv, 24, 8)
        return aesKey to aesIv
    }
}
