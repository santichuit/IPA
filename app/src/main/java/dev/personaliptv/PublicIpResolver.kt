package dev.personaliptv

import java.net.Inet6Address
import java.net.InetAddress
import java.net.URL
import javax.net.ssl.HttpsURLConnection

object PublicIpResolver {
    private val endpoints = listOf("https://api64.ipify.org", "https://api.ipify.org")

    fun parse(value: String): String? {
        val ip = value.trim()
        if (ip.length !in 3..45) return null
        if (':' in ip) {
            if (!ip.matches(Regex("[0-9a-fA-F:]+"))) return null
            return if (runCatching { InetAddress.getByName(ip) }.getOrNull() is Inet6Address) ip else null
        }
        val parts = ip.split('.')
        if (parts.size != 4 || parts.any { it.isEmpty() || it.length > 3 || it.any { char -> !char.isDigit() } || it.toInt() !in 0..255 }) return null
        return ip
    }

    fun lookup(): String? {
        for (endpoint in endpoints) {
            val result = runCatching {
                val connection = URL(endpoint).openConnection() as HttpsURLConnection
                try {
                    connection.connectTimeout = 3_000
                    connection.readTimeout = 3_000
                    connection.instanceFollowRedirects = false
                    if (connection.responseCode != 200) return@runCatching null
                    val bytes = ByteArray(64)
                    val size = connection.inputStream.use { input ->
                        var count = 0
                        while (count < bytes.size) {
                            val read = input.read(bytes, count, bytes.size - count)
                            if (read < 0) break
                            count += read
                        }
                        count
                    }
                    if (size == bytes.size) null else parse(String(bytes, 0, size, Charsets.US_ASCII))
                } finally {
                    connection.disconnect()
                }
            }.getOrNull()
            if (result != null) return result
        }
        return null
    }
}
