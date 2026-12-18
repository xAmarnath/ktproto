package com.ktproto.api

import com.ktproto.tl.TlReader

data class DocumentRef(
    val id: Long,
    val accessHash: Long,
    val fileReference: ByteArray,
    val date: Int,
    val mimeType: String,
    val size: Long,
    val dcId: Int,
    val thumbSizes: List<String>,
)

data class PhotoRef(
    val id: Long,
    val accessHash: Long,
    val fileReference: ByteArray,
    val date: Int,
    val sizes: List<String>,
    val dcId: Int,
)

internal object PhotoSizes {
    fun skip(r: TlReader): String? {
        val ctor = r.readInt()
        return when (ctor) {
            0x0e17e23c -> null
            0x75c78e60 -> { val t = r.readString(); r.readInt(); r.readInt(); r.readInt(); t }
            0xe0b0bc2e.toInt() -> { val t = r.readString(); r.readBytes(); t }
            0x021e1ad6 -> { val t = r.readString(); r.readInt(); r.readInt(); r.readBytes(); t }
            0xd8214d41.toInt() -> { val t = r.readString(); r.readBytes(); t }
            0xfa3efb95.toInt() -> {
                val t = r.readString(); r.readInt(); r.readInt(); r.readVectorRaw().let { n -> repeat(n) { r.readInt() } }; t
            }
            else -> error("unknown PhotoSize ctor 0x${ctor.toUInt().toString(16)}")
        }
    }
}

internal object VideoSizes {
    fun skip(r: TlReader) {
        val ctor = r.readInt()
        when (ctor) {
            0xde33b094.toInt() -> {
                val flags = r.readInt()
                r.readString(); r.readLong(); r.readLong(); r.readBytes(); r.readInt(); r.readInt(); r.readInt()
                if (flags and 1 != 0) r.readDouble()
            }
            0x0da082fe -> { r.readLong(); r.readLong(); r.readLongVector() }
            0xf85c413c.toInt() -> { r.readLong(); r.readLong(); r.readInt() }
            else -> error("unknown VideoSize ctor 0x${ctor.toUInt().toString(16)}")
        }
    }
}

internal object DocumentAttributes {
    fun skip(r: TlReader) {
        val ctor = r.readInt()
        when (ctor) {
            0x11b58939 -> { /* animated */ }
            0x9801d2f7.toInt() -> { /* hasStickers */ }
            0x6c37c15c -> { r.readInt(); r.readInt() /* imageSize: w, h */ }
            0x15590068 -> { r.readString() /* filename */ }
            0x9852f9c6.toInt() -> {
                // audio: flags, duration, [title], [performer], [waveform]
                val flags = r.readInt()
                r.readInt()
                if (flags and 1 != 0) r.readString()
                if (flags and 2 != 0) r.readString()
                if (flags and 4 != 0) r.readBytes()
            }
            0x6319d612 -> {
                // sticker: flags, alt, stickerset, [maskCoords]
                val flags = r.readInt()
                r.readString(); skipInputStickerSet(r)
                if (flags and 1 != 0) skipMaskCoords(r)
            }
            0xfd149899.toInt() -> {
                // customEmoji: flags, alt, stickerset
                r.readInt(); r.readString(); skipInputStickerSet(r)
            }
            0x43c57c48 -> {
                // video: flags, duration(double), w, h, [preloadPrefixSize], [videoStartTs], [videoCodec]
                val flags = r.readInt()
                r.readDouble(); r.readInt(); r.readInt()
                if (flags and (1 shl 2) != 0) r.readInt()
                if (flags and (1 shl 4) != 0) r.readDouble()
                if (flags and (1 shl 5) != 0) r.readString()
            }
            else -> error("unknown DocumentAttribute ctor 0x${ctor.toUInt().toString(16)}")
        }
    }
    private fun skipInputStickerSet(r: TlReader) {
        val ctor = r.readInt()
        when (ctor) {
            0xffb62b95.toInt() -> {}
            0x9de7a269.toInt() -> { r.readLong(); r.readLong() }
            0x861cc8a0.toInt() -> { r.readString() }
            0xe67f520e.toInt() -> { r.readLong() }
            0x028703c8 -> { r.readString() }
            0x04c09758 -> {}
            0x0dbaeae9 -> {}
            0x2dbf3432 -> {}
            0xa0d541e4.toInt() -> {}
            else -> error("unknown InputStickerSet ctor 0x${ctor.toUInt().toString(16)}")
        }
    }
    private fun skipMaskCoords(r: TlReader) { r.readInt(); r.readDouble(); r.readDouble(); r.readDouble() }
}

internal object DocumentDecoder {
    fun read(r: TlReader): DocumentRef? {
        val ctor = r.readInt()
        return when (ctor) {
            ApiIds.DOCUMENT -> readFull(r)
            ApiIds.DOCUMENT_EMPTY -> { r.readLong(); null }
            else -> error("expected document, got 0x${ctor.toUInt().toString(16)}")
        }
    }

    private fun readFull(r: TlReader): DocumentRef {
        val flags = r.readInt()
        val id = r.readLong()
        val accessHash = r.readLong()
        val fileReference = r.readBytes()
        val date = r.readInt()
        val mime = r.readString()
        val size = r.readLong()
        val thumbs = if (flags and 1 != 0) readPhotoSizeVector(r) else emptyList()
        if (flags and 2 != 0) { val n = r.readVectorRaw(); repeat(n) { VideoSizes.skip(r) } }
        val dcId = r.readInt()
        val attrs = r.readVectorRaw(); repeat(attrs) { DocumentAttributes.skip(r) }
        return DocumentRef(id, accessHash, fileReference, date, mime, size, dcId, thumbs)
    }

    private fun readPhotoSizeVector(r: TlReader): List<String> {
        val n = r.readVectorRaw()
        val types = ArrayList<String>(n)
        repeat(n) { PhotoSizes.skip(r)?.let { types.add(it) } }
        return types
    }
}

internal object PhotoDecoder {
    fun read(r: TlReader): PhotoRef? {
        val ctor = r.readInt()
        return when (ctor) {
            ApiIds.PHOTO -> readFull(r)
            ApiIds.PHOTO_EMPTY -> { r.readLong(); null }
            else -> error("expected photo, got 0x${ctor.toUInt().toString(16)}")
        }
    }
    private fun readFull(r: TlReader): PhotoRef {
        val flags = r.readInt()
        val id = r.readLong()
        val accessHash = r.readLong()
        val fileReference = r.readBytes()
        val date = r.readInt()
        val types = ArrayList<String>()
        val n = r.readVectorRaw()
        repeat(n) { PhotoSizes.skip(r)?.let { types.add(it) } }
        if (flags and (1 shl 1) != 0) { val v = r.readVectorRaw(); repeat(v) { VideoSizes.skip(r) } }
        val dcId = r.readInt()
        return PhotoRef(id, accessHash, fileReference, date, types, dcId)
    }
}

data class Peer(val kind: PeerKind, val id: Long) {
    val marker: String get() = "${kind.name.lowercase()}:$id"
}
enum class PeerKind { USER, CHAT, CHANNEL }

internal object PeerCodec {
    fun read(r: TlReader): Peer {
        val ctor = r.readInt()
        return when (ctor) {
            ApiIds.PEER_USER -> Peer(PeerKind.USER, r.readLong())
            ApiIds.PEER_CHAT -> Peer(PeerKind.CHAT, r.readLong())
            ApiIds.PEER_CHANNEL -> Peer(PeerKind.CHANNEL, r.readLong())
            else -> error("unknown Peer ctor 0x${ctor.toUInt().toString(16)}")
        }
    }
}
