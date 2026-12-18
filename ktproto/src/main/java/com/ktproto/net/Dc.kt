package com.ktproto.net

data class DcAddress(val id: Int, val host: String, val port: Int) {
    fun ipAddr(): String = "$host:$port"
}

object Dcs {
    private val prod = mapOf(
        1 to DcAddress(1, "149.154.175.53", 443),
        2 to DcAddress(2, "149.154.167.51", 443),
        3 to DcAddress(3, "149.154.175.100", 443),
        4 to DcAddress(4, "149.154.167.91", 443),
        5 to DcAddress(5, "91.108.56.130", 443),
    )

    fun prod(id: Int): DcAddress = prod[id] ?: error("unknown production DC $id")

    fun parse(ipAddr: String, id: Int): DcAddress {
        val (h, p) = ipAddr.split(":", limit = 2)
        return DcAddress(id, h, p.toInt())
    }
}
