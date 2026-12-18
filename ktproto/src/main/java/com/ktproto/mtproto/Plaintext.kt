package com.ktproto.mtproto

import com.ktproto.tl.TlReader
import com.ktproto.util.leLong
import com.ktproto.util.putLeLong

internal object Plaintext {
    fun encode(msg: ByteArray, msgId: Long): ByteArray {
        val out = ByteArray(8 + 8 + 4 + msg.size)
        putLeLong(out, 0, 0L)
        putLeLong(out, 8, msgId)
        val len = msg.size
        out[16] = (len and 0xff).toByte()
        out[17] = ((len ushr 8) and 0xff).toByte()
        out[18] = ((len ushr 16) and 0xff).toByte()
        out[19] = ((len ushr 24) and 0xff).toByte()
        System.arraycopy(msg, 0, out, 20, msg.size)
        return out
    }

    fun decode(data: ByteArray): Pair<Long, ByteArray> {
        require(data.size >= 20) { "plaintext frame too short" }
        val authKeyId = data.leLong(0)
        require(authKeyId == 0L) { "expected plaintext (auth_key_id == 0), got $authKeyId" }
        val msgId = data.leLong(8)
        val len = ((data[16].toInt() and 0xff)) or
            ((data[17].toInt() and 0xff) shl 8) or
            ((data[18].toInt() and 0xff) shl 16) or
            ((data[19].toInt() and 0xff) shl 24)
        val body = data.copyOfRange(20, 20 + len)
        return msgId to body
    }
}

internal object MsgIdGen {
    @Volatile private var lastMsgId: Long = 0
    private val lock = Any()

    fun next(timeOffsetSecs: Int = 0): Long = synchronized(lock) {
        val nowMillis = System.currentTimeMillis() + timeOffsetSecs * 1000L
        val nowNanos = nowMillis * 1_000_000L + (System.nanoTime() % 1_000_000L)
        val nowSec = nowNanos / 1_000_000_000L
        val nanoInSec = (nowNanos % 1_000_000_000L) and -4L
        var id = (nowSec shl 32) or nanoInSec
        if (id <= lastMsgId) id = lastMsgId + 4
        lastMsgId = id
        id
    }
}
