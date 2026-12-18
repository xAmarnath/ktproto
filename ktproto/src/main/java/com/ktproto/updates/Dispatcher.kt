package com.ktproto.updates

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch

typealias EventHandler<T> = suspend (T) -> Unit

class Dispatcher(private val raw: SharedFlow<ByteArray>, private val scope: CoroutineScope) {
    val onNewMessage: MutableList<EventHandler<Event.NewMessage>> = mutableListOf()
    val onEditMessage: MutableList<EventHandler<Event.EditMessage>> = mutableListOf()
    val onDeleteMessages: MutableList<EventHandler<Event.DeleteMessages>> = mutableListOf()
    val onInlineQuery: MutableList<EventHandler<Event.InlineQuery>> = mutableListOf()
    val onChosenInline: MutableList<EventHandler<Event.ChosenInline>> = mutableListOf()
    val onCallback: MutableList<EventHandler<Event.CallbackQuery>> = mutableListOf()
    val onInlineCallback: MutableList<EventHandler<Event.InlineCallbackQuery>> = mutableListOf()
    val onChannelParticipant: MutableList<EventHandler<Event.ChannelParticipant>> = mutableListOf()
    val onJoinRequest: MutableList<EventHandler<Event.JoinRequest>> = mutableListOf()
    val onRaw: MutableList<EventHandler<Event.Raw>> = mutableListOf()

    fun start() {
        scope.launch(Dispatchers.IO) {
            raw.collect { bytes ->
                if (bytes.isEmpty()) return@collect
                val events = try { EventParser.parseUpdatesEnvelope(bytes) } catch (_: Exception) { return@collect }
                for (ev in events) dispatch(ev)
            }
        }
    }

    private suspend fun dispatch(ev: Event) {
        when (ev) {
            is Event.NewMessage -> onNewMessage.forEach { it(ev) }
            is Event.EditMessage -> onEditMessage.forEach { it(ev) }
            is Event.DeleteMessages -> onDeleteMessages.forEach { it(ev) }
            is Event.InlineQuery -> onInlineQuery.forEach { it(ev) }
            is Event.ChosenInline -> onChosenInline.forEach { it(ev) }
            is Event.CallbackQuery -> onCallback.forEach { it(ev) }
            is Event.InlineCallbackQuery -> onInlineCallback.forEach { it(ev) }
            is Event.ChannelParticipant -> onChannelParticipant.forEach { it(ev) }
            is Event.JoinRequest -> onJoinRequest.forEach { it(ev) }
            is Event.Raw -> onRaw.forEach { it(ev) }
        }
    }
}
