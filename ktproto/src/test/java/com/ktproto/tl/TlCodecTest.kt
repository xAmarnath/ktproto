package com.ktproto.tl

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TlCodecTest {
    @Test fun intRoundtrip() {
        val w = TlWriter(); w.writeInt(0x12345678); w.writeInt(-1); w.writeInt(0)
        val r = TlReader(w.toBytes())
        assertEquals(0x12345678, r.readInt()); assertEquals(-1, r.readInt()); assertEquals(0, r.readInt())
    }

    @Test fun longRoundtrip() {
        val w = TlWriter(); w.writeLong(0x1122334455667788L); w.writeLong(Long.MIN_VALUE)
        val r = TlReader(w.toBytes())
        assertEquals(0x1122334455667788L, r.readLong()); assertEquals(Long.MIN_VALUE, r.readLong())
    }

    @Test fun shortBytesRoundtrip() {
        val payload = ByteArray(10) { it.toByte() }
        val w = TlWriter(); w.writeBytes(payload)
        val out = w.toBytes()
        assertEquals(0, out.size % 4)
        val r = TlReader(out)
        assertArrayEquals(payload, r.readBytes())
    }

    @Test fun longBytesRoundtrip() {
        val payload = ByteArray(300) { (it and 0xff).toByte() }
        val w = TlWriter(); w.writeBytes(payload)
        val out = w.toBytes()
        assertEquals(0, out.size % 4)
        assertEquals(254, out[0].toInt() and 0xff)
        val r = TlReader(out)
        assertArrayEquals(payload, r.readBytes())
    }

    @Test fun stringRoundtrip() {
        val w = TlWriter(); w.writeString("Hello, 世界"); w.writeString("")
        val r = TlReader(w.toBytes())
        assertEquals("Hello, 世界", r.readString()); assertEquals("", r.readString())
    }

    @Test fun boolRoundtrip() {
        val w = TlWriter(); w.writeBool(true); w.writeBool(false)
        val r = TlReader(w.toBytes())
        assertTrue(r.readBool()); assertTrue(!r.readBool())
    }

    @Test fun longVectorRoundtrip() {
        val vec = longArrayOf(1, -1, Long.MAX_VALUE, Long.MIN_VALUE)
        val w = TlWriter(); w.writeLongVector(vec)
        val r = TlReader(w.toBytes())
        assertArrayEquals(vec, r.readLongVector())
    }
}
