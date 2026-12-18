package com.ktproto.api

import com.ktproto.tl.TlObject
import com.ktproto.tl.TlWriter
import com.ktproto.tl.marshal

class InvokeWithLayer(val layer: Int, val query: ByteArray) : TlObject {
    override val tlId: Int = ApiIds.INVOKE_WITH_LAYER
    override fun writeTo(w: TlWriter) { w.writeInt(layer); w.writeRaw(query) }
}

class InitConnection(
    val flags: Int = 0,
    val apiId: Int,
    val deviceModel: String,
    val systemVersion: String,
    val appVersion: String,
    val systemLangCode: String,
    val langPack: String,
    val langCode: String,
    val proxy: ByteArray? = null,
    val params: ByteArray? = null,
    val query: ByteArray,
) : TlObject {
    override val tlId: Int = ApiIds.INIT_CONNECTION
    override fun writeTo(w: TlWriter) {
        var f = 0
        if (proxy != null) f = f or (1 shl 0)
        if (params != null) f = f or (1 shl 1)
        w.writeInt(f)
        w.writeInt(apiId)
        w.writeString(deviceModel)
        w.writeString(systemVersion)
        w.writeString(appVersion)
        w.writeString(systemLangCode)
        w.writeString(langPack)
        w.writeString(langCode)
        if (proxy != null) w.writeRaw(proxy)
        if (params != null) w.writeRaw(params)
        w.writeRaw(query)
    }
}

class HelpGetConfig : TlObject {
    override val tlId: Int = ApiIds.HELP_GET_CONFIG
    override fun writeTo(w: TlWriter) {}
}

class InputUserSelf : TlObject {
    override val tlId: Int = ApiIds.INPUT_USER_SELF
    override fun writeTo(w: TlWriter) {}
}

class InputUser(val userId: Long, val accessHash: Long) : TlObject {
    override val tlId: Int = ApiIds.INPUT_USER
    override fun writeTo(w: TlWriter) { w.writeLong(userId); w.writeLong(accessHash) }
}

class UsersGetUsers(val id: List<TlObject>) : TlObject {
    override val tlId: Int = ApiIds.USERS_GET_USERS
    override fun writeTo(w: TlWriter) {
        w.writeInt(0x1cb5c415.toInt())
        w.writeInt(id.size)
        for (u in id) w.writeObject(u)
    }
}

class UsersGetFullUser(val id: TlObject) : TlObject {
    override val tlId: Int = ApiIds.USERS_GET_FULL_USER
    override fun writeTo(w: TlWriter) { w.writeObject(id) }
}

class AuthImportBotAuthorization(
    val flags: Int, val apiId: Int, val apiHash: String, val botAuthToken: String,
) : TlObject {
    override val tlId: Int = ApiIds.AUTH_IMPORT_BOT_AUTHORIZATION
    override fun writeTo(w: TlWriter) {
        w.writeInt(flags); w.writeInt(apiId); w.writeString(apiHash); w.writeString(botAuthToken)
    }
}

class AuthExportAuthorization(val dcId: Int) : TlObject {
    override val tlId: Int = ApiIds.AUTH_EXPORT_AUTHORIZATION
    override fun writeTo(w: TlWriter) { w.writeInt(dcId) }
}

class AuthImportAuthorization(val id: Long, val bytes: ByteArray) : TlObject {
    override val tlId: Int = ApiIds.AUTH_IMPORT_AUTHORIZATION
    override fun writeTo(w: TlWriter) { w.writeLong(id); w.writeBytes(bytes) }
}

sealed class InputFileLocation : TlObject
class InputDocumentFileLocation(
    val id: Long, val accessHash: Long, val fileReference: ByteArray, val thumbSize: String,
) : InputFileLocation() {
    override val tlId: Int = ApiIds.INPUT_DOCUMENT_FILE_LOCATION
    override fun writeTo(w: TlWriter) {
        w.writeLong(id); w.writeLong(accessHash); w.writeBytes(fileReference); w.writeString(thumbSize)
    }
}
class InputPhotoFileLocation(
    val id: Long, val accessHash: Long, val fileReference: ByteArray, val thumbSize: String,
) : InputFileLocation() {
    override val tlId: Int = ApiIds.INPUT_PHOTO_FILE_LOCATION
    override fun writeTo(w: TlWriter) {
        w.writeLong(id); w.writeLong(accessHash); w.writeBytes(fileReference); w.writeString(thumbSize)
    }
}

class UploadGetFile(
    val precise: Boolean, val cdnSupported: Boolean,
    val location: InputFileLocation, val offset: Long, val limit: Int,
) : TlObject {
    override val tlId: Int = ApiIds.UPLOAD_GET_FILE
    override fun writeTo(w: TlWriter) {
        var flags = 0
        if (precise) flags = flags or (1 shl 0)
        if (cdnSupported) flags = flags or (1 shl 1)
        w.writeInt(flags)
        w.writeObject(location)
        w.writeLong(offset)
        w.writeInt(limit)
    }
}
