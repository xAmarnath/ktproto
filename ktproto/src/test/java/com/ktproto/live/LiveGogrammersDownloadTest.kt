package com.ktproto.live

import com.ktproto.KtProtoClient
import com.ktproto.KtProtoConfig
import com.ktproto.api.InputDocumentFileLocation
import com.ktproto.api.Peer
import com.ktproto.api.PeerKind
import com.ktproto.mtproto.RpcCallError
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File

class LiveGogrammersDownloadTest {
    private val botToken = System.getenv("KTPROTO_BOT_TOKEN") ?: ""
    private val sessionFile = File(System.getProperty("java.io.tmpdir"), "ktproto-live-session.txt")
    private fun enabled() = System.getenv("KTPROTO_LIVE") == "1"

    @Test fun downloadGogrammers851476() = runBlocking {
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
            withTimeout(600_000) {
                val ch = client.resolveChannel("gogrammers") ?: error("could not resolve @gogrammers")
                println("channel: id=${ch.id} access_hash=${ch.accessHash}")
                val peer = Peer(PeerKind.CHANNEL, ch.id)
                val msgId = 851476

                val t0 = System.currentTimeMillis()
                val ref = client.getMessageById(peer, msgId, ch.accessHash) ?: error("no message ref")
                val fetchMs = System.currentTimeMillis() - t0
                println("getMessageById in ${fetchMs}ms -> document=${ref.document != null} photo=${ref.photo != null}")
                assertNotNull(ref)

                val doc = ref.document
                if (doc != null) {
                    println("document: id=${doc.id} accessHash=${doc.accessHash} dcId=${doc.dcId} size=${doc.size} mime=${doc.mimeType}")
                    val loc = InputDocumentFileLocation(doc.id, doc.accessHash, doc.fileReference, "")
                    downloadTo(client, loc, doc.dcId, doc.size, "gogrammers-851476-${doc.id}")
                    return@withTimeout
                }
                val photo = ref.photo
                if (photo != null) {
                    println("photo: id=${photo.id} accessHash=${photo.accessHash} dcId=${photo.dcId} sizes=${photo.sizes}")
                    val chosenSize = photo.sizes.lastOrNull() ?: error("no photo sizes")
                    val loc = com.ktproto.api.InputPhotoFileLocation(photo.id, photo.accessHash, photo.fileReference, chosenSize)
                    downloadTo(client, loc, photo.dcId, estimatedSize = 5L * 1024 * 1024, "gogrammers-851476-photo-${photo.id}")
                    return@withTimeout
                }
                error("no document or photo in message; ref=$ref")
            }
        } finally { client.stop() }
    }

    private suspend fun downloadTo(
        client: KtProtoClient,
        loc: com.ktproto.api.InputFileLocation,
        dcId: Int,
        estimatedSize: Long,
        filename: String,
    ) {
        val outFile = File(System.getProperty("java.io.tmpdir"), "ktproto-$filename")
        outFile.delete()
        val t0 = System.currentTimeMillis()
        var totalBytes = 0L
        var chunks = 0
        outFile.outputStream().use { os ->
            client.streamFile(loc, estimatedSize, dcId, chunk = 512 * 1024, parallelism = 4).collect { bytes ->
                os.write(bytes); totalBytes += bytes.size; chunks++
                if (chunks % 4 == 0 || totalBytes >= estimatedSize) {
                    val pct = if (estimatedSize > 0) (totalBytes * 100 / estimatedSize).toInt() else 0
                    println("  chunk $chunks: ${totalBytes / 1024}KB / ${estimatedSize / 1024}KB (${pct}%)")
                }
            }
        }
        val ms = System.currentTimeMillis() - t0
        val kbps = if (ms > 0) (totalBytes / 1024.0) / (ms / 1000.0) else 0.0
        println("=== downloaded $totalBytes bytes in ${ms}ms (${"%.1f".format(kbps)} KB/s) => ${outFile.absolutePath} ===")
        assertTrue("expected >0 bytes", totalBytes > 0)
    }
}
