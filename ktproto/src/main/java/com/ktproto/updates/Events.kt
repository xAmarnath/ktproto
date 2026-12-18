package com.ktproto.updates

import com.ktproto.api.ApiIds
import com.ktproto.tl.TlReader

sealed class Event {
    data class NewMessage(val id: Int, val fromId: Long, val peerId: Long, val message: String, val date: Int, val isChannel: Boolean) : Event()
    data class EditMessage(val id: Int, val peerId: Long, val message: String, val date: Int, val isChannel: Boolean) : Event()
    data class DeleteMessages(val ids: IntArray, val channelId: Long?) : Event()
    data class InlineQuery(val queryId: Long, val userId: Long, val query: String, val offset: String) : Event()
    data class ChosenInline(val userId: Long, val queryId: Long, val resultId: String) : Event()
    data class CallbackQuery(val queryId: Long, val userId: Long, val peerId: Long, val messageId: Int, val data: ByteArray?) : Event()
    data class InlineCallbackQuery(val queryId: Long, val userId: Long, val msgId: Long, val data: ByteArray?) : Event()
    data class ChannelParticipant(val channelId: Long, val userId: Long, val date: Int) : Event()
    data class JoinRequest(val peerId: Long) : Event()
    data class Raw(val constructorId: Int, val body: ByteArray) : Event()
}

object EventParser {
    fun parseUpdatesEnvelope(body: ByteArray): List<Event> {
        val r = TlReader(body)
        val ctor = r.readInt()
        return when (ctor) {
            ApiIds.UPDATES -> parseFullUpdates(r)
            ApiIds.UPDATES_COMBINED -> parseFullUpdates(r)
            ApiIds.UPDATE_SHORT -> {
                val single = parseSingleUpdate(r) ?: return emptyList()
                listOf(single)
            }
            ApiIds.UPDATE_SHORT_MESSAGE -> listOf(parseShortMessage(r, isChat = false))
            ApiIds.UPDATE_SHORT_CHAT_MESSAGE -> listOf(parseShortMessage(r, isChat = true))
            ApiIds.UPDATE_SHORT_SENT_MESSAGE -> emptyList()
            ApiIds.UPDATES_TOO_LONG -> emptyList()
            else -> listOf(Event.Raw(ctor, body))
        }
    }

    private fun parseFullUpdates(r: TlReader): List<Event> {
        val out = ArrayList<Event>()
        val n = r.readVectorRaw()
        repeat(n) {
            parseSingleUpdate(r)?.let { out.add(it) }
        }
        return out
    }

    private fun parseSingleUpdate(r: TlReader): Event? {
        val ctor = r.readInt()
        return when (ctor) {
            ApiIds.UPDATE_NEW_MESSAGE -> readNewMessage(r, channel = false)
            ApiIds.UPDATE_NEW_CHANNEL_MESSAGE -> readNewMessage(r, channel = true)
            ApiIds.UPDATE_EDIT_MESSAGE -> readEditMessage(r, channel = false)
            ApiIds.UPDATE_EDIT_CHANNEL_MESSAGE -> readEditMessage(r, channel = true)
            ApiIds.UPDATE_DELETE_MESSAGES -> readDeleteMessages(r, channel = false)
            ApiIds.UPDATE_DELETE_CHANNEL_MESSAGES -> readDeleteMessages(r, channel = true)
            ApiIds.UPDATE_BOT_INLINE_QUERY -> readInlineQuery(r)
            ApiIds.UPDATE_BOT_INLINE_SEND -> readChosenInline(r)
            ApiIds.UPDATE_BOT_CALLBACK_QUERY -> readCallback(r)
            ApiIds.UPDATE_INLINE_BOT_CALLBACK_QUERY -> readInlineCallback(r)
            ApiIds.UPDATE_CHANNEL_PARTICIPANT -> readChannelParticipant(r)
            ApiIds.UPDATE_PENDING_JOIN_REQUESTS -> readJoinRequest(r)
            ApiIds.UPDATE_BOT_CHAT_INVITE_REQUESTER -> readJoinRequest(r)
            else -> Event.Raw(ctor, r.rest())
        }
    }

    private fun readNewMessage(r: TlReader, channel: Boolean): Event? {
        val msgCtor = r.readInt()
        val flags = r.readInt()
        val id = r.readInt()
        val fromId = if (flags and (1 shl 8) != 0) skipPeerReturnId(r) else 0L
        val peerId = skipPeerReturnId(r)
        val savedFromChat = if (flags and (1 shl 4) != 0) { skipPeerReturnId(r); 0L } else 0L
        val fwdFrom = if (flags and (1 shl 2) != 0) { r.readInt(); r.readInt() } else 0
        val viaBotId = if (flags and (1 shl 11) != 0) r.readLong() else 0L
        val replyTo = if (flags and (1 shl 3) != 0) { r.readInt(); r.readInt() } else 0
        val date = r.readInt()
        val text = r.readString()
        return Event.NewMessage(id, fromId, peerId, text, date, channel)
    }

    private fun readEditMessage(r: TlReader, channel: Boolean): Event? {
        val msgCtor = r.readInt()
        val flags = r.readInt()
        val id = r.readInt()
        val fromId = if (flags and (1 shl 8) != 0) skipPeerReturnId(r) else 0L
        val peerId = skipPeerReturnId(r)
        val savedFromChat = if (flags and (1 shl 4) != 0) skipPeerReturnId(r) else 0L
        val date = r.readInt()
        val text = r.readString()
        return Event.EditMessage(id, peerId, text, date, channel)
    }

    private fun readDeleteMessages(r: TlReader, channel: Boolean): Event {
        val ids = r.readIntVector()
        val chanId = if (channel) r.readLong() else null
        if (!channel) { r.readInt(); r.readInt() }
        return Event.DeleteMessages(ids, chanId)
    }

    private fun readInlineQuery(r: TlReader): Event {
        val flags = r.readInt()
        val queryId = r.readLong()
        val userId = r.readLong()
        val query = r.readString()
        if (flags and 1 != 0) { r.readInt(); r.readInt(); r.readDouble() }
        val offset = r.readString()
        if (flags and 2 != 0) { r.readInt() }
        return Event.InlineQuery(queryId, userId, query, offset)
    }
    private fun readChosenInline(r: TlReader): Event {
        val flags = r.readInt()
        val userId = r.readLong()
        val query = r.readString()
        if (flags and 1 != 0) { r.readInt(); r.readInt(); r.readDouble() }
        val resultId = r.readString()
        if (flags and 2 != 0) { r.readInt() }
        return Event.ChosenInline(userId, 0L, resultId)
    }
    private fun readCallback(r: TlReader): Event {
        val flags = r.readInt()
        val queryId = r.readLong()
        val userId = r.readLong()
        val peerId = skipPeerReturnId(r)
        val msgId = r.readInt()
        r.readLong()
        val data = if (flags and 1 != 0) r.readBytes() else null
        if (flags and 2 != 0) r.readString()
        return Event.CallbackQuery(queryId, userId, peerId, msgId, data)
    }
    private fun readInlineCallback(r: TlReader): Event {
        val flags = r.readInt()
        val queryId = r.readLong()
        val userId = r.readLong()
        val msgIdCtor = r.readInt(); r.readLong(); r.readLong()
        r.readLong()
        val data = if (flags and 1 != 0) r.readBytes() else null
        if (flags and 2 != 0) r.readString()
        return Event.InlineCallbackQuery(queryId, userId, 0L, data)
    }
    private fun readChannelParticipant(r: TlReader): Event {
        val flags = r.readInt()
        val channelId = r.readLong()
        val date = r.readInt()
        val actorId = r.readLong()
        val userId = r.readLong()
        return Event.ChannelParticipant(channelId, userId, date)
    }
    private fun readJoinRequest(r: TlReader): Event {
        return Event.JoinRequest(0L)
    }

    private fun skipPeerReturnId(r: TlReader): Long {
        val ctor = r.readInt()
        return r.readLong()
    }

    private fun parseShortMessage(r: TlReader, isChat: Boolean): Event {
        val flags = r.readInt()
        val id = r.readInt()
        val fromOrChatOwner = r.readLong()
        val peer = if (isChat) r.readLong() else fromOrChatOwner
        val fromId = if (isChat) fromOrChatOwner else fromOrChatOwner
        val message = r.readString()
        val pts = r.readInt()
        val ptsCount = r.readInt()
        val date = r.readInt()
        return Event.NewMessage(id, fromId, peer, message, date, isChannel = false)
    }
}
