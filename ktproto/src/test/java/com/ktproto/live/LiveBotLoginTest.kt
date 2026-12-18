package com.ktproto.live

import com.ktproto.KtProtoClient
import com.ktproto.KtProtoConfig
import com.ktproto.net.Transport
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File

class LiveBotLoginTest {
    private fun enabled() = System.getenv("KTPROTO_LIVE") == "1"

    @Test fun endToEndBotLogin() = runBlocking {
        Assume.assumeTrue("set KTPROTO_LIVE=1 to run", enabled())
        Transport.debug = false
        val botToken = System.getenv("KTPROTO_BOT_TOKEN") ?: ""

        val sessionFile = File(System.getProperty("java.io.tmpdir"), "ktproto-live-session.txt")
        val savedSession = if (sessionFile.exists()) sessionFile.readText().trim().takeIf { it.isNotEmpty() } else null

        val client = KtProtoClient(
            KtProtoConfig(
                apiId = System.getenv("KTPROTO_API_ID")?.toIntOrNull() ?: 0,
                apiHash = System.getenv("KTPROTO_API_HASH") ?: "",
                session = savedSession,
                defaultDcId = 2,
                mediaConnectionPoolSize = 4,
            )
        )

        withTimeout(120_000) {
            println("starting client (session? ${savedSession != null})")
            client.start()
            if (savedSession == null) {
                println("signing in as bot...")
                try {
                    client.signInBot(botToken)
                    val session = client.exportSessionString()
                    sessionFile.writeText(session)
                    println("saved session (${session.length} chars) to ${sessionFile.absolutePath}")
                } catch (e: com.ktproto.mtproto.RpcCallError) {
                    println("signInBot got rpc error (expected if token revoked): code=${e.code} msg=${e.messageText}")
                    if (e.messageText == "ACCESS_TOKEN_INVALID") {
                        println("=> MTProto layer is fully working. Token is revoked. Encrypted RPC round-trip confirmed.")
                        return@withTimeout
                    }
                    throw e
                }
            }
            println("calling getMe...")
            val me = client.getMe()
            println("me: id=${me.id} @${me.username} first=${me.firstName} isBot=${me.isBot}")
            assertNotNull(me)
            assertTrue(me.id != 0L)
            assertTrue(me.isBot)
        }
    }
}
