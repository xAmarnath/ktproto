package com.ktproto.mtproto

import com.ktproto.crypto.AesIge
import com.ktproto.crypto.Dh
import com.ktproto.crypto.PqFactor
import com.ktproto.crypto.Sha1
import com.ktproto.crypto.TelegramRsa
import com.ktproto.net.Transport
import com.ktproto.tl.ClientDHInnerData
import com.ktproto.tl.DHGenFail
import com.ktproto.tl.DHGenOk
import com.ktproto.tl.DHGenRetry
import com.ktproto.tl.MtIds
import com.ktproto.tl.PQInnerData
import com.ktproto.tl.ReqDHParams
import com.ktproto.tl.ReqPqMulti
import com.ktproto.tl.ResPq
import com.ktproto.tl.ServerDHInnerData
import com.ktproto.tl.ServerDHParamsFail
import com.ktproto.tl.ServerDHParamsOk
import com.ktproto.tl.SetClientDHParams
import com.ktproto.tl.TlReader
import com.ktproto.tl.marshal
import com.ktproto.util.leLong
import com.ktproto.util.xor
import java.math.BigInteger
import java.security.SecureRandom

data class HandshakeResult(val authKey: AuthKey, val serverSalt: Long, val timeOffsetSec: Int)

internal class Handshake(private val transport: Transport, private val dcId: Int) {
    private val rng = SecureRandom()

    suspend fun perform(): HandshakeResult {
        for (attempt in 0 until 5) {
            try {
                return attemptOnce()
            } catch (e: DhDecryptRetry) {
                if (attempt == 4) throw e
            }
        }
        error("unreachable")
    }

    private class DhDecryptRetry(msg: String) : RuntimeException(msg)

    private suspend fun attemptOnce(): HandshakeResult {
        val nonce = ByteArray(16).also { rng.nextBytes(it) }
        val resPq = reqPqMulti(nonce)
        require(resPq.nonce.contentEquals(nonce)) { "nonce mismatch on ResPQ" }

        val key = TelegramRsa.findByFingerprint(resPq.fingerprints) ?: error("no RSA fingerprint matched server list")
        val fpLong = key.fingerprint

        val pq = BigInteger(1, resPq.pq)
        val (p, q) = PqFactor.factorize(pq) ?: error("factorization failed")

        val newNonce = ByteArray(32).also { rng.nextBytes(it) }
        val pqInner = PQInnerData(
            pq = resPq.pq,
            p = trimSign(p.toByteArray()),
            q = trimSign(q.toByteArray()),
            nonce = nonce,
            serverNonce = resPq.serverNonce,
            newNonce = newNonce,
        )
        val innerBytes = pqInner.marshal()
        val innerHash = Sha1.of(innerBytes)
        val hashAndMsg = ByteArray(255)
        System.arraycopy(innerHash, 0, hashAndMsg, 0, 20)
        System.arraycopy(innerBytes, 0, hashAndMsg, 20, innerBytes.size)
        val encryptedData = TelegramRsa.encrypt(key, hashAndMsg)

        val serverDh = reqDHParams(
            ReqDHParams(
                nonce = nonce,
                serverNonce = resPq.serverNonce,
                p = trimSign(p.toByteArray()),
                q = trimSign(q.toByteArray()),
                publicKeyFingerprint = fpLong,
                encryptedData = encryptedData,
            )
        )

        val ok = serverDh as? ServerDHParamsOk ?: run {
            val f = serverDh as ServerDHParamsFail
            error("server_dh_params_fail nonce=${f.nonce.contentEquals(nonce)}")
        }
        require(ok.nonce.contentEquals(nonce))
        require(ok.serverNonce.contentEquals(resPq.serverNonce))

        val (tempKey, tempIv) = deriveTempKeys(newNonce, resPq.serverNonce)
        val decrypted = try {
            AesIge.decrypt(ok.encryptedAnswer, tempKey, tempIv)
        } catch (e: Exception) {
            throw DhDecryptRetry("aes-ige decrypt failed: ${e.message}")
        }
        val innerData = validateAndParseServerDhInner(decrypted)
            ?: throw DhDecryptRetry("server DH inner hash mismatch")

        require(innerData.nonce.contentEquals(nonce))
        require(innerData.serverNonce.contentEquals(resPq.serverNonce))

        val dhPrime = BigInteger(1, innerData.dhPrime)
        val gA = BigInteger(1, innerData.gA)
        Dh.validateParams(innerData.g, gA, dhPrime)

        val serverTime = innerData.serverTime.toLong() and 0xffffffffL
        val timeOffset = (serverTime - System.currentTimeMillis() / 1000).toInt()

        var retryId = 0L
        for (dhAttempt in 0 until 5) {
            val (_, gB, gAb) = Dh.makeGabGb(innerData.g, gA, dhPrime)
            Dh.validateGb(gB, dhPrime)

            val authKeyBytes = normalizeTo(gAb.toByteArray(), 256)
            val authKey = AuthKey(authKeyBytes)

            val salt = ByteArray(8)
            val nn8 = newNonce.copyOfRange(0, 8)
            val sn8 = resPq.serverNonce.copyOfRange(0, 8)
            val xored = nn8.xor(sn8)
            System.arraycopy(xored, 0, salt, 0, 8)
            val serverSalt = salt.leLong(0)

            val clientDhInner = ClientDHInnerData(
                nonce = nonce, serverNonce = resPq.serverNonce,
                retry = retryId, gB = trimSign(gB.toByteArray()),
            )
            val payload = clientDhInner.marshal()
            val hashed = Sha1.of(payload) + payload
            val padLen = (16 - hashed.size % 16) % 16
            val pad = ByteArray(padLen).also { rng.nextBytes(it) }
            val encPayload = AesIge.encrypt(hashed + pad, tempKey, tempIv)

            val setResult = setClientDHParams(SetClientDHParams(nonce, resPq.serverNonce, encPayload))

            when (setResult) {
                is DHGenOk -> {
                    require(setResult.nonce.contentEquals(nonce))
                    require(setResult.serverNonce.contentEquals(resPq.serverNonce))
                    val expectedNonceHash1 = computeNonceHash(newNonce, authKey.key, 1)
                    require(expectedNonceHash1.contentEquals(setResult.newNonceHash1)) { "new_nonce_hash1 mismatch" }
                    return HandshakeResult(authKey, serverSalt, timeOffset)
                }
                is DHGenRetry -> {
                    val aux = Sha1.of(authKey.key).copyOfRange(0, 8)
                    retryId = aux.leLong(0)
                    continue
                }
                is DHGenFail -> error("dh_gen_fail")
            }
        }
        error("dh_gen: exhausted retries")
    }

    private suspend fun reqPqMulti(nonce: ByteArray): ResPq {
        val payload = ReqPqMulti(nonce).marshal()
        val msgId = MsgIdGen.next()
        transport.write(Plaintext.encode(payload, msgId))
        val reply = transport.read()
        val (_, body) = Plaintext.decode(reply)
        val r = TlReader(body)
        val id = r.readInt()
        require(id == MtIds.RES_PQ) { "expected resPQ, got 0x${id.toUInt().toString(16)}" }
        return ResPq.read(r)
    }

    private suspend fun reqDHParams(req: ReqDHParams): Any {
        transport.write(Plaintext.encode(req.marshal(), MsgIdGen.next()))
        val reply = transport.read()
        val (_, body) = Plaintext.decode(reply)
        val r = TlReader(body)
        return when (val id = r.readInt()) {
            MtIds.SERVER_DH_PARAMS_OK -> ServerDHParamsOk.read(r)
            MtIds.SERVER_DH_PARAMS_FAIL -> ServerDHParamsFail.read(r)
            else -> error("unexpected server_dh_params tag 0x${id.toUInt().toString(16)}")
        }
    }

    private suspend fun setClientDHParams(req: SetClientDHParams): Any {
        transport.write(Plaintext.encode(req.marshal(), MsgIdGen.next()))
        val reply = transport.read()
        val (_, body) = Plaintext.decode(reply)
        val r = TlReader(body)
        return when (val id = r.readInt()) {
            MtIds.DH_GEN_OK -> DHGenOk.read(r)
            MtIds.DH_GEN_RETRY -> DHGenRetry.read(r)
            MtIds.DH_GEN_FAIL -> DHGenFail.read(r)
            else -> error("unexpected dh_gen tag 0x${id.toUInt().toString(16)}")
        }
    }

    private fun deriveTempKeys(newNonce: ByteArray, serverNonce: ByteArray): Pair<ByteArray, ByteArray> {
        val t1 = ByteArray(48)
        System.arraycopy(newNonce, 0, t1, 0, 32)
        System.arraycopy(serverNonce, 0, t1, 32, 16)
        val h1 = Sha1.of(t1)

        val t2 = ByteArray(48)
        System.arraycopy(serverNonce, 0, t2, 0, 16)
        System.arraycopy(newNonce, 0, t2, 16, 32)
        val h2 = Sha1.of(t2)

        val t3 = ByteArray(64)
        System.arraycopy(newNonce, 0, t3, 0, 32)
        System.arraycopy(newNonce, 0, t3, 32, 32)
        val h3 = Sha1.of(t3)

        val key = ByteArray(32)
        System.arraycopy(h1, 0, key, 0, 20)
        System.arraycopy(h2, 0, key, 20, 12)

        val iv = ByteArray(32)
        System.arraycopy(h2, 12, iv, 0, 8)
        System.arraycopy(h3, 0, iv, 8, 20)
        System.arraycopy(newNonce, 0, iv, 28, 4)

        return key to iv
    }

    private fun validateAndParseServerDhInner(decrypted: ByteArray): ServerDHInnerData? {
        for (endTrim in 0 until 16) {
            val end = decrypted.size - endTrim
            if (end < 24) return null
            val hash = decrypted.copyOfRange(0, 20)
            val body = decrypted.copyOfRange(20, end)
            if (!Sha1.of(body).contentEquals(hash)) continue
            val r = TlReader(body)
            val id = r.readInt()
            if (id != MtIds.SERVER_DH_INNER_DATA) return null
            return ServerDHInnerData.read(r)
        }
        return null
    }

    private fun computeNonceHash(newNonce: ByteArray, authKey: ByteArray, tag: Int): ByteArray {
        val authHashPrefix = Sha1.of(authKey).copyOfRange(0, 8)
        val buf = ByteArray(32 + 1 + 8)
        System.arraycopy(newNonce, 0, buf, 0, 32)
        buf[32] = tag.toByte()
        System.arraycopy(authHashPrefix, 0, buf, 33, 8)
        return Sha1.of(buf).copyOfRange(4, 20)
    }

    private fun trimSign(bytes: ByteArray): ByteArray =
        if (bytes.isNotEmpty() && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes

    private fun normalizeTo(bytes: ByteArray, target: Int): ByteArray {
        val trimmed = trimSign(bytes)
        if (trimmed.size == target) return trimmed
        if (trimmed.size < target) {
            val padded = ByteArray(target)
            System.arraycopy(trimmed, 0, padded, target - trimmed.size, trimmed.size)
            return padded
        }
        return trimmed.copyOfRange(trimmed.size - target, trimmed.size)
    }
}
