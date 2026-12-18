package com.ktproto.session

data class StringSession(
    val authKey: ByteArray,
    val authKeyHash: ByteArray,
    val dcId: Int,
    val ipAddr: String,
    val appId: Int,
) {
    fun encode(): String {
        val json = buildJson()
        val b64 = Base64Compat.encodeUrlNoPad(json.toByteArray(Charsets.UTF_8))
        return PREFIX + b64
    }

    private fun buildJson(): String {
        val sb = StringBuilder()
        sb.append('{')
        var first = true
        fun sep() { if (!first) sb.append(','); first = false }
        if (authKey.isNotEmpty()) { sep(); sb.append("\"key\":\"").append(Base64Compat.encodeStd(authKey)).append('"') }
        if (authKeyHash.isNotEmpty()) { sep(); sb.append("\"hash\":\"").append(Base64Compat.encodeStd(authKeyHash)).append('"') }
        if (dcId != 0) { sep(); sb.append("\"dc_id\":").append(dcId) }
        if (ipAddr.isNotEmpty()) { sep(); sb.append("\"ip_addr\":\"").append(escape(ipAddr)).append('"') }
        if (appId != 0) { sep(); sb.append("\"app_id\":").append(appId) }
        sb.append('}')
        return sb.toString()
    }

    companion object {
        const val PREFIX = "1BvE"

        fun decode(encoded: String): StringSession {
            require(encoded.startsWith(PREFIX)) { "session prefix must be $PREFIX" }
            val body = encoded.substring(PREFIX.length)
            val json = String(Base64Compat.decodeUrlNoPad(body), Charsets.UTF_8)
            return parseJson(json)
        }

        private fun parseJson(json: String): StringSession {
            var authKey = ByteArray(0); var authKeyHash = ByteArray(0)
            var dcId = 0; var ipAddr = ""; var appId = 0
            val m = MiniJson.parseObject(json)
            (m["key"] as? String)?.let { authKey = Base64Compat.decodeStd(it) }
            (m["hash"] as? String)?.let { authKeyHash = Base64Compat.decodeStd(it) }
            (m["dc_id"] as? Long)?.let { dcId = it.toInt() }
            (m["ip_addr"] as? String)?.let { ipAddr = it }
            (m["app_id"] as? Long)?.let { appId = it.toInt() }
            return StringSession(authKey, authKeyHash, dcId, ipAddr, appId)
        }

        private fun escape(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")
    }
}

private object MiniJson {
    fun parseObject(input: String): Map<String, Any?> {
        val p = Parser(input); p.skipWs()
        return p.readObject()
    }
    private class Parser(val s: String) {
        var i = 0
        fun skipWs() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun readObject(): Map<String, Any?> {
            skipWs(); require(s[i] == '{'); i++
            val out = LinkedHashMap<String, Any?>()
            skipWs()
            if (s[i] == '}') { i++; return out }
            while (true) {
                skipWs()
                val k = readString()
                skipWs(); require(s[i] == ':'); i++
                skipWs()
                val v = readValue()
                out[k] = v
                skipWs()
                if (s[i] == ',') { i++; continue }
                if (s[i] == '}') { i++; return out }
                error("bad json at $i")
            }
        }
        fun readValue(): Any? {
            skipWs()
            return when {
                s[i] == '"' -> readString()
                s[i] == '{' -> readObject()
                s[i] == '[' -> readArray()
                s.startsWith("true", i) -> { i += 4; true }
                s.startsWith("false", i) -> { i += 5; false }
                s.startsWith("null", i) -> { i += 4; null }
                else -> readNumber()
            }
        }
        fun readArray(): List<Any?> {
            require(s[i] == '['); i++
            val out = ArrayList<Any?>()
            skipWs()
            if (s[i] == ']') { i++; return out }
            while (true) {
                out.add(readValue()); skipWs()
                if (s[i] == ',') { i++; skipWs(); continue }
                if (s[i] == ']') { i++; return out }
                error("bad json array at $i")
            }
        }
        fun readString(): String {
            require(s[i] == '"'); i++
            val sb = StringBuilder()
            while (s[i] != '"') {
                val c = s[i++]
                if (c == '\\') {
                    when (val e = s[i++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000c')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> { val h = s.substring(i, i + 4); i += 4; sb.append(h.toInt(16).toChar()) }
                        else -> error("bad escape $e at $i")
                    }
                } else sb.append(c)
            }
            i++
            return sb.toString()
        }
        fun readNumber(): Any {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && s[i].isDigit()) i++
            if (i < s.length && s[i] == '.') {
                i++; while (i < s.length && s[i].isDigit()) i++
                return s.substring(start, i).toDouble()
            }
            return s.substring(start, i).toLong()
        }
    }
}
