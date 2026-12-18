package com.ktproto.session

import java.util.Base64

internal object Base64Compat {
    fun encodeStd(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    fun decodeStd(s: String): ByteArray = Base64.getDecoder().decode(s)
    fun encodeUrlNoPad(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    fun decodeUrlNoPad(s: String): ByteArray = Base64.getUrlDecoder().decode(s)
}
