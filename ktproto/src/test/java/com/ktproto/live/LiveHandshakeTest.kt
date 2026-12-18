package com.ktproto.live

import com.ktproto.mtproto.Handshake
import com.ktproto.mtproto.MsgIdGen
import com.ktproto.mtproto.Plaintext
import com.ktproto.net.DcAddress
import com.ktproto.net.Dcs
import com.ktproto.net.Transport
import com.ktproto.tl.ReqPqMulti
import com.ktproto.tl.marshal
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.net.InetSocketAddress
import java.net.Socket

class LiveHandshakeTest {
    private fun enabled() = System.getenv("KTPROTO_LIVE") == "1"

    @Test fun connectAndHandshakeAgainstDc2() = runBlocking {
        Assume.assumeTrue("set KTPROTO_LIVE=1 to run", enabled())
        Transport.debug = true
        val dc = Dcs.prod(2)
        val transport = Transport(dc)
        transport.connect()
        try {
            val handshake = Handshake(transport, dc.id).perform()
            assertEquals(256, handshake.authKey.key.size)
            assertTrue(handshake.authKey.id != 0L)
            println("auth_key_id=${handshake.authKey.id} serverSalt=${handshake.serverSalt} offset=${handshake.timeOffsetSec}")
        } finally {
            transport.close()
        }
    }

    @Test fun rawTcpFrameDump() {
        Assume.assumeTrue("set KTPROTO_LIVE=1 to run", enabled())
        val dc = Dcs.prod(2)
        val s = Socket()
        s.tcpNoDelay = true
        s.soTimeout = 15_000
        s.connect(InetSocketAddress(dc.host, dc.port), 15_000)
        val out = s.getOutputStream()
        val inp = s.getInputStream()

        out.write(byteArrayOf(0xEE.toByte(), 0xEE.toByte(), 0xEE.toByte(), 0xEE.toByte()))
        out.flush()

        val nonce = ByteArray(16) { (it + 1).toByte() }
        val body = ReqPqMulti(nonce).marshal()
        val msgId = MsgIdGen.next()
        val frame = Plaintext.encode(body, msgId)
        val len = frame.size
        val prefix = byteArrayOf(
            (len and 0xff).toByte(), ((len ushr 8) and 0xff).toByte(),
            ((len ushr 16) and 0xff).toByte(), ((len ushr 24) and 0xff).toByte(),
        )
        val wire = prefix + frame
        println("SEND (${wire.size}b): " + wire.joinToString("") { "%02x".format(it) })
        out.write(wire); out.flush()

        val hdr = ByteArray(4); inp.read(hdr)
        val rlen = (hdr[0].toInt() and 0xff) or
            ((hdr[1].toInt() and 0xff) shl 8) or
            ((hdr[2].toInt() and 0xff) shl 16) or
            ((hdr[3].toInt() and 0xff) shl 24)
        println("recv len prefix: $rlen (0x${Integer.toHexString(rlen)})")
        if (rlen in 1..(1 shl 22)) {
            val recv = ByteArray(rlen); var got = 0
            while (got < rlen) { val n = inp.read(recv, got, rlen - got); if (n <= 0) break; got += n }
            println("RECV (${got}b): " + recv.copyOfRange(0, got).joinToString("") { "%02x".format(it) })
        }
        s.close()
    }
}
