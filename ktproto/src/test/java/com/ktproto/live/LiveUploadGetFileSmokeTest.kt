package com.ktproto.live

import com.ktproto.KtProtoClient
import com.ktproto.KtProtoConfig
import com.ktproto.api.InputDocumentFileLocation
import com.ktproto.mtproto.RpcCallError
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File

class LiveUploadGetFileSmokeTest {
    private val botToken = System.getenv("KTPROTO_BOT_TOKEN") ?: ""
    private val sessionFile = File(System.getProperty("java.io.tmpdir"), "ktproto-live-session.txt")
    private fun enabled() = System.getenv("KTPROTO_LIVE") == "1"

    @Test fun uploadGetFileRoundTripsCleanError() = runBlocking {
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
                val loc = InputDocumentFileLocation(
                    id = 12345L, accessHash = 67890L,
                    fileReference = ByteArray(16), thumbSize = "",
                )
                var errorSeen: String? = null
                try {
                    val part = client.getFilePart(loc, offset = 0L, limit = 4096, dcId = 4)
                    println("unexpectedly got part: ${part.bytes.size} bytes")
                } catch (e: RpcCallError) {
                    errorSeen = e.messageText
                    println("expected error from upload.getFile with bogus location: ${e.messageText}")
                }
                assertTrue("expected an RpcCallError from upload.getFile", errorSeen != null)
                assertTrue(
                    "expected FILE_REFERENCE_* or LOCATION_INVALID or FILE_ID_INVALID or DOCUMENT_INVALID etc, got $errorSeen",
                    errorSeen!!.contains("REFERENCE") || errorSeen.contains("INVALID") ||
                        errorSeen.contains("FILE_") || errorSeen.contains("LOCATION"),
                )
            }
        } finally { client.stop() }
    }
}
