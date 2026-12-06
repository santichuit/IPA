package dev.personaliptv

import android.content.Context
import android.net.Uri
import dev.personaliptv.data.AppDatabase
import dev.personaliptv.data.BoundedInputStream
import dev.personaliptv.data.CatalogSource
import dev.personaliptv.data.PlaylistCatalog
import dev.personaliptv.data.PlaylistSource
import org.json.JSONArray
import org.json.JSONObject

object AplCatalogMigration {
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
