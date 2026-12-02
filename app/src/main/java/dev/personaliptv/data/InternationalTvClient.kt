package dev.personaliptv.data

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Personal, on-device lookup of the country-by-country listings on match pages. */
internal class InternationalTvClient {
    internal data class ScheduledMatch(val path: String, val home: String, val away: String, val kickoff: Long?)
    private data class CachedPage(val fetchedAt: Long, val broadcasts: List<MatchBroadcast>)
    private val schedules = mutableMapOf<String, Pair<Long, List<ScheduledMatch>>>()
    private val pages = ConcurrentHashMap<String, CachedPage>()

    fun enrich(matches: List<LiveMatch>): Pair<List<LiveMatch>, String> {
        if (matches.isEmpty()) return matches to ""
        val now = System.currentTimeMillis()
        var anyScheduleLoaded = false
        fun listing(path: String): List<ScheduledMatch> = runCatching {
            schedules[path]?.takeIf { now - it.first in 0 until 10 * 60_000L }?.second
                ?: parseSchedule(request("https://www.livesoccertv.com$path")).also { schedules[path] = now to it }
        }.onSuccess { if (it.isNotEmpty()) anyScheduleLoaded = true }.getOrDefault(emptyList())
        schedules.entries.removeAll { now - it.value.first !in 0 until 10 * 60_000L }
        val matchedUrls = matches.mapNotNull { match ->
            val date = match.kickoff?.let { Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate() }
            val dated = date?.let { findPage(match, listing("/schedules/$it/")) }
            val path = dated ?: findPage(match, listing("/schedules/"))
            path?.let { match.id to it }
        }
        if (!anyScheduleLoaded) {
            return matches to "International TV listings unavailable; showing ESPN listings"
        }
        val urls = matchedUrls.take(20).toMap()
        if (urls.isEmpty()) return matches to "No matching International TV page found"
        // Restrict parallelism and reuse pages: opening Sports every five minutes must not refetch them.
        val pool = Executors.newFixedThreadPool(2)
        val tasks = urls.map { (id, path) -> id to pool.submit(Callable {
            pages[path]?.takeIf { now - it.fetchedAt < 30 * 60_000L }?.broadcasts ?: run {
                val parsed = parseInternationalTv(request("https://www.livesoccertv.com$path"))
                if (parsed.isNotEmpty()) pages[path] = CachedPage(now, parsed)
                parsed
            }
        }) }
        val found = HashMap<String, List<MatchBroadcast>>()
        var failed = 0
        try {
            tasks.forEach { (id, task) ->
                val result = runCatching { task.get(12, TimeUnit.SECONDS) }.getOrNull()
                if (result.isNullOrEmpty()) failed++ else found[id] = result
            }
        } finally { pool.shutdownNow() }
        val enriched = matches.map { match ->
            found[match.id]?.let { match.copy(broadcasts = it, broadcastSource = "LiveSoccerTV") } ?: match
        }
        val warning = when {
            failed > 0 -> "$failed International TV match pages unavailable; ESPN listings shown for them"
            matchedUrls.size > urls.size -> "International TV lookup limited to 20 fixtures per refresh"
            urls.size < matches.size -> "International TV pages were not found for every fixture"
            else -> ""
        }
        return enriched to warning
    }

    internal fun findPage(match: LiveMatch, listings: List<ScheduledMatch>): String? {
        return listings.asSequence().filter { candidate ->
            val teamsMatch = (sameTeam(match.home, candidate.home) && sameTeam(match.away, candidate.away)) ||
                (sameTeam(match.home, candidate.away) && sameTeam(match.away, candidate.home))
            teamsMatch && (candidate.kickoff == null || match.kickoff == null ||
                kotlin.math.abs(candidate.kickoff - match.kickoff) <= 3 * 60 * 60_000L)
        }.minByOrNull {
            if (it.kickoff != null && match.kickoff != null) kotlin.math.abs(it.kickoff - match.kickoff)
            else Long.MAX_VALUE
        }?.path
    }

    private fun sameTeam(a: String, b: String): Boolean = teamKey(a) == teamKey(b)

    private fun teamKey(name: String): String {
        val key = SportsNames.normalize(name)
        return when (key) {
            "inter milan", "internazionale milano", "internazionale" -> "internazionale"
            "bayern munich", "bayern munchen" -> "bayern munchen"
            "man utd", "manchester utd", "manchester united" -> "manchester united"
            "paris saint germain", "paris sg", "psg" -> "paris saint germain"
            "borussia monchengladbach", "borussia m gladbach" -> "borussia monchengladbach"
            "fc cologne", "1 fc koln", "fc koln", "koln" -> "koln"
            else -> {
                val tokens = key.split(' ').toMutableList()
                if (tokens.size > 2 && tokens[0] == "1" && tokens[1] == "fc") tokens.removeAt(0)
                if (tokens.size > 1 && tokens.first() in clubPrefixes) tokens.removeAt(0)
                if (tokens.size > 1 && tokens.last() in clubSuffixes) tokens.removeAt(tokens.lastIndex)
                tokens.joinToString(" ")
            }
        }
    }

    private val clubPrefixes = setOf("fc", "sc", "afc", "cf", "vfl", "vfb")
    private val clubSuffixes = setOf("fc", "sc", "afc", "cf")

    internal fun parseSchedule(html: String): List<ScheduledMatch> {
        val rows = Regex("<tr\\b[^>]*\\bdata-timer=[\"'][^\"']*[\"'][^>]*>.*?</tr>", RegexOption.DOT_MATCHES_ALL)
        val anchor = Regex("<a\\b[^>]*\\bid=[\"']g\\d+[\"'][^>]*>", RegexOption.DOT_MATCHES_ALL)
        val kickoff = Regex("\\bid=[\"']ko\\d+[\"'][^>]*\\bdv=[\"'](\\d{12,14})[\"']")
        return rows.findAll(html).mapNotNull { row ->
            val tag = anchor.find(row.value)?.value ?: return@mapNotNull null
            val path = attribute(tag, "href")?.substringBefore('#')?.takeIf {
                it.matches(Regex("/match/[a-z0-9-]+/[a-z0-9]+"))
            } ?: return@mapNotNull null
            val title = attribute(tag, "title")?.let(::plainText) ?: return@mapNotNull null
            val teams = title.split(Regex("\\s+vs\\.?\\s+", RegexOption.IGNORE_CASE), limit = 2)
            if (teams.size != 2) return@mapNotNull null
            ScheduledMatch(path, teams[0], teams[1], kickoff.find(row.value)?.groupValues?.get(1)?.toLongOrNull())
        }.distinctBy { it.path }.toList()
    }

    internal fun parseInternationalTv(html: String): List<MatchBroadcast> {
        val section = html.substringAfter("id='dynamic-international-tv'", "")
            .ifEmpty { html.substringAfter("id=\"dynamic-international-tv\"", "") }
        val table = Regex("<table\\b[^>]*\\bichannels\\b[^>]*>(.*?)</table>", RegexOption.DOT_MATCHES_ALL)
            .find(section)?.groupValues?.get(1) ?: return emptyList()
        val rows = Regex("<tr\\b[^>]*>(.*?)</tr>", RegexOption.DOT_MATCHES_ALL)
        val countryTag = Regex("<span\\b[^>]*\\bclass=[\"']flag[^\"']*[\"'][^>]*>(.*?)</span>", RegexOption.DOT_MATCHES_ALL)
        val stationTag = Regex("<a\\b[^>]*>(.*?)</a>", RegexOption.DOT_MATCHES_ALL)
        return rows.findAll(table).flatMap { row ->
            val country = countryTag.find(row.value)?.groupValues?.get(1)?.let(::plainText).orEmpty()
            if (country.isBlank()) return@flatMap emptySequence()
            stationTag.findAll(row.value).mapNotNull { tag ->
                val name = plainText(tag.groupValues[1])
                if (name.isBlank()) null else MatchBroadcast(
                    "lstv:${SportsNames.normalize(name)}", name, country,
                    if (isStreaming(name)) "STREAMING" else "TV"
                )
            }
        }.distinctBy { "${it.id}|${it.country}" }.toList()
    }

    private fun isStreaming(name: String): Boolean {
        val key = SportsNames.normalize(name)
        return name.contains('+') || listOf(" app", " connect", " streaming", " online", " play", " now").any {
            key.endsWith(it) || key.contains("$it ")
        } || key in setOf("fubotv", "peacock", "paramount plus", "disney plus")
    }

    private fun attribute(tag: String, name: String): String? {
        val match = Regex("\\b$name=(?:\"([^\"]*)\"|'([^']*)')").find(tag) ?: return null
        return match.groupValues[1].ifEmpty { match.groupValues[2] }
    }

    private fun plainText(value: String): String = value.replace(Regex("<[^>]*>"), "")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&apos;", "'").replace("&nbsp;", " ")
        .replace(Regex("&#(x[0-9a-fA-F]+|\\d+);")) { match ->
            val raw = match.groupValues[1]
            val code = if (raw.startsWith('x')) raw.drop(1).toIntOrNull(16) else raw.toIntOrNull()
            code?.let { runCatching { String(Character.toChars(it)) }.getOrNull() } ?: match.value
        }.trim()

    private fun request(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            requestMethod = "GET"
            setRequestProperty("Accept", "text/html")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android 13; Mobile) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
        }
        return try {
            if (connection.responseCode !in 200..299) error("International TV HTTP ${connection.responseCode}")
            connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > 900_000) error("International TV page too large")
                    output.write(buffer, 0, count)
                }
                output.toString("UTF-8")
            }
        } finally { connection.disconnect() }
    }
}
