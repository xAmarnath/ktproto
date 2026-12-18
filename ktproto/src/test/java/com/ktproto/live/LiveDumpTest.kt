package com.ktproto.live

import com.ktproto.KtProtoClient
import com.ktproto.KtProtoConfig
import com.ktproto.api.ContactsResolveUsername
import com.ktproto.mtproto.RpcCallError
import com.ktproto.tl.TlWriter
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume
import org.junit.Test
import java.io.File

class LiveDumpTest {
    private val botToken = System.getenv("KTPROTO_BOT_TOKEN") ?: ""
    private val sessionFile = File(System.getProperty("java.io.tmpdir"), "ktproto-live-session.txt")
    private fun enabled() = System.getenv("KTPROTO_LIVE") == "1"

    @Test fun dumpGetMessagesRequestAndResponse() = runBlocking {
        Assume.assumeTrue("KTPROTO_LIVE=1", enabled())
        val savedSession = if (sessionFile.exists()) sessionFile.readText().trim().takeIf { it.isNotEmpty() } else null
        val client = KtProtoClient(
            KtProtoConfig(
                apiId = System.getenv("KTPROTO_API_ID")?.toIntOrNull() ?: 0, apiHash = System.getenv("KTPROTO_API_HASH") ?: "",
                session = savedSession, defaultDcId = 2, mediaConnectionPoolSize = 4,
            )
        )
        client.start()
        if (savedSession == null) {
            try { client.signInBot(botToken); sessionFile.writeText(client.exportSessionString()) }
            catch (e: RpcCallError) { if (e.messageText != "ACCESS_TOKEN_INVALID") throw e }
        }
        try {
            withTimeout(60_000) {
                val channelId = 1222527314L
                val accessHash = 9028362600035533605L.toLong()
                val ids = listOf(851476, 851477, 851478, 851480, 851490, 851500, 851550, 851600, 851700, 852000)
                val body = com.ktproto.api.ChannelsGetMessages(
                    com.ktproto.api.InputChannel(channelId, accessHash),
                    ids.map { com.ktproto.api.InputMessageID(it) },
                ).let { o -> val w = TlWriter(); w.writeInt(o.tlId); o.writeTo(w); w.toBytes() }
                println("req (${body.size}b):\n${body.joinToString(" ") { "%02x".format(it) }.chunked(48).joinToString("\n")}")
                val resp = client.callRawOnMain(body)
                println("resp (${resp.size}b):\n${resp.joinToString(" ") { "%02x".format(it) }.chunked(48).joinToString("\n")}")
            }
        } finally { client.stop() }
    }

    @Test fun dumpResolveResponse() = runBlocking {
        Assume.assumeTrue("KTPROTO_LIVE=1", enabled())
        val savedSession = if (sessionFile.exists()) sessionFile.readText().trim().takeIf { it.isNotEmpty() } else null
        val client = KtProtoClient(
            KtProtoConfig(
                apiId = System.getenv("KTPROTO_API_ID")?.toIntOrNull() ?: 0, apiHash = System.getenv("KTPROTO_API_HASH") ?: "",
                session = savedSession, defaultDcId = 2, mediaConnectionPoolSize = 4,
            )
        )
        client.start()
        if (savedSession == null) {
            try { client.signInBot(botToken); sessionFile.writeText(client.exportSessionString()) }
            catch (e: RpcCallError) { if (e.messageText != "ACCESS_TOKEN_INVALID") throw e }
        }
        try {
            withTimeout(60_000) {
                val body = ContactsResolveUsername("gogrammers").let { o ->
                    val w = TlWriter(); w.writeInt(o.tlId); o.writeTo(w); w.toBytes()
                }
                val resp = client.callRawOnMain(body)
                println("resp (${resp.size}b):\n${resp.joinToString(" ") { "%02x".format(it) }.chunked(48).joinToString("\n")}")
            }
        } finally { client.stop() }
    }
}
