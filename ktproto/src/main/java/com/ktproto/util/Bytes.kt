package com.ktproto.util

import java.nio.ByteBuffer
import java.nio.ByteOrder

internal fun ByteArray.leInt(offset: Int = 0): Int =
    (this[offset].toInt() and 0xff) or
        ((this[offset + 1].toInt() and 0xff) shl 8) or
        ((this[offset + 2].toInt() and 0xff) shl 16) or
        ((this[offset + 3].toInt() and 0xff) shl 24)

internal fun ByteArray.leLong(offset: Int = 0): Long {
    var v = 0L
    for (i in 0 until 8) v = v or ((this[offset + i].toLong() and 0xff) shl (i * 8))
    return v
}

internal fun Int.toLeBytes(): ByteArray = ByteArray(4).also { putLeInt(it, 0, this) }
internal fun Long.toLeBytes(): ByteArray = ByteArray(8).also { putLeLong(it, 0, this) }

internal fun putLeInt(dst: ByteArray, offset: Int, value: Int) {
    dst[offset] = (value and 0xff).toByte()
    dst[offset + 1] = ((value ushr 8) and 0xff).toByte()
    dst[offset + 2] = ((value ushr 16) and 0xff).toByte()
    dst[offset + 3] = ((value ushr 24) and 0xff).toByte()
}

internal fun putLeLong(dst: ByteArray, offset: Int, value: Long) {
    for (i in 0 until 8) dst[offset + i] = ((value ushr (i * 8)) and 0xff).toByte()
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

internal fun ByteArray.xor(other: ByteArray): ByteArray {
    require(size == other.size)
    val out = ByteArray(size)
    for (i in indices) out[i] = (this[i].toInt() xor other[i].toInt()).toByte()
    return out
}

internal fun ByteBuffer.leOrder(): ByteBuffer = order(ByteOrder.LITTLE_ENDIAN)
