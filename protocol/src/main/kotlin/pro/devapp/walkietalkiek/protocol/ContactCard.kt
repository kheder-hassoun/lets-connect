package pro.devapp.walkietalkiek.protocol

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * What a QR code carries so another phone can add this one as a contact:
 * name, address, port and the identity key. Because the key travels inside the code, a scanned
 * contact is verified from the first connection, unlike typing an IP (trust on first use).
 *
 * Format: `letsconnect://c?v=1&n=<name>&h=<host>&p=<port>&k=<64 hex chars>`
 */
data class ContactCard(
    val name: String,
    val host: String,
    val port: Int = ProtocolInfo.DEFAULT_PORT,
    val keyHex: String
) {
    fun encode(): String = buildString {
        append(PREFIX)
        append("?v=1&n=").append(enc(name))
        append("&h=").append(enc(host))
        append("&p=").append(port)
        append("&k=").append(keyHex)
    }

    val fingerprint: String get() = Identity.fingerprint(Identity.fromHex(keyHex))

    companion object {
        private const val PREFIX = "letsconnect://c"

        /** Null for anything that is not a well-formed card (other QR codes, damaged codes). */
        fun parse(text: String): ContactCard? {
            val trimmed = text.trim()
            if (!trimmed.startsWith("$PREFIX?")) return null
            val params = trimmed.substringAfter('?').split('&').mapNotNull {
                val i = it.indexOf('=')
                if (i <= 0) null else it.substring(0, i) to dec(it.substring(i + 1))
            }.toMap()
            if (params["v"] != "1") return null
            val host = params["h"]?.trim().orEmpty()
            val key = params["k"]?.lowercase().orEmpty()
            val port = params["p"]?.toIntOrNull() ?: return null
            if (host.isEmpty() || host.length > 253 || port !in 1..65535) return null
            if (key.length != ProtocolInfo.KEY_SIZE * 2 || !key.all { it in '0'..'9' || it in 'a'..'f' }) return null
            return ContactCard(params["n"]?.trim().orEmpty().take(40), host, port, key)
        }

        private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")
        private fun dec(value: String) = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault("")
    }
}
