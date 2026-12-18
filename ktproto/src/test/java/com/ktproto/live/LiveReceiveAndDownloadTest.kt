package com.ktproto.live

import com.ktproto.KtProtoClient
import com.ktproto.KtProtoConfig
import com.ktproto.api.ApiIds
import com.ktproto.api.DocumentDecoder
import com.ktproto.api.PhotoDecoder
import com.ktproto.api.InputDocumentFileLocation
import com.ktproto.mtproto.RpcCallError
import com.ktproto.tl.TlReader
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File

class LiveReceiveAndDownloadTest {
    private val botToken = System.getenv("KTPROTO_BOT_TOKEN") ?: ""
    private val sessionFile = File(System.getProperty("java.io.tmpdir"), "ktproto-live-session.txt")
    private fun enabled() = System.getenv("KTPROTO_LIVE") == "1"

    @Test fun receiveFileFromUpdatesAndDownload() = runBlocking {
        Assume.assumeTrue("KTPROTO_LIVE=1", enabled())
        val savedSession = if (sessionFile.exists()) sessionFile.readText().trim().takeIf { it.isNotEmpty() } else null
        val client = KtProtoClient(
            KtProtoConfig(
                apiId = System.getenv("KTPROTO_API_ID")?.toIntOrNull() ?: 0, apiHash = System.getenv("KTPROTO_API_HASH") ?: "",
                session = savedSession, defaultDcId = 2, mediaConnectionPoolSize = 8,
            )
        )
        client.start()
        if (savedSession == null) {
            try { client.signInBot(botToken); sessionFile.writeText(client.exportSessionString()) }
            catch (e: RpcCallError) { if (e.messageText != "ACCESS_TOKEN_INVALID") throw e }
        }
        try {
            println("=== waiting for someone to send a file to the bot (60s window). Send any file/document/photo to @Waw283Bot ===")
            val result = withTimeout(120_000) {
                client.rawUpdates.map { extractMediaFromUpdate(it) }.filterNotNull().first()
            }
            println("found media: kind=${result.kind} id=${result.id} accessHash=${result.accessHash} dcId=${result.dcId} size=${result.size} mime=${result.mime}")
            val loc = InputDocumentFileLocation(result.id, result.accessHash, result.fileReference, "")
            val outFile = File(System.getProperty("java.io.tmpdir"), "ktproto-download-live-${result.id}")
            outFile.delete()
            val t0 = System.currentTimeMillis()
            var totalBytes = 0L
            var chunkCount = 0
            outFile.outputStream().use { os ->
                client.streamFile(loc, result.size, result.dcId, chunk = 512 * 1024).collect { bytes ->
                    os.write(bytes)
                    totalBytes += bytes.size
                    chunkCount++
                    val pct = if (result.size > 0) (totalBytes * 100 / result.size).toInt() else 0
                    println("  chunk $chunkCount: total=${totalBytes / 1024}KB (${pct}%)")
                }
            }
            val dlMs = System.currentTimeMillis() - t0
            val kbps = if (dlMs > 0) (totalBytes / 1024.0) / (dlMs / 1000.0) else 0.0
            println("=== downloaded ${totalBytes} bytes in ${dlMs}ms (${"%.1f".format(kbps)} KB/s) => ${outFile.absolutePath} ===")
            assertTrue(totalBytes > 0)
        } finally { client.stop() }
    }

    private data class ReceivedMedia(
        val kind: String, val id: Long, val accessHash: Long, val fileReference: ByteArray,
        val dcId: Int, val size: Long, val mime: String,
    )

    private fun extractMediaFromUpdate(body: ByteArray): ReceivedMedia? {
        var i = 0
        while (i + 4 <= body.size) {
            val v = (body[i].toInt() and 0xff) or ((body[i + 1].toInt() and 0xff) shl 8) or
                ((body[i + 2].toInt() and 0xff) shl 16) or ((body[i + 3].toInt() and 0xff) shl 24)
            if (v == ApiIds.MESSAGE_MEDIA_DOCUMENT) {
                val r = TlReader(body, i + 4)
                try {
                    val flags = r.readInt()
                    if (flags and (1 shl 4) != 0) r.readInt()
                    val doc = DocumentDecoder.read(r) ?: return null
                    return ReceivedMedia("document", doc.id, doc.accessHash, doc.fileReference, doc.dcId, doc.size, doc.mimeType)
                } catch (_: Throwable) {}
            }
            if (v == ApiIds.MESSAGE_MEDIA_PHOTO) {
                val r = TlReader(body, i + 4)
                try {
                    r.readInt()
                    val photo = PhotoDecoder.read(r) ?: return null
                    val loc = InputDocumentFileLocation(photo.id, photo.accessHash, photo.fileReference, "")
                    return ReceivedMedia("photo", photo.id, photo.accessHash, photo.fileReference, photo.dcId, 0L, "image/jpeg")
                } catch (_: Throwable) {}
            }
            i++
        }
        return null
    }
}
