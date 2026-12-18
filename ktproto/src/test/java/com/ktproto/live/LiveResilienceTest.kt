package com.ktproto.live

import com.ktproto.KtProtoClient
import com.ktproto.KtProtoConfig
import com.ktproto.mtproto.RpcCallError
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File

class LiveResilienceTest {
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
                sessionFile.writeText(c.exportSessionString())
            } catch (e: RpcCallError) { if (e.messageText != "ACCESS_TOKEN_INVALID") throw e }
        }
        return c
    }

    @Test fun coldColdColdWarm() = runBlocking {
        Assume.assumeTrue("KTPROTO_LIVE=1", enabled())
        val session = run {
            val c = freshClient()
            val s = c.exportSessionString()
            c.stop()
            s
        }
        val cycles = 3
        val startupTimes = mutableListOf<Long>()
        for (i in 1..cycles) {
            val t0 = System.currentTimeMillis()
            val c = KtProtoClient(
                KtProtoConfig(
                    apiId = System.getenv("KTPROTO_API_ID")?.toIntOrNull() ?: 0, apiHash = System.getenv("KTPROTO_API_HASH") ?: "",
                    session = session, defaultDcId = 2,
                )
            )
            c.start()
            val startupMs = System.currentTimeMillis() - t0
            startupTimes.add(startupMs)
            val me = c.getMe()
            println("cycle $i: startup=${startupMs}ms me.id=${me.id}")
            assertNotNull(me)
            assertTrue(me.id != 0L)
            c.stop()
            delay(500)
        }
        println("=== cold-warm cycle x$cycles startup avg=${startupTimes.average().toInt()}ms ===")
        assertTrue(startupTimes.all { it < 15_000 })
    }

    @Test fun interleavedCallsFromMultipleCoroutines() = runBlocking {
        Assume.assumeTrue("KTPROTO_LIVE=1", enabled())
        val client = freshClient()
        try {
            val jobs = (1..30).map { idx ->
                async {
                    if (idx % 2 == 0) delay((idx * 13L) % 200)
                    val me = client.getMe()
                    idx to me.id
                }
            }
            val results = jobs.awaitAll()
            val distinctIds = results.map { it.second }.toSet()
            println("=== 30 interleaved coroutines returned ids: $distinctIds ===")
            assertEquals(1, distinctIds.size)
        } finally { client.stop() }
    }

    @Test fun mediaPoolWarmupSameDc() = runBlocking {
        Assume.assumeTrue("KTPROTO_LIVE=1", enabled())
        val client = freshClient()
        try {
            val t0 = System.currentTimeMillis()
            val n = client.warmMediaPool()
            val ms = System.currentTimeMillis() - t0
            println("=== media pool of $n conns warmed in ${ms}ms on main DC ===")
            assertEquals(4, n)
            assertTrue(ms < 15_000)
        } finally { client.stop() }
    }

    @Test fun mediaPoolCrossDc() = runBlocking {
        Assume.assumeTrue("KTPROTO_LIVE=1", enabled())
        val client = freshClient()
        try {
            val homeDc = 4
            val targetDc = if (homeDc == 2) 4 else 2
            val t0 = System.currentTimeMillis()
            val n = client.warmMediaPool(targetDc)
            val ms = System.currentTimeMillis() - t0
            println("=== cross-DC pool of $n conns warmed in ${ms}ms on DC $targetDc ===")
            assertEquals(4, n)
            assertTrue(ms < 60_000)
        } finally { client.stop() }
    }

    @Test fun forceReconnectRecovery() = runBlocking {
        Assume.assumeTrue("KTPROTO_LIVE=1", enabled())
        val client = freshClient()
        try {
            val a = client.getMe()
            println("pre-kill getMe id=${a.id}")
            client.forceKillMainTransport()
            println("=== killed main transport ===")
            delay(3000)
            val t0 = System.currentTimeMillis()
            var succeeded = false
            var lastErr: Throwable? = null
            for (attempt in 1..5) {
                try {
                    val b = client.getMe()
                    println("recovered on attempt $attempt in ${System.currentTimeMillis() - t0}ms id=${b.id}")
                    assertEquals(a.id, b.id)
                    succeeded = true
                    break
                } catch (e: Throwable) { lastErr = e; delay(1500) }
            }
            assertTrue("did not recover: $lastErr", succeeded)
        } finally { client.stop() }
    }

    @Test fun longRunningSession200Reqs() = runBlocking {
        Assume.assumeTrue("KTPROTO_LIVE=1", enabled())
        val client = freshClient()
        try {
            var okCount = 0; var errCount = 0
            val latencies = mutableListOf<Long>()
            val t0 = System.currentTimeMillis()
            for (i in 1..200) {
                val t = System.currentTimeMillis()
                try {
                    val me = client.getMe()
                    if (me.id != 0L) okCount++
                } catch (e: Exception) {
                    errCount++
                    println("iter $i err: ${e.javaClass.simpleName}: ${e.message}")
                }
                latencies.add(System.currentTimeMillis() - t)
            }
            val total = System.currentTimeMillis() - t0
            val sorted = latencies.sorted()
            println("=== 200 sequential reqs in ${total}ms ok=$okCount err=$errCount ===")
            println("  p50=${sorted[100]}ms p95=${sorted[190]}ms p99=${sorted[198]}ms")
            assertTrue("okCount=$okCount should be >= 195", okCount >= 195)
        } finally { client.stop() }
    }
}
