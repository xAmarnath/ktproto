package com.ktproto.live

import com.ktproto.KtProtoClient
import com.ktproto.KtProtoConfig
import com.ktproto.api.ApiIds
import com.ktproto.api.DocumentDecoder
import com.ktproto.api.InputDocumentFileLocation
import com.ktproto.mtproto.RpcCallError
import com.ktproto.tl.TlObject
import com.ktproto.tl.TlReader
import com.ktproto.tl.TlWriter
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File

class LiveStickerDownloadTest {
    private val botToken = System.getenv("KTPROTO_BOT_TOKEN") ?: ""
    private val sessionFile = File(System.getProperty("java.io.tmpdir"), "ktproto-live-session.txt")
    private fun enabled() = System.getenv("KTPROTO_LIVE") == "1"

    private class InputStickerSetShortName(val shortName: String) : TlObject {
        override val tlId: Int = ApiIds.INPUT_STICKER_SET_SHORT_NAME
        override fun writeTo(w: TlWriter) { w.writeString(shortName) }
    }
    private class MessagesGetStickerSet(val set: TlObject, val hash: Int) : TlObject {
        override val tlId: Int = ApiIds.MESSAGES_GET_STICKER_SET
        override fun writeTo(w: TlWriter) { w.writeObject(set); w.writeInt(hash) }
    }

    @Test fun downloadFirstStickerFromMonsterHubSet() = runBlocking {
        Assume.assumeTrue("KTPROTO_LIVE=1", enabled())
        val savedSession = if (sessionFile.exists()) sessionFile.readText().trim().takeIf { it.isNotEmpty() } else null
        val client = KtProtoClient(
            KtProtoConfig(
                apiId = System.getenv("KTPROTO_API_ID")?.toIntOrNull() ?: 0, apiHash = System.getenv("KTPROTO_API_HASH") ?: "",
                session = savedSession, defaultDcId = 2, mediaConnectionPoolSize = 1,
            )
        )
        client.start()
        if (savedSession == null) {
            try { client.signInBot(botToken); sessionFile.writeText(client.exportSessionString()) }
            catch (e: RpcCallError) { if (e.messageText != "ACCESS_TOKEN_INVALID") throw e }
        }
        try {
            withTimeout(120_000) {
                val setName = "c1240609624_by_The_Shinchan_Bot"
                val req = MessagesGetStickerSet(InputStickerSetShortName(setName), 0)
                val body = TlWriter().apply { writeInt(req.tlId); req.writeTo(this) }.toBytes()
                val resp = client.callRawOnMain(body)
                println("getStickerSet resp: ${resp.size} bytes")

                val doc = findFirstDocument(resp) ?: run {
                    // scan for possible doc tags
                    val docTag = ApiIds.DOCUMENT
                    val positions = mutableListOf<Int>()
                    var i = 0
                    while (i + 4 <= resp.size) {
                        val v = (resp[i].toInt() and 0xff) or ((resp[i + 1].toInt() and 0xff) shl 8) or
                            ((resp[i + 2].toInt() and 0xff) shl 16) or ((resp[i + 3].toInt() and 0xff) shl 24)
                        if (v == docTag) positions.add(i)
                        i++
                    }
                    println("found ${positions.size} occurrences of Document tag 0x${docTag.toUInt().toString(16)} at ${positions.take(5)}")
                    if (positions.isNotEmpty()) {
                        val p = positions.first()
                        println("bytes around first tag: ${resp.copyOfRange(p, minOf(p + 100, resp.size)).joinToString("") { "%02x".format(it) }}")
                    }
                    error("no document in sticker set response")
                }
                println("first sticker: id=${doc.id} accessHash=${doc.accessHash} dcId=${doc.dcId} size=${doc.size} mime=${doc.mimeType} fileRefLen=${doc.fileReference.size}")

                val loc = InputDocumentFileLocation(doc.id, doc.accessHash, doc.fileReference, "")
                val outFile = File(System.getProperty("java.io.tmpdir"), "ktproto-sticker-${doc.id}")
                outFile.delete()

                val t0 = System.currentTimeMillis()
                var totalBytes = 0L; var chunks = 0
                outFile.outputStream().use { os ->
                    client.streamFile(loc, doc.size, doc.dcId, chunk = 512 * 1024, parallelism = 1).collect { bytes ->
                        os.write(bytes)
                        totalBytes += bytes.size
                        chunks++
                        println("  chunk $chunks: total ${totalBytes}B / ${doc.size}B")
                    }
                }
                val ms = System.currentTimeMillis() - t0
                val kbps = if (ms > 0) (totalBytes / 1024.0) / (ms / 1000.0) else 0.0
                println("=== downloaded $totalBytes bytes in ${ms}ms (${"%.1f".format(kbps)} KB/s) => ${outFile.absolutePath} ===")
                assertTrue("downloaded bytes should equal doc size", totalBytes == doc.size)
            }
        } finally { client.stop() }
    }

    private fun findFirstDocument(buf: ByteArray): com.ktproto.api.DocumentRef? {
        val docTag = ApiIds.DOCUMENT
        var i = 0
        var firstErr: Throwable? = null
        while (i + 4 <= buf.size) {
            val v = (buf[i].toInt() and 0xff) or ((buf[i + 1].toInt() and 0xff) shl 8) or
                ((buf[i + 2].toInt() and 0xff) shl 16) or ((buf[i + 3].toInt() and 0xff) shl 24)
            if (v == docTag) {
                val r = TlReader(buf, i)
                try {
                    val ref = DocumentDecoder.read(r)
                    if (ref != null) {
                        println("candidate at $i: id=${ref.id} accessHash=${ref.accessHash} size=${ref.size} dcId=${ref.dcId} fileRefLen=${ref.fileReference.size}")
                        if (ref.size > 0 && ref.fileReference.isNotEmpty()) return ref
                    }
                } catch (t: Throwable) {
                    if (firstErr == null) { firstErr = t; println("first decode err at $i: ${t.javaClass.simpleName}: ${t.message}") }
                }
            }
            i++
        }
        return null
    }
}
