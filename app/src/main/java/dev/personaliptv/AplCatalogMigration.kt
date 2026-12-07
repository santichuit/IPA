package dev.personaliptv

import android.content.Context
import android.net.Uri
import dev.personaliptv.data.AppDatabase
import dev.personaliptv.data.BoundedInputStream
import dev.personaliptv.data.Channel
import dev.personaliptv.data.M3uParser
import dev.personaliptv.data.CatalogSource
import dev.personaliptv.data.PlaylistCatalog
import dev.personaliptv.data.PlaylistSource
import org.json.JSONArray
import org.json.JSONObject

object AplCatalogMigration {
    // Keep playlist URLs in memory while the native football guide opens.
    private var footballChannels = emptyList<Channel>()

    @JvmStatic
    fun stageFootballChannels(json: String) {
        footballChannels = parseFootballChannels(json)
    }

    @JvmStatic
    fun parseFootballChannels(json: String): List<Channel> = runCatching {
            val rows = JSONArray(json)
            buildList {
                for (i in 0 until rows.length()) {
                    val row = rows.optJSONObject(i) ?: continue
                    val url = row.optString("url")
                    if (Uri.parse(url).scheme?.lowercase() !in setOf("http", "https")) continue
                    val name = row.optString("name")
                    if (name.isBlank()) continue
                    val headers = row.optString("userAgent").takeIf { it.isNotBlank() }
                        ?.let { mapOf("User-Agent" to it) }.orEmpty()
                    add(Channel(M3uParser.sha256("apl-football:$url"), name, row.optString("group"),
                        row.optString("tvgId"), row.optString("logo"), url, headers, row.optBoolean("favorite")))
                }
            }
        }.getOrDefault(emptyList())

    fun takeFootballChannels(): List<Channel> = footballChannels.also { footballChannels = emptyList() }

    @JvmStatic
    fun source(context: Context): String {
        val prefs = PlaylistCatalog.preferences(context)
        val result = JSONObject()
        when (val saved = PlaylistCatalog.savedSource(prefs)) {
            is CatalogSource.Playlist -> {
                result.put("type", "m3u")
                if (PlaylistCatalog.isRemote(saved)) result.put("url", saved.address)
                else result.put("ipaLocal", true)
            }
            is CatalogSource.Server -> result
                .put("type", "xtream")
                .put("server", saved.login.server)
                .put("user", saved.login.username)
                .put("pass", saved.login.password)
            null -> return ""
        }
        return result.put("id", "ipa-original")
            .put("name", prefs.getString("profile_name", "").orEmpty())
            .put("epg", prefs.getString("epg_url", "").orEmpty())
            .toString()
    }

    @JvmStatic
    fun localPlaylist(context: Context): String {
        val saved = PlaylistCatalog.savedSource(PlaylistCatalog.preferences(context)) as? CatalogSource.Playlist
            ?: return ""
        val uri = Uri.parse(saved.address)
        if (uri.scheme != "content") return ""
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { content ->
                BoundedInputStream(content, PlaylistSource.MAX_BYTES).bufferedReader().readText()
            }.orEmpty()
        }.getOrDefault("")
    }

    @JvmStatic
    fun favorites(context: Context): String = AppDatabase(context).use { db ->
        JSONArray().apply {
            for (channel in db.channels(favoritesOnly = true)) {
                put(JSONObject().put("name", channel.name).put("group", channel.group).put("url", channel.url))
            }
        }.toString()
    }
}
