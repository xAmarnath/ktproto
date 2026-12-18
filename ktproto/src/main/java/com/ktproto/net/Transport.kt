package com.ktproto.net

import com.ktproto.util.leInt
import com.ktproto.util.toLeBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

// Plain intermediate transport. Announcement: [0xEE 0xEE 0xEE 0xEE].
// Frames: 4-byte little-endian length prefix, then payload. Payload length must be a multiple of 4.
internal class Transport(
    private val address: DcAddress,
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 60_000,
) {
    @Volatile private var socket: Socket? = null
    @Volatile private var input: DataInputStream? = null
    @Volatile private var output: OutputStream? = null

    val isConnected: Boolean get() = socket?.isConnected == true && socket?.isClosed == false

    suspend fun connect() = withContext(Dispatchers.IO) {
        close()
        val s = Socket()
        s.tcpNoDelay = true
        s.keepAlive = true
        s.soTimeout = readTimeoutMs
        try { s.receiveBufferSize = 1 shl 20 } catch (_: Throwable) {}
        try { s.sendBufferSize = 1 shl 18 } catch (_: Throwable) {}
        s.connect(InetSocketAddress(address.host, address.port), connectTimeoutMs)
        val inp = DataInputStream(BufferedInputStream(s.getInputStream(), 1 shl 20))
        val out = BufferedOutputStream(s.getOutputStream(), 1 shl 17)
        out.write(byteArrayOf(0xEE.toByte(), 0xEE.toByte(), 0xEE.toByte(), 0xEE.toByte()))
        out.flush()
        socket = s
        input = inp
        output = out
    }

    suspend fun write(payload: ByteArray) = withContext(Dispatchers.IO) {
        val out = output ?: throw IOException("transport not connected")
        require(payload.size % 4 == 0) { "payload must be word-aligned, got ${payload.size}" }
        val frame = ByteArray(4 + payload.size)
        System.arraycopy(payload.size.toLeBytes(), 0, frame, 0, 4)
        System.arraycopy(payload, 0, frame, 4, payload.size)
        if (debug) println("TR SEND (${frame.size}b): " + frame.joinToString("") { "%02x".format(it) })
        try {
            out.write(frame)
            out.flush()
        } catch (e: IOException) {
            close()
            throw e
        }
    }

    companion object { var debug: Boolean = false }

    suspend fun read(): ByteArray = withContext(Dispatchers.IO) {
        val inp = input ?: throw IOException("transport not connected")
        val hdr = ByteArray(4)
        try {
            inp.readFully(hdr)
        } catch (e: EOFException) {
            close(); throw IOException("eof on transport read", e)
        }
        val size = hdr.leInt()
        // negative sign bit → error code (per intermediate spec, some servers send -N as errors)
        if (size < 0 || size > 32 * 1024 * 1024) {
            close()
            throw IOException("bad frame size $size")
        }
        val body = ByteArray(size)
        try {
            inp.readFully(body)
        } catch (e: EOFException) {
            close(); throw IOException("eof mid-body", e)
        }
        // Server error frames are 4 bytes carrying a negative int (transport-level protocol error).
        if (size == 4) {
            val err = body.leInt()
            if (err < 0) throw TransportProtocolException(err)
        }
        body
    }

    fun close() {
        try { socket?.close() } catch (_: Throwable) {}
        socket = null; input = null; output = null
    }
}

class TransportProtocolException(val code: Int) : IOException("transport-level error: $code")
