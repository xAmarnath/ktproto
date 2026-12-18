package com.ktproto.mtproto

import com.ktproto.util.putLeInt
import com.ktproto.util.putLeLong
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPInputStream

internal class SessionState(
    initialSalt: Long = 0L,
    initialTimeOffset: Int = 0,
) {
    val sessionId: Long = run {
        val bytes = ByteArray(8).also { SecureRandom().nextBytes(it) }
        var v = 0L; for (i in 0 until 8) v = v or ((bytes[i].toLong() and 0xff) shl (i * 8)); v
    }
    private val salt = AtomicLong(initialSalt)
    private val timeOffset = AtomicLong(initialTimeOffset.toLong())
    private val seq = AtomicInteger(0)

    fun serverSalt(): Long = salt.get()
    fun updateSalt(newSalt: Long) { salt.set(newSalt) }
    fun updateTimeOffset(offsetSec: Int) { timeOffset.set(offsetSec.toLong()) }
    fun timeOffsetSec(): Int = timeOffset.get().toInt()

    fun nextMsgId(): Long = MsgIdGen.next(timeOffsetSec())

    fun nextContentSeqNo(): Int = (seq.getAndIncrement() * 2) + 1
    fun nextNonContentSeqNo(): Int = seq.get() * 2

    fun buildMessage(body: ByteArray, content: Boolean): EncryptedMessagePayload {
        val salt = serverSalt()
        val msgId = nextMsgId()
        val seqNo = if (content) nextContentSeqNo() else nextNonContentSeqNo()
        val out = ByteArray(8 + 8 + 8 + 4 + 4 + body.size)
        putLeLong(out, 0, salt)
        putLeLong(out, 8, sessionId)
        putLeLong(out, 16, msgId)
        putLeInt(out, 24, seqNo)
        putLeInt(out, 28, body.size)
        System.arraycopy(body, 0, out, 32, body.size)
        return EncryptedMessagePayload(msgId, seqNo, out)
    }

    fun packMessageForContainer(body: ByteArray, content: Boolean): ContainerEntry {
        val msgId = nextMsgId()
        val seqNo = if (content) nextContentSeqNo() else nextNonContentSeqNo()
        return ContainerEntry(msgId, seqNo, body)
    }

    fun buildContainerPayload(entries: List<ContainerEntry>): EncryptedMessagePayload {
        val bodySize = entries.sumOf { 8 + 4 + 4 + it.body.size }
        val payload = ByteArray(4 + 4 + bodySize)
        putLeInt(payload, 0, com.ktproto.tl.MtIds.MSG_CONTAINER)
        putLeInt(payload, 4, entries.size)
        var off = 8
        for (e in entries) {
            putLeLong(payload, off, e.msgId); off += 8
            putLeInt(payload, off, e.seqNo); off += 4
            putLeInt(payload, off, e.body.size); off += 4
            System.arraycopy(e.body, 0, payload, off, e.body.size); off += e.body.size
        }
        val salt = serverSalt()
        val outerMsgId = nextMsgId()
        val outerSeqNo = nextNonContentSeqNo()
        val out = ByteArray(8 + 8 + 8 + 4 + 4 + payload.size)
        putLeLong(out, 0, salt)
        putLeLong(out, 8, sessionId)
        putLeLong(out, 16, outerMsgId)
        putLeInt(out, 24, outerSeqNo)
        putLeInt(out, 28, payload.size)
        System.arraycopy(payload, 0, out, 32, payload.size)
        return EncryptedMessagePayload(outerMsgId, outerSeqNo, out)
    }
}

internal data class EncryptedMessagePayload(val msgId: Long, val seqNo: Int, val plaintext: ByteArray)
internal data class ContainerEntry(val msgId: Long, val seqNo: Int, val body: ByteArray)

internal object Gzip {
    fun inflate(data: ByteArray): ByteArray {
        return GZIPInputStream(data.inputStream()).use { it.readBytes() }
    }
}
