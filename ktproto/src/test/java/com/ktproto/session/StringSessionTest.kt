package com.ktproto.session

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StringSessionTest {
    @Test fun encodeDecodeRoundtrip() {
        val key = ByteArray(256) { (it and 0xff).toByte() }
        val hash = ByteArray(8) { (it * 3).toByte() }
        val ss = StringSession(key, hash, dcId = 2, ipAddr = "149.154.167.51:443", appId = 2040)
        val encoded = ss.encode()
        assertTrue(encoded.startsWith("1BvE"))
        val back = StringSession.decode(encoded)
        assertArrayEquals(ss.authKey, back.authKey)
        assertArrayEquals(ss.authKeyHash, back.authKeyHash)
        assertEquals(ss.dcId, back.dcId)
        assertEquals(ss.ipAddr, back.ipAddr)
        assertEquals(ss.appId, back.appId)
    }

    @Test fun byteForByteMatchesGogramReference() {
        val ss = StringSession(
            authKey = byteArrayOf(1, 2, 3, 4),
            authKeyHash = byteArrayOf(9, 8, 7, 6),
            dcId = 2,
            ipAddr = "149.154.167.51:443",
            appId = 2040,
        )
        val expected = "1BvEeyJrZXkiOiJBUUlEQkE9PSIsImhhc2giOiJDUWdIQmc9PSIsImRjX2lkIjoyLCJpcF9hZGRyIjoiMTQ5LjE1NC4xNjcuNTE6NDQzIiwiYXBwX2lkIjoyMDQwfQ"
        assertEquals(expected, ss.encode())
    }

    @Test fun decodesGogramReference() {
        val encoded = "1BvEeyJrZXkiOiJBUUlEQkE9PSIsImhhc2giOiJDUWdIQmc9PSIsImRjX2lkIjoyLCJpcF9hZGRyIjoiMTQ5LjE1NC4xNjcuNTE6NDQzIiwiYXBwX2lkIjoyMDQwfQ"
        val ss = StringSession.decode(encoded)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), ss.authKey)
        assertArrayEquals(byteArrayOf(9, 8, 7, 6), ss.authKeyHash)
        assertEquals(2, ss.dcId)
        assertEquals("149.154.167.51:443", ss.ipAddr)
        assertEquals(2040, ss.appId)
    }
}
