package com.ktproto.mtproto

import com.ktproto.net.DcAddress
import com.ktproto.net.Transport
import com.ktproto.net.TransportProtocolException
import com.ktproto.tl.BadMsgNotification
import com.ktproto.tl.BadServerSalt
import com.ktproto.tl.MsgsAck
import com.ktproto.tl.MtIds
import com.ktproto.tl.NewSessionCreated
import com.ktproto.tl.Ping
import com.ktproto.tl.Pong
import com.ktproto.tl.RpcError
import com.ktproto.tl.TlReader
import com.ktproto.tl.marshal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

data class RpcResponse(val body: ByteArray)

class MtProtoException(msg: String, cause: Throwable? = null) : IOException(msg, cause)
class RpcCallError(val code: Int, val messageText: String) : IOException("rpc error $code: $messageText")

data class ConnectionConfig(
    val address: DcAddress,
    val connectTimeoutMs: Int = 15_000,
    val readTimeoutMs: Int = 60_000,
    val pingIntervalSec: Int = 60,
    val requestTimeoutMs: Long = 30_000,
    val reconnectBaseMs: Long = 2_000,
    val reconnectMaxMs: Long = 15 * 60_000L,
    val maxFloodWaitSec: Int = 60,
)

class Connection internal constructor(
    private val cfg: ConnectionConfig,
    initialAuthKey: AuthKey? = null,
    initialSalt: Long = 0L,
    private val scope: CoroutineScope,
) {
    var onReconnected: (suspend (Connection) -> Unit)? = null
    @Volatile var authKey: AuthKey? = initialAuthKey; private set
    internal val session = SessionState(initialSalt = initialSalt)
    private var transport = Transport(cfg.address, cfg.connectTimeoutMs, cfg.readTimeoutMs)
    private val writeMutex = Mutex()
    internal data class PendingReq(
        val cont: kotlin.coroutines.Continuation<ByteArray>,
        val body: ByteArray,
        val content: Boolean,
    )
    private val pending = ConcurrentHashMap<Long, PendingReq>()
    private val running = AtomicBoolean(false)
    private var readJob: Job? = null
    private var pingJob: Job? = null
    private val pingIdCounter = AtomicLong(0)

    private val _rawUpdates = MutableSharedFlow<ByteArray>(replay = 0, extraBufferCapacity = 64)
    val rawUpdates: SharedFlow<ByteArray> = _rawUpdates.asSharedFlow()

    val address: DcAddress get() = cfg.address

    internal fun forceKillTransport() { transport.close() }

    suspend fun connect(performHandshakeIfNeeded: Boolean = true, dcIdForHandshake: Int = cfg.address.id) {
        transport.connect()
        if (authKey == null && performHandshakeIfNeeded) {
            val h = Handshake(transport, dcIdForHandshake).perform()
            authKey = h.authKey
            session.updateSalt(h.serverSalt)
            session.updateTimeOffset(h.timeOffsetSec)
        }
        startLoops()
    }

    private fun startLoops() {
        running.set(true)
        readJob = scope.launch(Dispatchers.IO) { readLoop() }
        pingJob = scope.launch(Dispatchers.IO) { pingLoop() }
    }

    private suspend fun readLoop() {
        while (running.get()) {
            val frame = try {
                transport.read()
            } catch (e: TransportProtocolException) {
                reconnectAsync(); return
            } catch (e: IOException) {
                if (running.get()) reconnectAsync()
                return
            } catch (e: CancellationException) { throw e }
            val key = authKey
            if (key == null) { reconnectAsync(); return }
            try {
                val plaintext = MtCrypto.decrypt(key, frame)
                dispatchPlaintext(plaintext)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                reconnectAsync(); return
            }
        }
    }

    private suspend fun dispatchPlaintext(plaintext: ByteArray) {
        val salt = leLong(plaintext, 0)
        val _sess = leLong(plaintext, 8)
        val msgId = leLong(plaintext, 16)
        val _seq = leInt(plaintext, 24)
        val len = leInt(plaintext, 28)
        val body = plaintext.copyOfRange(32, 32 + len)
        handleBody(msgId, body)
    }

    private suspend fun handleBody(outerMsgId: Long, body: ByteArray) {
        val r = TlReader(body)
        val id = r.readInt()
        when (id) {
            MtIds.MSG_CONTAINER -> {
                val n = r.readInt()
                repeat(n) {
                    val innerMsgId = r.readLong()
                    r.readInt()
                    val sz = r.readInt()
                    val inner = r.raw(sz)
                    handleBody(innerMsgId, inner)
                }
            }
            MtIds.RPC_RESULT -> {
                val reqMsgId = r.readLong()
                val rest = r.rest()
                val innerReader = TlReader(rest)
                val innerId = innerReader.peekInt()
                val payload = if (innerId == MtIds.GZIP_PACKED) {
                    innerReader.readInt()
                    Gzip.inflate(innerReader.readBytes())
                } else rest
                val req = pending.remove(reqMsgId)
                req?.cont?.resume(payload)
                sendAck(outerMsgId)
            }
            MtIds.RPC_ERROR -> {
                val err = RpcError.read(r)
                _rawUpdates.emit(body)
            }
            MtIds.PONG -> { Pong.read(r) }
            MtIds.NEW_SESSION_CREATED -> {
                val ns = NewSessionCreated.read(r); session.updateSalt(ns.serverSalt); sendAck(outerMsgId)
            }
            MtIds.MSGS_ACK -> { MsgsAck.read(r) }
            MtIds.BAD_SERVER_SALT -> {
                val bs = BadServerSalt.read(r); session.updateSalt(bs.newSalt)
                val req = pending.remove(bs.badMsgId)
                if (req != null) scope.launch { resendPending(req) }
            }
            MtIds.BAD_MSG_NOTIFICATION -> {
                val bm = BadMsgNotification.read(r)
                val req = pending.remove(bm.badMsgId)
                // codes 16/17 are common time-offset issues; refresh msg_id timing by rewriting
                if (req != null && (bm.code == 16 || bm.code == 17 || bm.code == 32 || bm.code == 33 || bm.code == 48 || bm.code == 64)) {
                    scope.launch { resendPending(req) }
                } else {
                    req?.cont?.resumeWithException(MtProtoException("bad msg ${bm.code}"))
                }
            }
            MtIds.GZIP_PACKED -> {
                val payload = Gzip.inflate(r.readBytes())
                handleBody(outerMsgId, payload)
            }
            else -> {
                _rawUpdates.emit(body)
                sendAck(outerMsgId)
            }
        }
    }

    private suspend fun resendPending(req: PendingReq) {
        try {
            writeAndRegister(req.body, req.content, req.cont)
        } catch (e: Throwable) {
            req.cont.resumeWithException(e)
        }
    }

    private suspend fun sendAck(msgId: Long) {
        val ack = MsgsAck(longArrayOf(msgId))
        writeRaw(ack.marshal(), content = false)
    }

    suspend fun sendRequest(body: ByteArray, timeoutMs: Long = cfg.requestTimeoutMs): ByteArray {
        val msgIdHolder = AtomicLong(0)
        val response = withTimeoutOrNull(timeoutMs) {
            kotlin.coroutines.suspendCoroutine<ByteArray> { cont ->
                scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                    try {
                        val id = writeAndRegister(body, content = true, cont)
                        msgIdHolder.set(id)
                    } catch (e: Throwable) { cont.resumeWithException(e) }
                }
            }
        }
        if (response == null) {
            val id = msgIdHolder.get()
            if (id != 0L) pending.remove(id)?.cont?.resumeWithException(MtProtoException("request timeout"))
            throw MtProtoException("request timeout")
        }
        return response
    }

    private suspend fun writeAndRegister(body: ByteArray, content: Boolean, cont: kotlin.coroutines.Continuation<ByteArray>): Long {
        val key = authKey ?: throw MtProtoException("not authenticated")
        val payload: EncryptedMessagePayload
        val encrypted: ByteArray
        writeMutex.withLock {
            payload = session.buildMessage(body, content)
            pending[payload.msgId] = PendingReq(cont, body, content)
            encrypted = MtCrypto.encrypt(key, payload.plaintext)
            try {
                transport.write(encrypted)
            } catch (e: Throwable) {
                pending.remove(payload.msgId)
                throw e
            }
        }
        return payload.msgId
    }

    private suspend fun writeRaw(body: ByteArray, content: Boolean): Long = writeMutex.withLock {
        val key = authKey ?: throw MtProtoException("not authenticated")
        val payload = session.buildMessage(body, content)
        val encrypted = MtCrypto.encrypt(key, payload.plaintext)
        transport.write(encrypted)
        payload.msgId
    }

    private suspend fun pingLoop() {
        while (running.get()) {
            delay(cfg.pingIntervalSec * 1000L)
            if (!running.get()) break
            try {
                val id = pingIdCounter.incrementAndGet()
                writeRaw(Ping(id).marshal(), content = false)
            } catch (_: Exception) {}
        }
    }

    private fun reconnectAsync() {
        scope.launch(Dispatchers.IO) { reconnectLoop() }
    }

    private suspend fun reconnectLoop() {
        stopLoops()
        var attempt = 0
        while (running.get() || attempt == 0) {
            try {
                transport = Transport(cfg.address, cfg.connectTimeoutMs, cfg.readTimeoutMs)
                transport.connect()
                startLoops()
                onReconnected?.invoke(this)
                return
            } catch (e: Exception) {
                val delayMs = minOf(cfg.reconnectBaseMs shl attempt.coerceAtMost(20), cfg.reconnectMaxMs)
                delay(delayMs)
                attempt++
            }
        }
    }

    private fun stopLoops() {
        running.set(false)
        readJob?.cancel(); pingJob?.cancel()
        readJob = null; pingJob = null
        transport.close()
        val err = MtProtoException("connection reset")
        pending.forEach { (_, r) -> r.cont.resumeWithException(err) }
        pending.clear()
    }

    fun close() { stopLoops() }

    private fun leLong(b: ByteArray, o: Int): Long {
        var v = 0L; for (i in 0 until 8) v = v or ((b[o + i].toLong() and 0xff) shl (i * 8)); return v
    }
    private fun leInt(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xff) or ((b[o+1].toInt() and 0xff) shl 8) or
        ((b[o+2].toInt() and 0xff) shl 16) or ((b[o+3].toInt() and 0xff) shl 24)
}
