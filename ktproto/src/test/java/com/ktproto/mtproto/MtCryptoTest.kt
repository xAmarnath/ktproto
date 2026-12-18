package com.ktproto.mtproto

import com.ktproto.crypto.AesIge
import com.ktproto.crypto.Sha256
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class MtCryptoTest {
    // Client encrypts (x=0), the "server" here uses x=0 to derive the same keys and echoes back
    // pre-encrypted with x=8, then client decrypts (x=8). This mirrors the real protocol direction.
    @Test fun roundtripThroughSimulatedServer() {
        val key = AuthKey(ByteArray(256) { (it * 17 + 3).toByte() })
        val plain = ByteArray(96) { (it xor 0x5a).toByte() }
        val enc = MtCrypto.encrypt(key, plain)
        val serverPlain = serverSideDecrypt(key, enc)
        assertArrayEquals(plain, serverPlain.copyOfRange(0, plain.size))
        val reply = serverSideEncrypt(key, serverPlain.copyOfRange(0, plain.size))
        val clientGot = MtCrypto.decrypt(key, reply)
        assertArrayEquals(plain, clientGot.copyOfRange(0, plain.size))
    }

    @Test fun authKeyIdIsStableAcrossInstances() {
        val bytes = ByteArray(256) { it.toByte() }
        val a = AuthKey(bytes.copyOf()); val b = AuthKey(bytes.copyOf())
        assertEquals(a.id, b.id)
    }

    private fun serverSideDecrypt(key: AuthKey, frame: ByteArray): ByteArray {
        val payload = frame.copyOfRange(24, frame.size)
        val msgKey = frame.copyOfRange(8, 24)
        val (aesKey, aesIv) = derive(key.key, msgKey, xOfClient = 0)
        val dec = AesIge.decrypt(payload, aesKey, aesIv)
        return dec
    }
    private fun serverSideEncrypt(key: AuthKey, plaintext: ByteArray): ByteArray {
        val pad = (16 - (plaintext.size % 16)) and 15
        val minPad = if (pad < 12) pad + 16 else pad
        val data = ByteArray(plaintext.size + minPad)
        System.arraycopy(plaintext, 0, data, 0, plaintext.size)
        val large = Sha256.of(key.key.copyOfRange(88 + 8, 88 + 8 + 32), data)
        val msgKey = large.copyOfRange(8, 8 + 16)
        val (aesKey, aesIv) = derive(key.key, msgKey, xOfClient = 8)
        val enc = AesIge.encrypt(data, aesKey, aesIv)
        val out = ByteArray(8 + 16 + enc.size)
        for (i in 0 until 8) out[i] = ((key.id ushr (i * 8)) and 0xff).toByte()
        System.arraycopy(msgKey, 0, out, 8, 16)
        System.arraycopy(enc, 0, out, 24, enc.size)
        return out
    }
    private fun derive(authKey: ByteArray, msgKey: ByteArray, xOfClient: Int): Pair<ByteArray, ByteArray> {
        val x = xOfClient
        val a = Sha256.of(msgKey, authKey.copyOfRange(x, x + 36))
        val b = Sha256.of(authKey.copyOfRange(40 + x, 40 + x + 36), msgKey)
        val aesKey = ByteArray(32)
        System.arraycopy(a, 0, aesKey, 0, 8); System.arraycopy(b, 8, aesKey, 8, 16); System.arraycopy(a, 24, aesKey, 24, 8)
        val aesIv = ByteArray(32)
        System.arraycopy(b, 0, aesIv, 0, 8); System.arraycopy(a, 8, aesIv, 8, 16); System.arraycopy(b, 24, aesIv, 24, 8)
        return aesKey to aesIv
    }
}
