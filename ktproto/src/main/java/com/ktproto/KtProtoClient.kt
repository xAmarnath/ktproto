package com.ktproto

import com.ktproto.api.ApiIds
import com.ktproto.api.AuthExportAuthorization
import com.ktproto.api.AuthImportAuthorization
import com.ktproto.api.AuthImportBotAuthorization
import com.ktproto.api.ChannelsGetMessages
import com.ktproto.api.DocumentRef
import com.ktproto.api.GetMessagesResult
import com.ktproto.api.HelpGetConfig
import com.ktproto.api.InitConnection
import com.ktproto.api.InputChannel
import com.ktproto.api.InputDocumentFileLocation
import com.ktproto.api.InputFileLocation
import com.ktproto.api.InputMessageID
import com.ktproto.api.InputUserSelf
import com.ktproto.api.InvokeWithLayer
import com.ktproto.api.MessageMediaRef
import com.ktproto.api.MessagesGetMessages
import com.ktproto.api.MigrateException
import com.ktproto.api.Peer
import com.ktproto.api.PeerKind
import com.ktproto.api.PhotoRef
import com.ktproto.api.Rpc
import com.ktproto.api.UploadGetFile
import com.ktproto.api.UsersGetFullUser
import com.ktproto.api.UsersGetUsers
import com.ktproto.cache.CacheStore
import com.ktproto.cache.InMemoryCacheStore
import com.ktproto.cache.PeerCache
import com.ktproto.mtproto.AuthKey
import com.ktproto.mtproto.Connection
import com.ktproto.mtproto.ConnectionConfig
import com.ktproto.net.DcAddress
import com.ktproto.net.Dcs
import com.ktproto.session.StringSession
import com.ktproto.tl.MtSchema
import com.ktproto.tl.TlObject
import com.ktproto.tl.TlReader
import com.ktproto.tl.TlWriter
import com.ktproto.tl.marshal
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class KtProtoConfig(
    val apiId: Int,
    val apiHash: String,
    val deviceModel: String = "Android TV",
    val systemVersion: String = "Android 14",
    val appVersion: String = "1.0",
    val systemLangCode: String = "en",
    val langPack: String = "",
    val langCode: String = "en",
    val defaultDcId: Int = 2,
    val mediaConnectionPoolSize: Int = 8,
    val maxFloodWaitSec: Int = 60,
    val session: String? = null,
    val cacheStore: CacheStore = InMemoryCacheStore(),
)

class KtProtoClient(val config: KtProtoConfig) {
    val cache: PeerCache = PeerCache(config.cacheStore)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var mainDcId: Int = config.defaultDcId
    private val mainMutex = Mutex()
    @Volatile private var main: Connection? = null
    private val mainRpcRef = AtomicInteger(0)
    private val mediaPools = ConcurrentHashMap<Int, MediaPool>()

    private val _events = MutableSharedFlow<ByteArray>(replay = 0, extraBufferCapacity = 256)
    val rawUpdates: SharedFlow<ByteArray> = _events.asSharedFlow()

    init { MtSchema.register() }

    suspend fun start(): String {
        val existing = config.session
        val dcAddr: DcAddress
        val authKey: AuthKey?
        val salt: Long

        if (existing != null && existing.isNotEmpty()) {
            val s = StringSession.decode(existing)
            mainDcId = s.dcId
            dcAddr = Dcs.parse(s.ipAddr, s.dcId)
            authKey = if (s.authKey.size == 256) AuthKey(s.authKey) else null
            salt = 0L
        } else {
            dcAddr = Dcs.prod(mainDcId)
            authKey = null
            salt = 0L
        }

        val conn = openConnection(dcAddr, authKey, salt, isMain = true)
        conn.onReconnected = { c -> try { invokeInitConnection(c, HelpGetConfig().marshal()) } catch (_: Throwable) {} }
        main = conn
        invokeInitConnection(conn, HelpGetConfig().marshal())
        forwardUpdates(conn)
        return exportSessionString()
    }

    suspend fun stop() {
        main?.close(); main = null
        mediaPools.values.forEach { it.close() }
        mediaPools.clear()
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    internal fun forceKillMainTransport() { main?.forceKillTransport() }

    suspend fun callRawOnMain(body: ByteArray): ByteArray = callOnMainWithMigration(body)

    suspend fun warmMediaPool(dcId: Int = mainDcId): Int {
        val pool = mediaPools.getOrPut(dcId) { MediaPool(dcId, config.mediaConnectionPoolSize, this) }
        pool.warm()
        return pool.size
    }

    fun exportSessionString(): String {
        val conn = main ?: return ""
        val key = conn.authKey ?: return ""
        return StringSession(
            authKey = key.key, authKeyHash = key.hash.copyOfRange(0, 8),
            dcId = mainDcId, ipAddr = conn.address.ipAddr(), appId = config.apiId,
        ).encode()
    }

    private fun forwardUpdates(conn: Connection) {
        scope.launch { conn.rawUpdates.collect { _events.emit(it) } }
    }

    private suspend fun openConnection(addr: DcAddress, key: AuthKey?, salt: Long, isMain: Boolean): Connection {
        val cfg = ConnectionConfig(
            address = addr,
            maxFloodWaitSec = config.maxFloodWaitSec,
        )
        val c = Connection(cfg, key, salt, scope)
        c.connect(performHandshakeIfNeeded = true, dcIdForHandshake = addr.id)
        return c
    }

    private suspend fun invokeInitConnection(conn: Connection, innerQuery: ByteArray): ByteArray {
        val init = InitConnection(
            apiId = config.apiId,
            deviceModel = config.deviceModel, systemVersion = config.systemVersion,
            appVersion = config.appVersion, systemLangCode = config.systemLangCode,
            langPack = config.langPack, langCode = config.langCode,
            query = innerQuery,
        )
        val wrapped = InvokeWithLayer(ApiIds.LAYER, init.marshal())
        return Rpc(conn, config.maxFloodWaitSec).call(wrapped)
    }

    suspend fun signInBot(botToken: String) {
        val body = AuthImportBotAuthorization(
            flags = 0, apiId = config.apiId,
            apiHash = config.apiHash, botAuthToken = botToken,
        ).marshal()
        callOnMainWithMigration(body)
    }

    suspend fun resolveChannel(username: String): com.ktproto.api.ResolvedChannel? {
        val body = com.ktproto.api.ContactsResolveUsername(username).marshal()
        val resp = callOnMainWithMigration(body)
        val ch = com.ktproto.api.ResolveUsernameResult.parseChannel(resp) ?: return null
        cache.putChannelAccessHash(ch.id, ch.accessHash)
        return ch
    }

    suspend fun getMe(): UserBrief {
        val req = UsersGetUsers(listOf(InputUserSelf())).marshal()
        val resp = callOnMainWithMigration(req)
        val r = TlReader(resp)
        val vec = r.readInt()
        require(vec == 0x1cb5c415.toInt()) { "expected vector, got 0x${vec.toUInt().toString(16)}" }
        val n = r.readInt()
        require(n >= 1) { "empty users result" }
        val ctor = r.readInt()
        return if (ctor == ApiIds.USER) UserBrief.readFromUser(r) else error("expected user, got 0x${ctor.toUInt().toString(16)}")
    }

    private suspend fun callOnMainWithMigration(body: ByteArray): ByteArray {
        var attempts = 0
        while (true) {
            val conn = main ?: error("client not started")
            try {
                return Rpc(conn, config.maxFloodWaitSec).callRaw(body)
            } catch (e: MigrateException) {
                attempts++
                if (attempts > 3) throw e
                println("main dc migrate: ${e.messageText} -> switching main to DC ${e.targetDc}")
                migrateMain(e.targetDc)
            }
        }
    }

    private suspend fun migrateMain(targetDc: Int) = mainMutex.withLock {
        main?.close()
        mainDcId = targetDc
        val addr = Dcs.prod(targetDc)
        val cfg = ConnectionConfig(address = addr, maxFloodWaitSec = config.maxFloodWaitSec)
        val c = Connection(cfg, null, 0L, scope)
        c.onReconnected = { conn -> try { invokeInitConnection(conn, HelpGetConfig().marshal()) } catch (_: Throwable) {} }
        c.connect(performHandshakeIfNeeded = true, dcIdForHandshake = targetDc)
        invokeInitConnection(c, HelpGetConfig().marshal())
        main = c
        forwardUpdates(c)
    }

    suspend fun getMessages(peer: Peer, channelAccessHash: Long? = null, ids: List<Int>): List<MessageMediaRef> {
        val conn = main ?: error("client not started")
        val messages = ids.map { InputMessageID(it) }
        val body = when (peer.kind) {
            PeerKind.CHANNEL -> {
                val hash = channelAccessHash ?: cache.getChannelAccessHash(peer.id)
                    ?: error("channel access hash unknown for ${peer.id}; pass it explicitly or cache it first")
                if (channelAccessHash != null) cache.putChannelAccessHash(peer.id, hash)
                ChannelsGetMessages(InputChannel(peer.id, hash), messages).marshal()
            }
            PeerKind.USER, PeerKind.CHAT -> MessagesGetMessages(messages).marshal()
        }
        val resp = Rpc(conn, config.maxFloodWaitSec).callRaw(body)
        val refs = GetMessagesResult.parse(resp)
        for (m in refs) {
            m.document?.let { cache.putDocument(peer.marker, m.messageId, it) }
            m.photo?.let { cache.putPhoto(peer.marker, m.messageId, it) }
        }
        return refs
    }

    suspend fun getMessageById(peer: Peer, id: Int, channelAccessHash: Long? = null): MessageMediaRef? {
        return getMessages(peer, channelAccessHash, listOf(id)).firstOrNull()
    }

    suspend fun resolveDocument(peer: Peer, msgId: Int, channelAccessHash: Long? = null): DocumentRef? {
        cache.getDocument(peer.marker, msgId)?.let { return it }
        val fetched = getMessageById(peer, msgId, channelAccessHash) ?: return null
        return fetched.document
    }

    suspend fun resolvePhoto(peer: Peer, msgId: Int, channelAccessHash: Long? = null): PhotoRef? {
        cache.getPhoto(peer.marker, msgId)?.let { return it }
        val fetched = getMessageById(peer, msgId, channelAccessHash) ?: return null
        return fetched.photo
    }

    fun streamMessageDocument(peer: Peer, msgId: Int, chunk: Int = 512 * 1024, channelAccessHash: Long? = null): Flow<ByteArray> =
        kotlinx.coroutines.flow.flow {
            val doc = resolveDocument(peer, msgId, channelAccessHash) ?: error("no document at msg $msgId")
            val loc = InputDocumentFileLocation(doc.id, doc.accessHash, doc.fileReference, "")
            emitAll(streamFile(loc, doc.size, doc.dcId, chunk))
        }

    suspend fun getFilePart(location: InputFileLocation, offset: Long, limit: Int, dcId: Int = mainDcId): FilePart {
        require(limit % 4096 == 0) { "limit must be multiple of 4096" }
        require(offset % 4096 == 0L) { "offset must be multiple of 4096" }
        val pooled = mediaConnection(dcId)
        val body = UploadGetFile(precise = true, cdnSupported = false, location = location, offset = offset, limit = limit).marshal()
        val resp = try {
            try { Rpc(pooled.conn, config.maxFloodWaitSec).callRaw(body) } finally { pooled.close() }
        } catch (e: MigrateException) {
            val migrated = mediaConnection(e.targetDc)
            try { Rpc(migrated.conn, config.maxFloodWaitSec).callRaw(body) } finally { migrated.close() }
        }
        val r = TlReader(resp)
        val ctor = r.readInt()
        require(ctor == ApiIds.UPLOAD_FILE) { "expected upload.file, got 0x${ctor.toUInt().toString(16)}" }
        val type = r.readInt()
        val mtime = r.readInt()
        val bytes = r.readBytes()
        return FilePart(fileType = type, mtime = mtime, bytes = bytes)
    }

    fun streamFile(
        location: InputFileLocation,
        totalSize: Long,
        dcId: Int = mainDcId,
        chunk: Int = 512 * 1024,
        parallelism: Int = config.mediaConnectionPoolSize,
    ): Flow<ByteArray> = kotlinx.coroutines.flow.flow {
        val slots = kotlinx.coroutines.channels.Channel<Deferred<FilePart>>(capacity = parallelism)
        var nextOffset = 0L
        val done = kotlinx.coroutines.CompletableDeferred<Unit>()
        val producerJob = scope.launch {
            try {
                while (nextOffset < totalSize) {
                    val off = nextOffset
                    val d = scope.async { getFilePart(location, off, chunk, dcId) }
                    slots.send(d)
                    nextOffset += chunk
                }
                slots.close()
            } catch (t: Throwable) { slots.close(t) }
        }
        try {
            for (d in slots) {
                val part = d.await()
                if (part.bytes.isEmpty()) break
                emit(part.bytes)
                if (part.bytes.size < chunk) break
            }
        } finally { producerJob.cancel() }
    }

    private suspend fun mediaConnection(dcId: Int): PooledConnection {
        val pool = mediaPools.getOrPut(dcId) { MediaPool(dcId, config.mediaConnectionPoolSize, this) }
        return pool.acquire()
    }

    private val crossDcAuthMutex = Mutex()
    private val crossDcAuthKeys = ConcurrentHashMap<Int, AuthKey>()

    internal suspend fun openMediaConnection(dcId: Int): Connection {
        val mainConn = main ?: error("main connection not ready")
        val mainDc = mainDcId
        val addr = Dcs.prod(dcId)
        if (dcId == mainDc) {
            val c = Connection(ConnectionConfig(address = addr, maxFloodWaitSec = config.maxFloodWaitSec), mainConn.authKey, mainConn.session.serverSalt(), scope)
            c.onReconnected = { conn -> try { invokeInitConnection(conn, HelpGetConfig().marshal()) } catch (_: Throwable) {} }
            c.connect(performHandshakeIfNeeded = false)
            invokeInitConnection(c, HelpGetConfig().marshal())
            return c
        }
        val existingKey = crossDcAuthKeys[dcId]
        if (existingKey != null) {
            val c = Connection(ConnectionConfig(address = addr, maxFloodWaitSec = config.maxFloodWaitSec), existingKey, 0L, scope)
            c.onReconnected = { conn -> try { invokeInitConnection(conn, HelpGetConfig().marshal()) } catch (_: Throwable) {} }
            c.connect(performHandshakeIfNeeded = false)
            invokeInitConnection(c, HelpGetConfig().marshal())
            return c
        }
        return crossDcAuthMutex.withLock {
            crossDcAuthKeys[dcId]?.let { key ->
                val c = Connection(ConnectionConfig(address = addr, maxFloodWaitSec = config.maxFloodWaitSec), key, 0L, scope)
                c.onReconnected = { conn -> try { invokeInitConnection(conn, HelpGetConfig().marshal()) } catch (_: Throwable) {} }
                c.connect(performHandshakeIfNeeded = false)
                invokeInitConnection(c, HelpGetConfig().marshal())
                return@withLock c
            }
            val exported = Rpc(mainConn, config.maxFloodWaitSec).call(AuthExportAuthorization(dcId))
            val r = TlReader(exported)
            val ctor = r.readInt()
            require(ctor == ApiIds.AUTH_EXPORTED_AUTHORIZATION) { "expected auth.exportedAuthorization" }
            val id = r.readLong(); val bytes = r.readBytes()
            val c = Connection(ConnectionConfig(address = addr, maxFloodWaitSec = config.maxFloodWaitSec), null, 0L, scope)
            val importBody = AuthImportAuthorization(id, bytes).marshal()
            c.onReconnected = { conn -> try { invokeInitConnection(conn, importBody) } catch (_: Throwable) {} }
            c.connect(performHandshakeIfNeeded = true, dcIdForHandshake = dcId)
            invokeInitConnection(c, importBody)
            c.authKey?.let { crossDcAuthKeys[dcId] = it }
            c
        }
    }
}

data class FilePart(val fileType: Int, val mtime: Int, val bytes: ByteArray)

data class UserBrief(
    val id: Long, val accessHash: Long,
    val firstName: String?, val lastName: String?, val username: String?,
    val phone: String?, val isBot: Boolean,
) {
    companion object {
        fun readFromUser(r: TlReader): UserBrief {
            val flags = r.readInt()
            val flags2 = r.readInt()
            val id = r.readLong()
            val hasAccessHash = (flags and (1 shl 0)) != 0
            val hasFirstName = (flags and (1 shl 1)) != 0
            val hasLastName = (flags and (1 shl 2)) != 0
            val hasUsername = (flags and (1 shl 3)) != 0
            val hasPhone = (flags and (1 shl 4)) != 0
            val isBot = (flags and (1 shl 14)) != 0
            val accessHash = if (hasAccessHash) r.readLong() else 0L
            val firstName = if (hasFirstName) r.readString() else null
            val lastName = if (hasLastName) r.readString() else null
            val username = if (hasUsername) r.readString() else null
            val phone = if (hasPhone) r.readString() else null
            return UserBrief(id, accessHash, firstName, lastName, username, phone, isBot)
        }
    }
}

internal class MediaPool(val dcId: Int, val size: Int, val client: KtProtoClient) {
    private val slots = ArrayList<Connection>(size)
    private val inFlight = IntArray(size)
    private val mutex = Mutex()

    suspend fun warm() = mutex.withLock {
        if (slots.isEmpty()) {
            val opened = kotlinx.coroutines.coroutineScope {
                val deferreds = (1..size).map { async { client.openMediaConnection(dcId) } }
                deferreds.map { it.await() }
            }
            slots.addAll(opened)
        }
    }

    suspend fun acquire(): PooledConnection {
        mutex.withLock {
            if (slots.isEmpty()) {
                repeat(size) { slots.add(client.openMediaConnection(dcId)) }
            }
        }
        var pick = 0
        var min = Int.MAX_VALUE
        synchronized(inFlight) {
            for (i in 0 until size) if (inFlight[i] < min) { min = inFlight[i]; pick = i }
            inFlight[pick]++
        }
        return PooledConnection(this, pick, slots[pick])
    }

    internal fun release(idx: Int) { synchronized(inFlight) { if (inFlight[idx] > 0) inFlight[idx]-- } }

    fun close() { slots.forEach { it.close() }; slots.clear() }
}

internal class PooledConnection(private val pool: MediaPool, private val idx: Int, val conn: Connection) : AutoCloseable {
    override fun close() { pool.release(idx) }
}
