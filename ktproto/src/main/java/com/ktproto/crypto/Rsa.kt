package com.ktproto.crypto

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.MessageDigest

internal object TelegramRsa {

    data class Key(val n: BigInteger, val e: BigInteger, val fingerprint: Long)

    private val EXPONENT: BigInteger = BigInteger.valueOf(65537)

    private val N_HEX_LIST: List<String> = listOf(
        "C150023E2F70DB7985DED064759CFECF0AF328E69A41DAF4D6F01B538135A6F91F8F8B2A0EC9BA9720CE352EFCF6C5680FFC424BD634864902DE0B4BD6D49F4E580230E3AE97D95C8B19442B3C0A10D8F5633FECEDD6926A7F6DAB0DDB7D457F9EA81B8465FCD6FFFEED114011DF91C059CAEDAF97625F6C96ECC74725556934EF781D866B34F011FCE4D835A090196E9A5F0E4449AF7EB697DDB9076494CA5F81104A305B6DD27665722C46B60E5DF680FB16B210607EF217652E60236C255F6A28315F4083A96791D7214BF64C1DF4FD0DB1944FB26A2A57031B32EEE64AD15A8BA68885CDE74A5BFC920F6ABF59BA5C75506373E7130F9042DA922179251F",
        "AEEC36C8FFC109CB099624685B97815415657BD76D8C9C3E398103D7AD16C9BBA6F525ED0412D7AE2C2DE2B44E77D72CBF4B7438709A4E646A05C43427C7F184DEBF72947519680E651500890C6832796DD11F772C25FF8F576755AFE055B0A3752C696EB7D8DA0D8BE1FAF38C9BDD97CE0A77D3916230C4032167100EDD0F9E7A3A9B602D04367B689536AF0D64B613CCBA7962939D3B57682BEB6DAE5B608130B2E52ACA78BA023CF6CE806B1DC49C72CF928A7199D22E3D7AC84E47BC9427D0236945D10DBD15177BAB413FBF0EDFDA09F014C7A7DA088DDE9759702CA760AF2B8E4E97CC055C617BD74C3D97008635B98DC4D621B4891DA9FB0473047927",
        "BDF2C77D81F6AFD47BD30F29AC76E55ADFE70E487E5E48297E5A9055C9C07D2B93B4ED3994D3ECA5098BF18D978D54F8B7C713EB10247607E69AF9EF44F38E28F8B439F257A11572945CC0406FE3F37BB92B79112DB69EEDF2DC71584A661638EA5BECB9E23585074B80D57D9F5710DD30D2DA940E0ADA2F1B878397DC1A72B5CE2531B6F7DD158E09C828D03450CA0FF8A174DEACEBCAA22DDE84EF66AD370F259D18AF806638012DA0CA4A70BAA83D9C158F3552BC9158E69BF332A45809E1C36905A5CAA12348DD57941A482131BE7B2355A5F4635374F3BD3DDF5FF925BF4809EE27C1E67D9120C5FE08A9DE458B1B4A3C5D0A428437F2BECA81F4E2D5FF",
        "B3F762B739BE98F343EB1921CF0148CFA27FF7AF02B6471213FED9DAA0098976E667750324F1ABCEA4C31E43B7D11F1579133F2B3D9FE27474E462058884E5E1B123BE9CBBC6A443B2925C08520E7325E6F1A6D50E117EB61EA49D2534C8BB4D2AE4153FABE832B9EDF4C5755FDD8B19940B81D1D96CF433D19E6A22968A85DC80F0312F596BD2530C1CFB28B5FE019AC9BC25CD9C2A5D8A0F3A1C0C79BCCA524D315B5E21B5C26B46BABE3D75D06D1CD33329EC782A0F22891ED1DB42A1D6C0DEA431428BC4D7AABDCF3E0EB6FDA4E23EB7733E7727E9A1915580796C55188D2596D2665AD1182BA7ABF15AAA5A8B779EA996317A20AE044B820BFF35B6E8A1",
        "BE6A71558EE577FF03023CFA17AAB4E6C86383CFF8A7AD38EDB9FAFE6F323F2D5106CBC8CAFB83B869CFFD1CCF121CD743D509E589E68765C96601E813DC5B9DFC4BE415C7A6526132D0035CA33D6D6075D4F535122A1CDFE017041F1088D1419F65C8E5490EE613E16DBF662698C0F54870F0475FA893FC41EB55B08FF1AC211BC045DED31BE27D12C96D8D3CFC6A7AE8AA50BF2EE0F30ED507CC2581E3DEC56DE94F5DC0A7ABEE0BE990B893F2887BD2C6310A1E0A9E3E38BD34FDED2541508DC102A9C9B4C95EFFD9DD2DFE96C29BE647D6C69D66CA500843CFAED6E440196F1DBE0E2E22163C61CA48C79116FA77216726749A976A1C4B0944B5121E8C01",
    )

    val keys: List<Key> by lazy {
        N_HEX_LIST.map { hex ->
            val n = BigInteger(hex, 16)
            Key(n, EXPONENT, fingerprint(n, EXPONENT))
        }
    }

    fun findByFingerprint(fps: LongArray): Key? {
        for (fp in fps) {
            val k = keys.firstOrNull { it.fingerprint == fp }
            if (k != null) return k
        }
        return null
    }

    fun encrypt(key: Key, data: ByteArray): ByteArray {
        require(data.size == 255) { "RSA input must be exactly 255 bytes, got ${data.size}" }
        val m = BigInteger(1, data)
        val c = m.modPow(key.e, key.n)
        return normalizeTo(c.toByteArray(), 256)
    }

    private fun normalizeTo(bytes: ByteArray, target: Int): ByteArray {
        if (bytes.size == target) return bytes
        if (bytes.size == target + 1 && bytes[0] == 0.toByte()) return bytes.copyOfRange(1, bytes.size)
        if (bytes.size < target) {
            val padded = ByteArray(target)
            System.arraycopy(bytes, 0, padded, target - bytes.size, bytes.size)
            return padded
        }
        var start = 0
        while (start < bytes.size - target && bytes[start] == 0.toByte()) start++
        return bytes.copyOfRange(start, bytes.size)
    }

    private fun fingerprint(n: BigInteger, e: BigInteger): Long {
        val nBytes = trimSign(n)
        val eBytes = trimSign(e)
        val buf = ByteArrayOutputStream()
        writeTlString(buf, nBytes)
        writeTlString(buf, eBytes)
        val digest = MessageDigest.getInstance("SHA-1").digest(buf.toByteArray())
        var fp = 0L
        for (i in 0 until 8) fp = fp or ((digest[12 + i].toLong() and 0xff) shl (i * 8))
        return fp
    }

    private fun trimSign(bi: BigInteger): ByteArray {
        val b = bi.toByteArray()
        return if (b.isNotEmpty() && b[0] == 0.toByte()) b.copyOfRange(1, b.size) else b
    }

    private fun writeTlString(out: ByteArrayOutputStream, bytes: ByteArray) {
        if (bytes.size < 254) {
            out.write(bytes.size)
            out.write(bytes)
            var padding = (bytes.size + 1) % 4
            if (padding != 0) padding = 4 - padding
            repeat(padding) { out.write(0) }
        } else {
            out.write(254)
            out.write(bytes.size and 0xff)
            out.write((bytes.size ushr 8) and 0xff)
            out.write((bytes.size ushr 16) and 0xff)
            out.write(bytes)
            var padding = bytes.size % 4
            if (padding != 0) padding = 4 - padding
            repeat(padding) { out.write(0) }
        }
    }
}
