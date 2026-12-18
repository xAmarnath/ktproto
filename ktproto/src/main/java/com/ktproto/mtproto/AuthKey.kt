package com.ktproto.mtproto

import com.ktproto.crypto.Sha1

data class AuthKey(val key: ByteArray) {
    init { require(key.size == 256) { "auth_key must be 256 bytes" } }
    val hash: ByteArray by lazy { Sha1.of(key) }
    val id: Long by lazy {
        var v = 0L
        for (i in 0 until 8) v = v or ((hash[12 + i].toLong() and 0xff) shl (i * 8))
        v
    }
    val auxHash: Long by lazy {
        var v = 0L
        for (i in 0 until 8) v = v or ((hash[i].toLong() and 0xff) shl (i * 8))
        v
    }
}
