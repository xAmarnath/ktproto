package com.ktproto.tl

object MtIds {
    const val REQ_PQ_MULTI = 0xbe7e8ef1.toInt()
    const val RES_PQ = 0x05162463
    const val P_Q_INNER_DATA = 0x83c95aec.toInt()
    const val P_Q_INNER_DATA_DC = 0xa9f55f95.toInt()
    const val REQ_DH_PARAMS = 0xd712e4be.toInt()
    const val SERVER_DH_PARAMS_OK = 0xd0e8075c.toInt()
    const val SERVER_DH_PARAMS_FAIL = 0x79cb045d
    const val SERVER_DH_INNER_DATA = 0xb5890dba.toInt()
    const val CLIENT_DH_INNER_DATA = 0x6643b654
    const val SET_CLIENT_DH_PARAMS = 0xf5045f1f.toInt()
    const val DH_GEN_OK = 0x3bcbf734
    const val DH_GEN_RETRY = 0x46dc1fb9
    const val DH_GEN_FAIL = 0xa69dae02.toInt()

    const val MSG_CONTAINER = 0x73f1f8dc.toInt()
    const val RPC_RESULT = 0xf35c6d01.toInt()
    const val RPC_ERROR = 0x2144ca19
    const val MSGS_ACK = 0x62d6b459
    const val BAD_MSG_NOTIFICATION = 0xa7eff811.toInt()
    const val BAD_SERVER_SALT = 0xedab447b.toInt()
    const val NEW_SESSION_CREATED = 0x9ec20908.toInt()
    const val GZIP_PACKED = 0x3072cfa1
    const val PING = 0x7abe77ec
    const val PING_DELAY_DISCONNECT = 0xf3427b8c.toInt()
    const val PONG = 0x347773c5
    const val FUTURE_SALT = 0x0949d9dc
    const val FUTURE_SALTS = 0xae500895.toInt()
    const val MSGS_STATE_REQ = 0xda69fb52.toInt()
    const val MSG_RESEND_REQ = 0x7d861a08
    const val MSGS_STATE_INFO = 0x04deb57d
    const val MSGS_ALL_INFO = 0x8cc0d131.toInt()
    const val MSGS_DETAILED_INFO = 0x276d3ec6
    const val MSGS_NEW_DETAILED_INFO = 0x809db6df.toInt()
    const val DESTROY_SESSION_OK = 0xe22045fc.toInt()
    const val DESTROY_SESSION_NONE = 0x62d350c9
    const val HTTP_WAIT = 0x9299359f.toInt()
}

class ReqPqMulti(val nonce: ByteArray) : TlObject {
    override val tlId: Int = MtIds.REQ_PQ_MULTI
    override fun writeTo(w: TlWriter) { w.writeInt128(nonce) }
}

data class ResPq(
    val nonce: ByteArray,
    val serverNonce: ByteArray,
    val pq: ByteArray,
    val fingerprints: LongArray,
) {
    companion object : TlDecoder<ResPq> {
        override fun read(r: TlReader): ResPq {
            val nonce = r.readInt128()
            val serverNonce = r.readInt128()
            val pq = r.readBytes()
            val fps = r.readLongVector()
            return ResPq(nonce, serverNonce, pq, fps)
        }
    }
}

class PQInnerData(
    val pq: ByteArray, val p: ByteArray, val q: ByteArray,
    val nonce: ByteArray, val serverNonce: ByteArray, val newNonce: ByteArray,
) : TlObject {
    override val tlId: Int = MtIds.P_Q_INNER_DATA
    override fun writeTo(w: TlWriter) {
        w.writeBytes(pq); w.writeBytes(p); w.writeBytes(q)
        w.writeInt128(nonce); w.writeInt128(serverNonce); w.writeInt256(newNonce)
    }
}

class PQInnerDataDc(
    val pq: ByteArray, val p: ByteArray, val q: ByteArray,
    val nonce: ByteArray, val serverNonce: ByteArray, val newNonce: ByteArray,
    val dc: Int,
) : TlObject {
    override val tlId: Int = MtIds.P_Q_INNER_DATA_DC
    override fun writeTo(w: TlWriter) {
        w.writeBytes(pq); w.writeBytes(p); w.writeBytes(q)
        w.writeInt128(nonce); w.writeInt128(serverNonce); w.writeInt256(newNonce)
        w.writeInt(dc)
    }
}

class ReqDHParams(
    val nonce: ByteArray, val serverNonce: ByteArray,
    val p: ByteArray, val q: ByteArray,
    val publicKeyFingerprint: Long,
    val encryptedData: ByteArray,
) : TlObject {
    override val tlId: Int = MtIds.REQ_DH_PARAMS
    override fun writeTo(w: TlWriter) {
        w.writeInt128(nonce); w.writeInt128(serverNonce)
        w.writeBytes(p); w.writeBytes(q)
        w.writeLong(publicKeyFingerprint)
        w.writeBytes(encryptedData)
    }
}

sealed class ServerDHParams
data class ServerDHParamsOk(val nonce: ByteArray, val serverNonce: ByteArray, val encryptedAnswer: ByteArray) : ServerDHParams() {
    companion object : TlDecoder<ServerDHParamsOk> {
        override fun read(r: TlReader): ServerDHParamsOk =
            ServerDHParamsOk(r.readInt128(), r.readInt128(), r.readBytes())
    }
}
data class ServerDHParamsFail(val nonce: ByteArray, val serverNonce: ByteArray, val newNonceHash: ByteArray) : ServerDHParams() {
    companion object : TlDecoder<ServerDHParamsFail> {
        override fun read(r: TlReader): ServerDHParamsFail =
            ServerDHParamsFail(r.readInt128(), r.readInt128(), r.readInt128())
    }
}

data class ServerDHInnerData(
    val nonce: ByteArray, val serverNonce: ByteArray, val g: Int,
    val dhPrime: ByteArray, val gA: ByteArray, val serverTime: Int,
) {
    companion object : TlDecoder<ServerDHInnerData> {
        override fun read(r: TlReader): ServerDHInnerData {
            return ServerDHInnerData(
                r.readInt128(), r.readInt128(), r.readInt(),
                r.readBytes(), r.readBytes(), r.readInt(),
            )
        }
    }
}

class ClientDHInnerData(
    val nonce: ByteArray, val serverNonce: ByteArray, val retry: Long, val gB: ByteArray,
) : TlObject {
    override val tlId: Int = MtIds.CLIENT_DH_INNER_DATA
    override fun writeTo(w: TlWriter) {
        w.writeInt128(nonce); w.writeInt128(serverNonce); w.writeLong(retry); w.writeBytes(gB)
    }
}

class SetClientDHParams(val nonce: ByteArray, val serverNonce: ByteArray, val encryptedData: ByteArray) : TlObject {
    override val tlId: Int = MtIds.SET_CLIENT_DH_PARAMS
    override fun writeTo(w: TlWriter) {
        w.writeInt128(nonce); w.writeInt128(serverNonce); w.writeBytes(encryptedData)
    }
}

sealed class DHGen
data class DHGenOk(val nonce: ByteArray, val serverNonce: ByteArray, val newNonceHash1: ByteArray) : DHGen() {
    companion object : TlDecoder<DHGenOk> {
        override fun read(r: TlReader): DHGenOk = DHGenOk(r.readInt128(), r.readInt128(), r.readInt128())
    }
}
data class DHGenRetry(val nonce: ByteArray, val serverNonce: ByteArray, val newNonceHash2: ByteArray) : DHGen() {
    companion object : TlDecoder<DHGenRetry> {
        override fun read(r: TlReader): DHGenRetry = DHGenRetry(r.readInt128(), r.readInt128(), r.readInt128())
    }
}
data class DHGenFail(val nonce: ByteArray, val serverNonce: ByteArray, val newNonceHash3: ByteArray) : DHGen() {
    companion object : TlDecoder<DHGenFail> {
        override fun read(r: TlReader): DHGenFail = DHGenFail(r.readInt128(), r.readInt128(), r.readInt128())
    }
}

data class MsgsAck(val msgIds: LongArray) : TlObject {
    override val tlId: Int = MtIds.MSGS_ACK
    override fun writeTo(w: TlWriter) { w.writeLongVector(msgIds) }
    companion object : TlDecoder<MsgsAck> {
        override fun read(r: TlReader): MsgsAck = MsgsAck(r.readLongVector())
    }
}

data class Pong(val msgId: Long, val pingId: Long) {
    companion object : TlDecoder<Pong> {
        override fun read(r: TlReader): Pong = Pong(r.readLong(), r.readLong())
    }
}

data class NewSessionCreated(val firstMsgId: Long, val uniqueId: Long, val serverSalt: Long) {
    companion object : TlDecoder<NewSessionCreated> {
        override fun read(r: TlReader): NewSessionCreated = NewSessionCreated(r.readLong(), r.readLong(), r.readLong())
    }
}

data class BadMsgNotification(val badMsgId: Long, val badMsgSeqNo: Int, val code: Int) {
    companion object : TlDecoder<BadMsgNotification> {
        override fun read(r: TlReader): BadMsgNotification = BadMsgNotification(r.readLong(), r.readInt(), r.readInt())
    }
}

data class BadServerSalt(val badMsgId: Long, val badMsgSeqNo: Int, val errorCode: Int, val newSalt: Long) {
    companion object : TlDecoder<BadServerSalt> {
        override fun read(r: TlReader): BadServerSalt = BadServerSalt(r.readLong(), r.readInt(), r.readInt(), r.readLong())
    }
}

data class RpcError(val errorCode: Int, val errorMessage: String) {
    companion object : TlDecoder<RpcError> {
        override fun read(r: TlReader): RpcError = RpcError(r.readInt(), r.readString())
    }
}

data class RpcResult(val reqMsgId: Long, val result: ByteArray) {
    companion object : TlDecoder<RpcResult> {
        override fun read(r: TlReader): RpcResult { val id = r.readLong(); val rest = r.rest(); return RpcResult(id, rest) }
    }
}

class Ping(val pingId: Long) : TlObject {
    override val tlId: Int = MtIds.PING
    override fun writeTo(w: TlWriter) { w.writeLong(pingId) }
}

class PingDelayDisconnect(val pingId: Long, val disconnectDelay: Int) : TlObject {
    override val tlId: Int = MtIds.PING_DELAY_DISCONNECT
    override fun writeTo(w: TlWriter) { w.writeLong(pingId); w.writeInt(disconnectDelay) }
}

object MtSchema {
    fun register() {
        TlRegistry.register(MtIds.RES_PQ, ResPq)
        TlRegistry.register(MtIds.SERVER_DH_PARAMS_OK, ServerDHParamsOk)
        TlRegistry.register(MtIds.SERVER_DH_PARAMS_FAIL, ServerDHParamsFail)
        TlRegistry.register(MtIds.SERVER_DH_INNER_DATA, ServerDHInnerData)
        TlRegistry.register(MtIds.DH_GEN_OK, DHGenOk)
        TlRegistry.register(MtIds.DH_GEN_RETRY, DHGenRetry)
        TlRegistry.register(MtIds.DH_GEN_FAIL, DHGenFail)
        TlRegistry.register(MtIds.RPC_RESULT, RpcResult)
        TlRegistry.register(MtIds.RPC_ERROR, RpcError)
        TlRegistry.register(MtIds.MSGS_ACK, MsgsAck)
        TlRegistry.register(MtIds.PONG, Pong)
        TlRegistry.register(MtIds.NEW_SESSION_CREATED, NewSessionCreated)
        TlRegistry.register(MtIds.BAD_MSG_NOTIFICATION, BadMsgNotification)
        TlRegistry.register(MtIds.BAD_SERVER_SALT, BadServerSalt)
    }
}
