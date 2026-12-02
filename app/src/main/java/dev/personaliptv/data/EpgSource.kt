package dev.personaliptv.data

import android.content.Context
import android.util.AtomicFile
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import java.util.zip.GZIPInputStream

internal data class EpgProgramme(val start: Long, val end: Long, val title: String, val description: String)

internal data class EpgGuide(val fetchedAt: Long, val programmes: Map<String, List<EpgProgramme>>) {
    fun schedule(channel: Channel) = programmes[EpgSource.key(channel.tvgId)].orEmpty()
    fun nowOn(channel: Channel, now: Long) = schedule(channel).lastOrNull { now in it.start until it.end }
}

internal class EpgLoadException(message: String, val category: String) : IOException(message)

internal object EpgSource {
    private const val HOUR = 60 * 60_000L
    const val PAST_WINDOW_MS = 24 * HOUR
    const val FUTURE_WINDOW_MS = 48 * HOUR
    const val FRESH_MS = 6 * HOUR
    private const val MAX_PROGRAMMES = 250_000
    private const val XML_LIMIT = 192L * 1024 * 1024
    private val date = Regex("""(\d{12}(?:\d{2})?)(?:\s*([+-]\d{4}|Z|UTC))?""")
    private val format = DateTimeFormatter.ofPattern("uuuuMMddHHmmss", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)

    fun key(id: String) = id.trim().lowercase(Locale.ROOT)

    fun timestamp(value: String): Long? = runCatching {
        val match = date.matchEntire(value.trim()) ?: return null
        val digits = match.groupValues[1].padEnd(14, '0')
        val rawOffset = match.groupValues[2]
        val offset = if (rawOffset.isEmpty() || rawOffset == "UTC") ZoneOffset.UTC else ZoneOffset.of(rawOffset)
        LocalDateTime.parse(digits, format).toInstant(offset).toEpochMilli()
    }.getOrNull()

    fun httpUrl(value: String, base: String? = null): String? = runCatching {
        val parsed = URI(value.trim())
        val uri = if (parsed.isAbsolute || base == null) parsed else URI(base).resolve(parsed)
        uri.takeIf { it.scheme?.lowercase(Locale.ROOT) in setOf("http", "https") && it.host != null }
            ?.toString()
    }.getOrNull()

    fun providerUrl(source: CatalogSource?): String? = when (source) {
        is CatalogSource.Server -> httpUrl(source.login.server)
        is CatalogSource.Playlist -> httpUrl(source.address)
        null -> null
    }

    fun sameProvider(candidate: String, provider: String): Boolean = runCatching {
        val next = URI(httpUrl(candidate) ?: return false)
        val base = URI(httpUrl(provider) ?: return false)
        if (!next.host.equals(base.host, ignoreCase = true)) return false
        val sameScheme = base.scheme.equals(next.scheme, ignoreCase = true)
        fun port(uri: URI) = if (uri.port != -1) uri.port else if (uri.scheme.equals("https", true)) 443 else 80
        (sameScheme && port(base) == port(next)) ||
            (base.scheme.equals("http", true) && next.scheme.equals("https", true) &&
                ((port(base) == 80 && port(next) == 443) || port(base) == port(next)))
    }.getOrDefault(false)

    fun automaticUrls(context: Context, source: CatalogSource?, force: Boolean): Sequence<String> = sequence {
        when (source) {
            is CatalogSource.Server -> yield(source.login.normalized().xmltvUrl())
            is CatalogSource.Playlist -> {
                val provider = providerUrl(source)
                if (provider == null) {
                    runCatching { PlaylistSource.guideUrl(context, source.address) }.getOrNull()?.let { yield(it) }
                    return@sequence
                }
                val xtream = XtreamSource.fromM3uUrl(source.address)?.xmltvUrl()
                if (xtream != null) yield(xtream)
                val prefs = context.getSharedPreferences("guide_discovery", Context.MODE_PRIVATE)
                val identity = M3uParser.sha256(source.address)
                val saved = prefs.getString("url", null)?.takeIf {
                    prefs.getString("playlist", null) == identity && sameProvider(it, provider)
                }
                val now = System.currentTimeMillis()
                val checked = prefs.getString("playlist", null) == identity &&
                    now - prefs.getLong("checked", 0) in 0 until 24 * HOUR
                val advertised = if (!force && checked) saved else {
                    val url = runCatching { PlaylistSource.guideUrl(context, source.address) }.getOrNull()
                        ?.takeIf { sameProvider(it, provider) } ?: saved
                    prefs.edit().putString("playlist", identity).putString("url", url).putLong("checked", now).apply()
                    url
                }
                if (advertised != null && advertised != xtream) yield(advertised)
            }
            null -> Unit
        }
    }

    fun cacheKey(url: String, ids: Set<String>) = M3uParser.sha256(url + "\n" + ids.sorted().joinToString("\n"))

    fun fetch(url: String, ids: Set<String>, now: Long = System.currentTimeMillis(),
              parser: XmlPullParser = Xml.newPullParser()): EpgGuide {
        var current = url
        var redirects = 0
        var retried = false
        while (true) {
            val connection = URI(current).toURL().openConnection() as HttpURLConnection
            connection.connectTimeout = 12_000
            connection.readTimeout = 20_000
            connection.useCaches = false
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept-Encoding", "gzip")
            connection.setRequestProperty("User-Agent", "PersonalIPTV/1.0")
            try {
                val status = connection.responseCode
                if (status in setOf(301, 302, 303, 307, 308)) {
                    if (++redirects > 4) throw EpgLoadException("The guide redirected too many times.", "REDIRECT")
                    val next = connection.getHeaderField("Location")?.let { httpUrl(it, current) }
                    if (next == null || !sameProvider(next, current)) {
                        throw EpgLoadException("The guide redirected outside the provider.", "REDIRECT")
                    }
                    current = next
                    continue
                }
                if (status in 502..504 && !retried) {
                    retried = true
                    continue
                }
                if (status !in 200..299) {
                    throw EpgLoadException(if (status >= 100) "The guide returned HTTP $status."
                        else "The provider did not return a valid HTTP response.",
                        if (status in 100..999) "HTTP_$status" else "INVALID_HTTP")
                }
                return EpgGuide(now, readGuide(connection.inputStream, ids, now, parser))
            } finally { connection.disconnect() }
        }
    }

    internal fun readGuide(
        input: InputStream, ids: Set<String>, now: Long, parser: XmlPullParser
    ): Map<String, List<EpgProgramme>> = try {
        BufferedInputStream(BoundedInputStream(input, XML_LIMIT)).use { bounded ->
            bounded.mark(2)
            val gzip = bounded.read() == 0x1f && bounded.read() == 0x8b
            bounded.reset()
            if (gzip) BoundedInputStream(GZIPInputStream(bounded), XML_LIMIT).use { parse(it, ids, now, parser) }
            else parse(bounded, ids, now, parser)
        }
    } catch (_: InputLimitExceededException) {
        throw EpgLoadException("The provider’s XMLTV guide exceeds the size limit.", "GUIDE_SIZE")
    }

    fun parse(input: InputStream, ids: Set<String>, now: Long,
              parser: XmlPullParser = Xml.newPullParser()): Map<String, List<EpgProgramme>> {
        if (parser.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL)) {
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        }
        parser.setInput(input, null)
        val root = parser.nextTag()
        if (root != XmlPullParser.START_TAG || parser.name != "tv") {
            if (parser.name.equals("html", ignoreCase = true)) {
                throw EpgLoadException("The provider returned a web page instead of XMLTV.", "WEB_PAGE")
            }
            throw EpgLoadException("The provider response is not an XMLTV guide.", "INVALID_XML")
        }
        val result = mutableMapOf<String, MutableList<EpgProgramme>>()
        var count = 0
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG || parser.depth != 2 || parser.name != "programme") continue
            val id = key(parser.getAttributeValue(null, "channel").orEmpty())
            if (id !in ids) {
                skip(parser)
                continue
            }
            val start = timestamp(parser.getAttributeValue(null, "start").orEmpty())
            val end = timestamp(parser.getAttributeValue(null, "stop").orEmpty())
            if (start == null || end == null || end <= start ||
                end <= now - PAST_WINDOW_MS || start >= now + FUTURE_WINDOW_MS) {
                skip(parser)
                continue
            }
            var title = ""
            var description = ""
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.END_TAG && parser.depth == 2) break
                if (parser.eventType != XmlPullParser.START_TAG || parser.depth != 3) continue
                when (parser.name) {
                    "title" -> if (title.isEmpty()) title = readText(parser, 240) else skip(parser)
                    "desc" -> if (description.isEmpty()) description = readText(parser, 900) else skip(parser)
                    else -> skip(parser)
                }
            }
            if (title.isNotBlank()) {
                if (++count > MAX_PROGRAMMES) {
                    throw EpgLoadException("The provider’s guide has too many matching programmes.", "GUIDE_COUNT")
                }
                result.getOrPut(id) { mutableListOf() }.add(EpgProgramme(start, end, title, description))
            }
        }
        return result.mapValues { (_, rows) -> rows.distinctBy { it.start to it.title }.sortedBy { it.start } }
    }

    private fun skip(parser: XmlPullParser) {
        val start = parser.depth
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.END_TAG && parser.depth == start) return
        }
    }

    private fun readText(parser: XmlPullParser, limit: Int): String {
        val start = parser.depth
        val result = StringBuilder()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.END_TAG && parser.depth == start) break
            if (parser.eventType == XmlPullParser.TEXT && result.length < limit) {
                result.append(parser.text.take(limit - result.length))
            }
        }
        return result.toString().trim()
    }

    fun readCache(context: Context, key: String): EpgGuide? = runCatching {
        DataInputStream(BufferedInputStream(cache(context).openRead())).use { input ->
            if (input.readUTF() != key) return null
            val fetchedAt = input.readLong()
            val count = input.readInt()
            require(count in 0..MAX_PROGRAMMES)
            val stored = mutableMapOf<String, MutableList<EpgProgramme>>()
            repeat(count) {
                val id = input.readUTF()
                val programme = EpgProgramme(input.readLong(), input.readLong(), input.readUTF(), input.readUTF())
                stored.getOrPut(id) { mutableListOf() }.add(programme)
            }
            EpgGuide(fetchedAt, stored)
        }
    }.getOrNull()

    @Synchronized
    fun writeCache(context: Context, key: String, guide: EpgGuide) {
        val file = cache(context)
        val stream = file.startWrite()
        try {
            val output = DataOutputStream(stream.buffered())
            output.writeUTF(key)
            output.writeLong(guide.fetchedAt)
            output.writeInt(guide.programmes.values.sumOf { it.size })
            guide.programmes.forEach { (id, programmes) -> programmes.forEach {
                output.writeUTF(id)
                output.writeLong(it.start)
                output.writeLong(it.end)
                output.writeUTF(it.title)
                output.writeUTF(it.description)
            } }
            output.flush()
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    private fun cache(context: Context) = AtomicFile(File(context.filesDir, "epg-cache-v1"))
}
