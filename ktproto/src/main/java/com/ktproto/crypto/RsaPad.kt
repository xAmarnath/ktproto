package com.ktproto.crypto

import java.math.BigInteger
import java.security.SecureRandom

internal object RsaPad {
    private val rng = SecureRandom()

    fun encrypt(data: ByteArray, key: TelegramRsa.Key): ByteArray {
        require(data.size <= 144) { "RSA_PAD data too long: ${data.size}" }

        val dataWithPadding = ByteArray(192)
        System.arraycopy(data, 0, dataWithPadding, 0, data.size)
        if (data.size < 192) {
            val extra = ByteArray(192 - data.size); rng.nextBytes(extra)
            System.arraycopy(extra, 0, dataWithPadding, data.size, extra.size)
        }

        val dataPadReversed = ByteArray(192)
        for (i in 0 until 192) dataPadReversed[192 - 1 - i] = dataWithPadding[i]

        repeat(20) {
            val tempKey = ByteArray(32).also { rng.nextBytes(it) }

            val hash = Sha256.of(tempKey, dataWithPadding)
            val dataWithHash = ByteArray(224)
            System.arraycopy(dataPadReversed, 0, dataWithHash, 0, 192)
            System.arraycopy(hash, 0, dataWithHash, 192, 32)

            val iv = ByteArray(32)
            val aesEncrypted = AesIge.encrypt(dataWithHash, tempKey, iv)

            val aesHash = Sha256.of(aesEncrypted)
            val tempKeyXor = ByteArray(32)
            for (i in 0 until 32) tempKeyXor[i] = (tempKey[i].toInt() xor aesHash[i].toInt()).toByte()

            val keyAesEncrypted = ByteArray(256)
            System.arraycopy(tempKeyXor, 0, keyAesEncrypted, 0, 32)
            System.arraycopy(aesEncrypted, 0, keyAesEncrypted, 32, 224)

            val z = BigInteger(1, keyAesEncrypted)
            if (z >= key.n) return@repeat

            val c = z.modPow(key.e, key.n)
            val cBytes = c.toByteArray().let {
                if (it.isNotEmpty() && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it
            }
            val res = ByteArray(256)
            System.arraycopy(cBytes, 0, res, 256 - cBytes.size, cBytes.size)
            return res
        }
        error("RSA_PAD: exhausted retries")
    }
}
