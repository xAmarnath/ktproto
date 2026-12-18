package com.ktproto.api

import com.ktproto.tl.TlObject
import com.ktproto.tl.TlReader
import com.ktproto.tl.TlWriter

class InputMessageID(val id: Int) : TlObject {
    override val tlId: Int = ApiIds.INPUT_MESSAGE_ID
    override fun writeTo(w: TlWriter) { w.writeInt(id) }
}

class InputPeerChannel(val channelId: Long, val accessHash: Long) : TlObject {
    override val tlId: Int = ApiIds.INPUT_PEER_CHANNEL
    override fun writeTo(w: TlWriter) { w.writeLong(channelId); w.writeLong(accessHash) }
}

class MessagesGetHistory(
    val peer: TlObject,
    val offsetId: Int = 0,
    val offsetDate: Int = 0,
    val addOffset: Int = 0,
    val limit: Int = 10,
    val maxId: Int = 0,
    val minId: Int = 0,
    val hash: Long = 0,
) : TlObject {
    override val tlId: Int = ApiIds.MESSAGES_GET_HISTORY
    override fun writeTo(w: TlWriter) {
        w.writeObject(peer); w.writeInt(offsetId); w.writeInt(offsetDate); w.writeInt(addOffset)
        w.writeInt(limit); w.writeInt(maxId); w.writeInt(minId); w.writeLong(hash)
    }
}

class ContactsResolveUsername(val username: String, val referer: String? = null) : TlObject {
    override val tlId: Int = ApiIds.CONTACTS_RESOLVE_USERNAME
    override fun writeTo(w: TlWriter) {
        val flags = if (referer != null) 1 else 0
        w.writeInt(flags); w.writeString(username)
        if (referer != null) w.writeString(referer)
    }
}

data class ResolvedChannel(val id: Long, val accessHash: Long)

object ResolveUsernameResult {
    fun parseChannel(response: ByteArray): ResolvedChannel? {
        val r = TlReader(response)
        val ctor = r.readInt()
        require(ctor == ApiIds.CONTACTS_RESOLVED_PEER) { "expected contacts.resolvedPeer, got 0x${ctor.toUInt().toString(16)}" }
        val peerCtor = r.readInt()
        val peerId = r.readLong()
        val chatsN = r.readVectorRaw()
        for (i in 0 until chatsN) {
            val chatCtor = r.readInt()
            if (chatCtor == ApiIds.CHANNEL) {
                val flags = r.readInt()
                val flags2 = r.readInt()
                val id = r.readLong()
                val hasAccessHash = (flags and (1 shl 13)) != 0
                val accessHash = if (hasAccessHash) r.readLong() else 0L
                if (id == peerId || peerCtor == ApiIds.PEER_CHANNEL) return ResolvedChannel(id, accessHash)
                return ResolvedChannel(id, accessHash)
            }
            return null
        }
        return null
    }
}

class InputChannel(val channelId: Long, val accessHash: Long) : TlObject {
    override val tlId: Int = ApiIds.INPUT_CHANNEL
    override fun writeTo(w: TlWriter) { w.writeLong(channelId); w.writeLong(accessHash) }
}
class InputChannelEmpty : TlObject {
    override val tlId: Int = ApiIds.INPUT_CHANNEL_EMPTY
    override fun writeTo(w: TlWriter) {}
}

class MessagesGetMessages(val ids: List<TlObject>) : TlObject {
    override val tlId: Int = ApiIds.MESSAGES_GET_MESSAGES
    override fun writeTo(w: TlWriter) {
        w.writeInt(0x1cb5c415.toInt()); w.writeInt(ids.size)
        for (id in ids) w.writeObject(id)
    }
}

class ChannelsGetMessages(val channel: TlObject, val ids: List<TlObject>) : TlObject {
    override val tlId: Int = ApiIds.CHANNELS_GET_MESSAGES
    override fun writeTo(w: TlWriter) {
        w.writeObject(channel)
        w.writeInt(0x1cb5c415.toInt()); w.writeInt(ids.size)
        for (id in ids) w.writeObject(id)
    }
}

data class MessageMediaRef(val messageId: Int, val document: DocumentRef?, val photo: PhotoRef?)

object GetMessagesResult {
    fun parse(response: ByteArray): List<MessageMediaRef> {
        val r = TlReader(response)
        val envelope = r.readInt()
        when (envelope) {
            ApiIds.MESSAGES_MESSAGES -> {}
            ApiIds.MESSAGES_MESSAGES_SLICE -> {
                val flags = r.readInt(); r.readInt()
                if (flags and 1 != 0) r.readInt()
                if (flags and 4 != 0) r.readInt()
                if (flags and 8 != 0) skipSearchFlood(r)
            }
            ApiIds.MESSAGES_CHANNEL_MESSAGES -> {
                val flags = r.readInt(); r.readInt(); r.readInt()
                if (flags and 4 != 0) r.readInt()
            }
            ApiIds.MESSAGES_MESSAGES_NOT_MODIFIED -> return emptyList()
            else -> error("unknown envelope 0x${envelope.toUInt().toString(16)}")
        }
        val n = r.readVectorRaw()
        val results = ArrayList<MessageMediaRef>(n)
        val msgBoundary = intArrayOf(ApiIds.MESSAGE, ApiIds.MESSAGE_EMPTY, ApiIds.MESSAGE_SERVICE)
        var msgStart = r.position
        repeat(n) {
            val nextStart = findNextMessageStart(response, msgStart + 1, msgBoundary)
            val end = nextStart ?: response.size
            val ref = scanMessageForMedia(response, msgStart, end)
            if (ref != null) results.add(ref)
            msgStart = end
        }
        return results
    }

    private fun findNextMessageStart(buf: ByteArray, from: Int, tags: IntArray): Int? {
        var i = from
        while (i + 4 <= buf.size) {
            val v = readLeInt(buf, i)
            if (tags.any { it == v }) return i
            i++
        }
        return null
    }

    private fun scanMessageForMedia(buf: ByteArray, start: Int, end: Int): MessageMediaRef? {
        if (start + 8 > end) return null
        val ctor = readLeInt(buf, start)
        if (ctor == ApiIds.MESSAGE_EMPTY) return null
        val flagsOff = start + 4
        val idOff = flagsOff + 4
        val msgId = readLeInt(buf, idOff)
        var i = start + 4
        while (i + 4 <= end) {
            val v = readLeInt(buf, i)
            if (v == ApiIds.MESSAGE_MEDIA_DOCUMENT || v == ApiIds.MESSAGE_MEDIA_PHOTO) {
                val r = TlReader(buf, i + 4)
                try {
                    val flags = r.readInt()
                    val res = if (v == ApiIds.MESSAGE_MEDIA_DOCUMENT) {
                        if (flags and (1 shl 4) != 0) r.readInt()
                        val doc = DocumentDecoder.read(r)
                        MessageMediaRef(msgId, doc, null)
                    } else {
                        val photo = PhotoDecoder.read(r)
                        MessageMediaRef(msgId, null, photo)
                    }
                    return res
                } catch (_: Throwable) {
                }
            }
            i++
        }
        return MessageMediaRef(msgId, null, null)
    }

    private fun skipSearchFlood(r: TlReader) {
        r.readInt(); r.readInt(); r.readInt(); r.readBool(); r.readInt(); r.readInt(); r.readInt()
    }

    private fun readLeInt(b: ByteArray, i: Int): Int =
        (b[i].toInt() and 0xff) or ((b[i + 1].toInt() and 0xff) shl 8) or
        ((b[i + 2].toInt() and 0xff) shl 16) or ((b[i + 3].toInt() and 0xff) shl 24)
}
