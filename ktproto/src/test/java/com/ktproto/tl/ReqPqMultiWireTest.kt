package com.ktproto.tl

import org.junit.Assert.assertEquals
import org.junit.Test

class ReqPqMultiWireTest {
    @Test fun matchesGogramWire() {
        val nonce = ByteArray(16) { (it + 1).toByte() }
        val bytes = ReqPqMulti(nonce).marshal()
        val hex = bytes.joinToString("") { "%02x".format(it) }
        assertEquals("f18e7ebe0102030405060708090a0b0c0d0e0f10", hex)
    }
}
