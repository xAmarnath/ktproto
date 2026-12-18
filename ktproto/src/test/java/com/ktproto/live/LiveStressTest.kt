package com.ktproto.live

import com.ktproto.KtProtoClient
import com.ktproto.KtProtoConfig
import com.ktproto.mtproto.RpcCallError
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File

class LiveStressTest {
    private val botToken = System.getenv("KTPROTO_BOT_TOKEN") ?: ""
    private val sessionFile = File(System.getProperty("java.io.tmpdir"), "ktproto-live-session.txt")

    private fun enabled() = System.getenv("KTPROTO_LIVE") == "1"

    private suspend fun freshClient(): KtProtoClient {
        val savedSession = if (sessionFile.exists()) sessionFile.readText().trim().takeIf { it.isNotEmpty() } else null
        val c = KtProtoClient(
            KtProtoConfig(
                apiId = System.getenv("KTPROTO_API_ID")?.toIntOrNull() ?: 0,
                apiHash = System.getenv("KTPROTO_API_HASH") ?: "",
                session = savedSession,
                defaultDcId = 2,
                mediaConnectionPoolSize = 4,
            )
        )
        c.start()
        if (savedSession == null) {
            try {
                c.signInBot(botToken)
                val s = c.exportSessionString()
                sessionFile.writeText(s)
            } catch (e: RpcCallError) {
                if (e.messageText != "ACCESS_TOKEN_INVALID") throw e
            }
        }
        return c
    }

    @Test fun concurrentGetMeStress() = runBlocking {
        Assume.assumeTrue("KTPROTO_LIVE=1", enabled())
        val client = freshClient()
        try {
            val n = 20
            val started = System.currentTimeMillis()
            val results = (1..n).map {
                async {
                    val t0 = System.currentTimeMillis()
                    val me = client.getMe()
                    val dt = System.currentTimeMillis() - t0
                    Triple(it, me.id, dt)
                }
            }.awaitAll()
            val elapsed = System.currentTimeMillis() - started
            println("=== $n concurrent getMe calls in ${elapsed}ms ===")
            for ((i, id, dt) in results) println("  [$i] id=$id in ${dt}ms")
            val ids = results.map { it.second }.toSet()
            assertEquals(1, ids.size)
            assertNotNull(ids.first())
            assertTrue(elapsed < 30_000)
        } finally { client.stop() }
    }

    @Test fun sequentialBurstStress() = runBlocking {
        Assume.assumeTrue("KTPROTO_LIVE=1", enabled())
        val client = freshClient()
        try {
            val n = 50
            val t0 = System.currentTimeMillis()
            val latencies = mutableListOf<Long>()
            for (i in 1..n) {
                val start = System.currentTimeMillis()
                val me = client.getMe()
                latencies.add(System.currentTimeMillis() - start)
                assertNotNull(me)
            }
            val elapsed = System.currentTimeMillis() - t0
            val sorted = latencies.sorted()
            val p50 = sorted[sorted.size / 2]
            val p95 = sorted[(sorted.size * 95 / 100).coerceAtMost(sorted.size - 1)]
            val p99 = sorted[(sorted.size * 99 / 100).coerceAtMost(sorted.size - 1)]
            println("=== $n sequential getMe calls in ${elapsed}ms ===")
            println("  p50=${p50}ms p95=${p95}ms p99=${p99}ms max=${sorted.last()}ms min=${sorted.first()}ms")
            assertTrue(latencies.all { it < 10_000 })
        } finally { client.stop() }
    }

    @Test fun sessionReuseStress() = runBlocking {
        Assume.assumeTrue("KTPROTO_LIVE=1", enabled())
        val savedSession: String
        run {
            val c1 = freshClient()
            savedSession = c1.exportSessionString()
            c1.stop()
        }
        require(savedSession.isNotEmpty()) { "no session to reuse" }
        val t0 = System.currentTimeMillis()
        val c2 = KtProtoClient(
            KtProtoConfig(
                apiId = System.getenv("KTPROTO_API_ID")?.toIntOrNull() ?: 0, apiHash = System.getenv("KTPROTO_API_HASH") ?: "",
                session = savedSession, defaultDcId = 2,
            )
        )
        c2.start()
        val startupMs = System.currentTimeMillis() - t0
        try {
            val me = c2.getMe()
            val totalMs = System.currentTimeMillis() - t0
            println("=== session reuse: startup=${startupMs}ms total-to-getMe=${totalMs}ms ===")
            println("  me: id=${me.id} @${me.username}")
            assertNotNull(me)
            assertTrue(me.id != 0L)
            assertTrue(startupMs < 15_000)
        } finally { c2.stop() }
    }

    @Test fun idleThenRequestStress() = runBlocking {
        Assume.assumeTrue("KTPROTO_LIVE=1", enabled())
        val client = freshClient()
        try {
            val a = client.getMe()
            println("=== initial getMe ok id=${a.id} ===")
            println("=== idling for 45s to force ping cycle... ===")
            delay(45_000)
            val t0 = System.currentTimeMillis()
            val b = client.getMe()
            val dt = System.currentTimeMillis() - t0
            println("=== post-idle getMe in ${dt}ms id=${b.id} ===")
            assertEquals(a.id, b.id)
            assertTrue(dt < 15_000)
        } finally { client.stop() }
    }

    @Test fun multipleClientsSameSession() = runBlocking {
        Assume.assumeTrue("KTPROTO_LIVE=1", enabled())
        val bootstrap = freshClient()
        val session = bootstrap.exportSessionString()
        bootstrap.stop()
        val clients = (1..3).map { idx ->
            KtProtoClient(
                KtProtoConfig(
                    apiId = System.getenv("KTPROTO_API_ID")?.toIntOrNull() ?: 0, apiHash = System.getenv("KTPROTO_API_HASH") ?: "",
                    session = session, defaultDcId = 2,
                )
            ).also { it.start() }
        }
        try {
            val results = clients.map { async { it.getMe() } }.awaitAll()
            val ids = results.map { it.id }.toSet()
            println("=== 3 parallel clients (shared session) all returned same id=${ids.first()} ===")
            assertEquals(1, ids.size)
        } finally { clients.forEach { it.stop() } }
    }
}
