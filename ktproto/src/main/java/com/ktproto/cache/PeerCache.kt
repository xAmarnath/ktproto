package com.ktproto.cache

import com.ktproto.api.DocumentRef
import com.ktproto.api.PhotoRef
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

interface CacheStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
    fun keys(): Set<String>
}

class InMemoryCacheStore : CacheStore {
    private val map = ConcurrentHashMap<String, String>()
    override fun getString(key: String): String? = map[key]
    override fun putString(key: String, value: String) { map[key] = value }
    override fun remove(key: String) { map.remove(key) }
    override fun keys(): Set<String> = map.keys.toSet()
}

class PeerCache(private val store: CacheStore) {
    private val channelAccess = ConcurrentHashMap<Long, Long>()
    private val documents = ConcurrentHashMap<String, DocumentRef>()
    private val photos = ConcurrentHashMap<String, PhotoRef>()

    init { loadFromStore() }

    fun putChannelAccessHash(channelId: Long, accessHash: Long) {
        channelAccess[channelId] = accessHash
        store.putString(CH_KEY_PREFIX + channelId, accessHash.toString())
    }
    fun getChannelAccessHash(channelId: Long): Long? = channelAccess[channelId]

    fun putDocument(peerMarker: String, msgId: Int, doc: DocumentRef) {
        val k = docKey(peerMarker, msgId)
        documents[k] = doc
        store.putString(DOC_KEY_PREFIX + k, encodeDoc(doc))
    }
    fun getDocument(peerMarker: String, msgId: Int): DocumentRef? = documents[docKey(peerMarker, msgId)]

    fun putPhoto(peerMarker: String, msgId: Int, photo: PhotoRef) {
        val k = docKey(peerMarker, msgId)
        photos[k] = photo
        store.putString(PHOTO_KEY_PREFIX + k, encodePhoto(photo))
    }
    fun getPhoto(peerMarker: String, msgId: Int): PhotoRef? = photos[docKey(peerMarker, msgId)]

    fun invalidateMessage(peerMarker: String, msgId: Int) {
        val k = docKey(peerMarker, msgId)
        documents.remove(k); photos.remove(k)
        store.remove(DOC_KEY_PREFIX + k); store.remove(PHOTO_KEY_PREFIX + k)
    }

    fun clear() {
        for (k in store.keys()) if (k.startsWith(CH_KEY_PREFIX) || k.startsWith(DOC_KEY_PREFIX) || k.startsWith(PHOTO_KEY_PREFIX)) store.remove(k)
        channelAccess.clear(); documents.clear(); photos.clear()
    }

    private fun loadFromStore() {
        for (k in store.keys()) {
            val v = store.getString(k) ?: continue
            when {
                k.startsWith(CH_KEY_PREFIX) -> {
                    val id = k.removePrefix(CH_KEY_PREFIX).toLongOrNull() ?: continue
                    val hash = v.toLongOrNull() ?: continue
                    channelAccess[id] = hash
                }
                k.startsWith(DOC_KEY_PREFIX) -> {
                    val kk = k.removePrefix(DOC_KEY_PREFIX)
                    val doc = try { decodeDoc(v) } catch (_: Exception) { continue }
                    documents[kk] = doc
                }
                k.startsWith(PHOTO_KEY_PREFIX) -> {
                    val kk = k.removePrefix(PHOTO_KEY_PREFIX)
                    val photo = try { decodePhoto(v) } catch (_: Exception) { continue }
                    photos[kk] = photo
                }
            }
        }
    }

    private fun encodeDoc(d: DocumentRef): String {
        val sb = StringBuilder()
        sb.append(d.id).append('|').append(d.accessHash).append('|')
        sb.append(Base64.getEncoder().encodeToString(d.fileReference)).append('|')
        sb.append(d.date).append('|').append(escape(d.mimeType)).append('|')
        sb.append(d.size).append('|').append(d.dcId).append('|')
        sb.append(d.thumbSizes.joinToString(",") { escape(it) })
        return sb.toString()
    }
    private fun decodeDoc(s: String): DocumentRef {
        val parts = s.split('|')
        val ts = if (parts.size > 7 && parts[7].isNotEmpty()) parts[7].split(',').map { unescape(it) } else emptyList()
        return DocumentRef(
            id = parts[0].toLong(),
            accessHash = parts[1].toLong(),
            fileReference = Base64.getDecoder().decode(parts[2]),
            date = parts[3].toInt(),
            mimeType = unescape(parts[4]),
            size = parts[5].toLong(),
            dcId = parts[6].toInt(),
            thumbSizes = ts,
        )
    }
    private fun encodePhoto(p: PhotoRef): String {
        val sb = StringBuilder()
        sb.append(p.id).append('|').append(p.accessHash).append('|')
        sb.append(Base64.getEncoder().encodeToString(p.fileReference)).append('|')
        sb.append(p.date).append('|').append(p.dcId).append('|')
        sb.append(p.sizes.joinToString(",") { escape(it) })
        return sb.toString()
    }
    private fun decodePhoto(s: String): PhotoRef {
        val parts = s.split('|')
        val ts = if (parts.size > 5 && parts[5].isNotEmpty()) parts[5].split(',').map { unescape(it) } else emptyList()
        return PhotoRef(
            id = parts[0].toLong(),
            accessHash = parts[1].toLong(),
            fileReference = Base64.getDecoder().decode(parts[2]),
            date = parts[3].toInt(),
            dcId = parts[4].toInt(),
            sizes = ts,
        )
    }
    private fun escape(s: String) = s.replace("\\", "\\\\").replace("|", "\\p").replace(",", "\\c")
    private fun unescape(s: String) = s.replace("\\c", ",").replace("\\p", "|").replace("\\\\", "\\")
    private fun docKey(peerMarker: String, msgId: Int) = "$peerMarker#$msgId"

    companion object {
        private const val CH_KEY_PREFIX = "ch:"
        private const val DOC_KEY_PREFIX = "doc:"
        private const val PHOTO_KEY_PREFIX = "photo:"
    }
}

class SharedPrefsCacheStore(private val prefs: android.content.SharedPreferences) : CacheStore {
    override fun getString(key: String): String? = prefs.getString(key, null)
    override fun putString(key: String, value: String) { prefs.edit().putString(key, value).apply() }
    override fun remove(key: String) { prefs.edit().remove(key).apply() }
    override fun keys(): Set<String> = prefs.all.keys.toSet()
}
