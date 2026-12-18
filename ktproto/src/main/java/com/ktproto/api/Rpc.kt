package com.ktproto.api

import com.ktproto.mtproto.Connection
import com.ktproto.mtproto.RpcCallError
import com.ktproto.tl.MtIds
import com.ktproto.tl.RpcError
import com.ktproto.tl.TlObject
import com.ktproto.tl.TlReader
import com.ktproto.tl.marshal
import kotlinx.coroutines.delay

class Rpc(
    private val connection: Connection,
    private val maxFloodWaitSec: Int = 60,
) {
    suspend fun call(query: TlObject): ByteArray {
        val body = query.marshal()
        return callRaw(body)
    }

    suspend fun callRaw(body: ByteArray): ByteArray {
        var attempt = 0
        while (true) {
            val response = connection.sendRequest(body)
            val r = TlReader(response)
            val id = r.readInt()
            if (id != MtIds.RPC_ERROR) {
                return response
            }
            val err = RpcError.read(TlReader(response, 4))
            val msg = err.errorMessage
            when {
                msg.startsWith("FLOOD_WAIT_") || msg.startsWith("FLOOD_PREMIUM_WAIT_") -> {
                    val seconds = msg.substringAfterLast("_").toIntOrNull() ?: 5
                    if (seconds > maxFloodWaitSec) throw RpcCallError(err.errorCode, msg)
                    delay(seconds * 1000L + 250L)
                    attempt++
                    if (attempt > 3) throw RpcCallError(err.errorCode, msg)
                }
                msg.startsWith("PHONE_MIGRATE_") || msg.startsWith("NETWORK_MIGRATE_") ||
                    msg.startsWith("USER_MIGRATE_") || msg.startsWith("FILE_MIGRATE_") -> {
                    throw MigrateException(err.errorCode, msg, msg.substringAfterLast("_").toInt())
                }
                msg == "MSGID_DECREASE_RETRY" || msg == "MSG_WAIT_FAILED" || msg == "MSG_WAIT_TIMEOUT" -> {
                    attempt++
                    if (attempt > 3) throw RpcCallError(err.errorCode, msg)
                    delay(200L * attempt)
                }
                else -> throw RpcCallError(err.errorCode, msg)
            }
        }
    }
}

class MigrateException(val code: Int, val messageText: String, val targetDc: Int) :
    Exception("migrate to dc $targetDc: $messageText")
