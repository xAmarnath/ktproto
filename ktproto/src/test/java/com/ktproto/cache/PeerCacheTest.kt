package com.ktproto.cache

import com.ktproto.api.DocumentRef
import com.ktproto.api.PhotoRef
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PeerCacheTest {
    @Test fun channelAccessHashRoundtrip() {
        val store = InMemoryCacheStore()
        val a = PeerCache(store)
        a.putChannelAccessHash(1001, 0x12345678L)
        val b = PeerCache(store)
        assertEquals(0x12345678L, b.getChannelAccessHash(1001))
    }

    @Test fun documentPersistsAcrossInstances() {
        val store = InMemoryCacheStore()
        val a = PeerCache(store)
        val doc = DocumentRef(
            id = 42, accessHash = 99,
            fileReference = byteArrayOf(1, 2, 3, 4, 5),
            date = 1700000000, mimeType = "video/mp4",
            size = 12345678L, dcId = 2,
            thumbSizes = listOf("s", "m"),
        )
        a.putDocument("channel:1001", 55, doc)
        val b = PeerCache(store)
        val got = b.getDocument("channel:1001", 55)!!
        assertEquals(doc.id, got.id)
        assertEquals(doc.accessHash, got.accessHash)
        assertArrayEquals(doc.fileReference, got.fileReference)
        assertEquals(doc.date, got.date)
        assertEquals(doc.mimeType, got.mimeType)
        assertEquals(doc.size, got.size)
        assertEquals(doc.dcId, got.dcId)
        assertEquals(doc.thumbSizes, got.thumbSizes)
    }

    @Test fun photoRoundtripAndInvalidate() {
        val store = InMemoryCacheStore()
        val cache = PeerCache(store)
        val p = PhotoRef(1, 2, byteArrayOf(9), 1700000000, listOf("x", "y"), 4)
        cache.putPhoto("user:5", 10, p)
        assertEquals(p.id, cache.getPhoto("user:5", 10)!!.id)
        cache.invalidateMessage("user:5", 10)
        assertNull(cache.getPhoto("user:5", 10))
    }

    @Test fun escapingHandlesMimeWithSeparators() {
        val store = InMemoryCacheStore()
        val cache = PeerCache(store)
        val doc = DocumentRef(1, 2, byteArrayOf(0), 0, "application/vnd|,\\weird", 100, 5, emptyList())
        cache.putDocument("chat:1", 1, doc)
        val fresh = PeerCache(store)
        assertEquals(doc.mimeType, fresh.getDocument("chat:1", 1)!!.mimeType)
    }
}
