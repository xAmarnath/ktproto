package com.ktproto.tl

import java.io.ByteArrayOutputStream

interface TlObject { val tlId: Int; fun writeTo(w: TlWriter) }

interface TlDecoder<T> { fun read(r: TlReader): T }

object TlRegistry {
    private val decoders = HashMap<Int, TlDecoder<*>>(2048)
    fun register(id: Int, dec: TlDecoder<*>) { decoders[id] = dec }
    fun decoderFor(id: Int): TlDecoder<*>? = decoders[id]
}

class TlWriter(initialCapacity: Int = 256) {
    private val out = ByteArrayOutputStream(initialCapacity)
    fun toBytes(): ByteArray = out.toByteArray()

    fun writeInt(v: Int) {
        out.write(v and 0xff); out.write((v ushr 8) and 0xff)
        out.write((v ushr 16) and 0xff); out.write((v ushr 24) and 0xff)
    }
    fun writeUInt(v: Int) = writeInt(v)
    fun writeLong(v: Long) {
        for (i in 0 until 8) out.write(((v ushr (i * 8)) and 0xff).toInt())
    }
    fun writeDouble(v: Double) = writeLong(java.lang.Double.doubleToRawLongBits(v))
    fun writeBool(v: Boolean) = writeInt(if (v) 0x997275b5.toInt() else 0xbc799737.toInt())
    fun writeInt128(v: ByteArray) { require(v.size == 16); out.write(v) }
    fun writeInt256(v: ByteArray) { require(v.size == 32); out.write(v) }

    fun writeBytes(v: ByteArray) {
        val n = v.size
        if (n < 254) {
            out.write(n)
            out.write(v)
            var pad = (n + 1) % 4
            if (pad != 0) pad = 4 - pad
            repeat(pad) { out.write(0) }
        } else {
            out.write(254)
            out.write(n and 0xff); out.write((n ushr 8) and 0xff); out.write((n ushr 16) and 0xff)
            out.write(v)
            var pad = n % 4
            if (pad != 0) pad = 4 - pad
            repeat(pad) { out.write(0) }
        }
    }
    fun writeString(v: String) = writeBytes(v.toByteArray(Charsets.UTF_8))

    fun writeObject(obj: TlObject) { writeInt(obj.tlId); obj.writeTo(this) }
    fun writeRaw(bytes: ByteArray) { out.write(bytes) }

    fun <T : TlObject> writeVector(items: List<T>) {
        writeInt(0x1cb5c415.toInt())
        writeInt(items.size)
        for (it in items) writeObject(it)
    }

    fun writeLongVector(items: LongArray) {
        writeInt(0x1cb5c415.toInt()); writeInt(items.size)
        for (v in items) writeLong(v)
    }

    fun writeIntVector(items: IntArray) {
        writeInt(0x1cb5c415.toInt()); writeInt(items.size)
        for (v in items) writeInt(v)
    }
}

class TlReader(private val data: ByteArray, private var pos: Int = 0) {
    val position: Int get() = pos
    val remaining: Int get() = data.size - pos

    fun readInt(): Int {
        val v = (data[pos].toInt() and 0xff) or
            ((data[pos + 1].toInt() and 0xff) shl 8) or
            ((data[pos + 2].toInt() and 0xff) shl 16) or
            ((data[pos + 3].toInt() and 0xff) shl 24)
        pos += 4; return v
    }
    fun readUInt(): Int = readInt()
    fun readLong(): Long {
        var v = 0L
        for (i in 0 until 8) v = v or ((data[pos + i].toLong() and 0xff) shl (i * 8))
        pos += 8; return v
    }
    fun readDouble(): Double = java.lang.Double.longBitsToDouble(readLong())
    fun readBool(): Boolean = when (val id = readInt()) {
        0x997275b5.toInt() -> true
        0xbc799737.toInt() -> false
        else -> error("bad bool tag ${id.toString(16)}")
    }
    fun readInt128(): ByteArray { val b = data.copyOfRange(pos, pos + 16); pos += 16; return b }
    fun readInt256(): ByteArray { val b = data.copyOfRange(pos, pos + 32); pos += 32; return b }

    fun readBytes(): ByteArray {
        val first = data[pos].toInt() and 0xff
        val n: Int
        val start: Int
        if (first == 254) {
            n = (data[pos + 1].toInt() and 0xff) or
                ((data[pos + 2].toInt() and 0xff) shl 8) or
                ((data[pos + 3].toInt() and 0xff) shl 16)
            start = pos + 4
            pos = start + n
            val pad = n % 4
            if (pad != 0) pos += 4 - pad
        } else {
            n = first
            start = pos + 1
            pos = start + n
            val extra = (n + 1) % 4
            if (extra != 0) pos += 4 - extra
        }
        return data.copyOfRange(start, start + n)
    }
    fun readString(): String = String(readBytes(), Charsets.UTF_8)

    fun readVectorRaw(): Int {
        val magic = readInt()
        require(magic == 0x1cb5c415.toInt()) { "expected vector, got ${magic.toString(16)}" }
        return readInt()
    }

    fun readLongVector(): LongArray {
        val n = readVectorRaw()
        return LongArray(n) { readLong() }
    }

    fun readIntVector(): IntArray {
        val n = readVectorRaw()
        return IntArray(n) { readInt() }
    }

    inline fun <reified T> readVector(readEach: TlReader.() -> T): List<T> {
        val n = readVectorRaw()
        return List(n) { readEach() }
    }

    fun readObject(): Any {
        val id = readInt()
        val dec = TlRegistry.decoderFor(id) ?: error("unknown tl id 0x${id.toUInt().toString(16)}")
        return dec.read(this) ?: error("null decode")
    }

    fun peekInt(): Int {
        return (data[pos].toInt() and 0xff) or
            ((data[pos + 1].toInt() and 0xff) shl 8) or
            ((data[pos + 2].toInt() and 0xff) shl 16) or
            ((data[pos + 3].toInt() and 0xff) shl 24)
    }
    fun skip(n: Int) { pos += n }
    fun raw(len: Int): ByteArray { val b = data.copyOfRange(pos, pos + len); pos += len; return b }
    fun rest(): ByteArray = data.copyOfRange(pos, data.size)
}

fun TlObject.marshal(): ByteArray {
    val w = TlWriter(); w.writeObject(this); return w.toBytes()
}
