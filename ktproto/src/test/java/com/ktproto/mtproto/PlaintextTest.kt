package com.ktproto.mtproto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaintextTest {
    @Test fun encodeAndDecodeRoundtrip() {
        val body = byteArrayOf(0xa1.toByte(), 0xb2.toByte(), 0xc3.toByte(), 0xd4.toByte(), 1, 2, 3, 4)
        val msgId = 0x0102030405060708L
        val frame = Plaintext.encode(body, msgId)
        assertEquals(20 + body.size, frame.size)
        assertEquals(0, frame[0].toInt())
        assertEquals(0, frame[7].toInt())
        val (id, decoded) = Plaintext.decode(frame)
        assertEquals(msgId, id)
        assertArrayEquals(body, decoded)
    }

    @Test fun encodeMatchesExpectedLayout() {
        val body = byteArrayOf(0x11, 0x22, 0x33, 0x44)
        val msgId = 0x0807060504030201L
        val frame = Plaintext.encode(body, msgId)
        val expected = byteArrayOf(
            0, 0, 0, 0, 0, 0, 0, 0,
            0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08,
            4, 0, 0, 0,
            0x11, 0x22, 0x33, 0x44,
        )
        assertArrayEquals(expected, frame)
    }
}
