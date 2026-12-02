package dev.personaliptv.data

import java.io.BufferedReader
import java.net.URI
import java.security.MessageDigest

/** Streaming parser. Never includes source URLs in exceptions or logs. */
object M3uParser {
    private val attribute = Regex("([\\w-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s]+))")
    private val allowedHeaders = setOf("user-agent", "referer", "origin")
    const val MAX_CHANNELS = 100_000

    internal fun guideUrl(header: String, base: String): String? {
        if (!header.trim().removePrefix("\uFEFF").startsWith("#EXTM3U", true)) return null
        return attribute.findAll(header).filter { it.groupValues[1].lowercase() in setOf("x-tvg-url", "url-tvg", "tvg-url") }
            .flatMap { it.groupValues.drop(2).firstOrNull(String::isNotEmpty).orEmpty().split(',').asSequence() }
            .filter(String::isNotBlank).mapNotNull { EpgSource.httpUrl(it, base) }
            .firstOrNull { EpgSource.httpUrl(base) == null || EpgSource.sameProvider(it, base) }
    }

    fun parse(reader: BufferedReader, playlistKey: String): List<Channel> {
        val channels = ArrayList<Channel>()
        val seen = HashMap<String, Int>()
        var info: Map<String, String>? = null
        var title = ""
        var identity = ""
        var headerOverrides = emptyMap<String, String>()
        reader.useLines { lines ->
            lines.forEach { raw ->
                val line = raw.trim().removePrefix("\uFEFF")
                when {
                    line.startsWith("#EXTINF:", true) -> {
                        val firstComma = line.indexOf(',')
                        val comma = metadataEnd(line, firstComma)
                        val attrs = attributes(line, comma)
                        info = attrs
                        title = if (comma < 0) "" else line.substring(comma + 1).trim()
                        // Keep the identity used by older imports so existing favorites survive the refresh.
                        val identityAttrs = if (firstComma == comma) attrs else attributes(line, firstComma)
                        val identityTitle = if (firstComma < 0) "" else line.substring(firstComma + 1).trim()
                        val identityId = identityAttrs["tvg-id"].orEmpty().take(300)
                        identity = if (identityId.isNotBlank()) "id:$identityId"
                            else "name:${groupName(identityAttrs)}/${channelName(identityTitle, identityAttrs)}"
                        headerOverrides = emptyMap()
                    }
                    line.startsWith("#EXTVLCOPT:", true) && info != null -> {
                        val option = line.substringAfter(':').split('=', limit = 2)
                        if (option.size == 2 && option[0].lowercase() in setOf("http-user-agent", "http-referrer")) {
                            val key = if (option[0].equals("http-referrer", true)) "Referer" else "User-Agent"
                            headerOverrides = headerOverrides + (key to option[1])
                        }
                    }
                    line.isNotBlank() && !line.startsWith('#') && info != null -> {
                        val stream = line.substringBefore('|')
                        val scheme = runCatching { URI(stream).scheme?.lowercase() }.getOrNull()
                        if (scheme == "http" || scheme == "https") {
                            val attrs = info!!
                            val name = channelName(title, attrs)
                            val group = groupName(attrs)
                            val tvgId = attrs["tvg-id"].orEmpty().take(300)
                            val occurrence = seen.merge(identity, 1, Int::plus)!!
                            val id = sha256("$playlistKey|$identity|$occurrence")
                            val pipeHeaders = line.substringAfter('|', "").split('&').mapNotNull {
                                val parts = it.split('=', limit = 2)
                                if (parts.size != 2) null else parts[0] to parts[1]
                            }.filter { it.first.lowercase() in allowedHeaders }.toMap()
                            channels += Channel(id, name, group, tvgId, attrs["tvg-logo"].orEmpty().take(2048), stream,
                                headerOverrides + pipeHeaders)
                            require(channels.size <= MAX_CHANNELS) { "Playlist has too many channels" }
                        }
                        info = null
                        headerOverrides = emptyMap()
                    }
                }
            }
        }
        return channels
    }

    private fun metadataEnd(line: String, firstComma: Int): Int {
        var comma = firstComma
        for (match in attribute.findAll(line)) {
            if (comma < 0 || match.range.first > comma) break
            if (comma in match.range && (match.groupValues[2].isNotEmpty() || match.groupValues[3].isNotEmpty())) {
                comma = line.indexOf(',', match.range.last + 1)
            }
        }
        return comma
    }

    private fun attributes(line: String, comma: Int) =
        attribute.findAll(if (comma < 0) line else line.substring(0, comma)).associate { match ->
            match.groupValues[1].lowercase() to match.groupValues.drop(2).firstOrNull(String::isNotEmpty).orEmpty()
        }

    private fun channelName(title: String, attrs: Map<String, String>) =
        title.ifBlank { attrs["tvg-name"].orEmpty() }.ifBlank { "Unnamed channel" }.take(300)

    private fun groupName(attrs: Map<String, String>) = attrs["group-title"].orEmpty().ifBlank { "Other" }.take(160)

    fun sha256(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        val hex = "0123456789abcdef"
        return buildString(bytes.size * 2) {
            for (byte in bytes) {
                val unsigned = byte.toInt() and 0xff
                append(hex[unsigned ushr 4])
                append(hex[unsigned and 0x0f])
            }
        }
    }
}
