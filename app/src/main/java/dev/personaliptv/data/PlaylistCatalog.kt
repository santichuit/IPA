package dev.personaliptv.data

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.TimeUnit

internal sealed interface CatalogSource {
    data class Playlist(val address: String) : CatalogSource
    data class Server(val login: XtreamSource.Login) : CatalogSource
}

internal object PlaylistCatalog {
    const val LAST_SUCCESS = "playlist_last_success"
    const val LAST_FAILURE = "playlist_last_failure"
    private const val LAST_DAILY_ATTEMPT = "playlist_last_daily_attempt"
    private const val READER = "playlist_reader"
    private val intervalMs = TimeUnit.DAYS.toMillis(1)
    private val lock = Any()

    fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun savedSource(prefs: SharedPreferences): CatalogSource? {
        prefs.getString("playlist", null)?.takeIf(String::isNotBlank)?.let { return CatalogSource.Playlist(it) }
        val server = prefs.getString("xtream_server", null) ?: return null
        val username = prefs.getString("xtream_username", null) ?: return null
        val password = prefs.getString("xtream_password", null) ?: return null
        return CatalogSource.Server(XtreamSource.Login(server, username, password))
    }

    fun isRemote(source: CatalogSource?): Boolean = when (source) {
        is CatalogSource.Server -> true
        is CatalogSource.Playlist -> source.address.startsWith("http://", true) ||
            source.address.startsWith("https://", true)
        null -> false
    }

    fun remainingDelayMs(lastSuccess: Long, lastAttempt: Long, now: Long): Long {
        val last = maxOf(lastSuccess.takeIf { it <= now } ?: 0L, lastAttempt.takeIf { it <= now } ?: 0L)
        return if (last <= 0L) 0L else (intervalMs - (now - last)).coerceAtLeast(0L)
    }

    fun remainingDelayMs(prefs: SharedPreferences): Long = remainingDelayMs(
        prefs.getLong(LAST_SUCCESS, 0), prefs.getLong(LAST_DAILY_ATTEMPT, 0), System.currentTimeMillis())

    fun importSource(context: Context, db: AppDatabase, source: CatalogSource, name: String): Int = synchronized(lock) {
        val (channels, reader) = read(context, source, null)
        db.replaceChannels(channels)
        val edit = preferences(context).edit().putString(READER, reader).putString("profile_name", name)
        when (source) {
            is CatalogSource.Playlist -> edit.putString("playlist", source.address)
            is CatalogSource.Server -> edit.remove("playlist")
                .putString("xtream_server", source.login.server)
                .putString("xtream_username", source.login.username)
                .putString("xtream_password", source.login.password)
        }
        edit.putLong(LAST_SUCCESS, System.currentTimeMillis()).remove(LAST_FAILURE).remove(LAST_DAILY_ATTEMPT).apply()
        channels.size
    }

    fun dailyRefresh(context: Context, stopped: () -> Boolean) = synchronized(lock) {
        val prefs = preferences(context)
        val source = savedSource(prefs) ?: return@synchronized
        if (stopped() || !isRemote(source) || remainingDelayMs(prefs) > 0) return@synchronized
        val attemptedAt = System.currentTimeMillis()
        val completed = runCatching {
            AppDatabase(context).use { db ->
                val reader = prefs.getString(READER, null) ?: legacyReader(source, db)
                val (channels, usedReader) = read(context, source, reader)
                if (stopped()) return@synchronized
                db.replaceChannels(channels)
                prefs.edit().putString(READER, usedReader).remove(LAST_FAILURE)
                    .putLong(LAST_DAILY_ATTEMPT, attemptedAt)
                    .putLong(LAST_SUCCESS, System.currentTimeMillis()).commit()
            }
        }
        if (completed.isFailure && !stopped()) {
            prefs.edit().putLong(LAST_DAILY_ATTEMPT, attemptedAt).putLong(LAST_FAILURE, attemptedAt).commit()
        }
    }

    private fun legacyReader(source: CatalogSource, db: AppDatabase): String? {
        if (source !is CatalogSource.Playlist) return null
        val login = XtreamSource.fromM3uUrl(source.address) ?: return null
        val saved = db.channels()
        if (saved.isEmpty()) return null
        return if (XtreamSource.hasCatalogIdentity(login, saved)) "xtream" else "m3u"
    }

    private fun read(context: Context, source: CatalogSource, previousReader: String?): Pair<List<Channel>, String> {
        fun requireChannels(channels: List<Channel>): List<Channel> =
            channels.also { require(it.isNotEmpty()) { "Source returned no live channels" } }
        return when (source) {
            is CatalogSource.Server -> requireChannels(XtreamSource.read(source.login)) to "xtream"
            is CatalogSource.Playlist -> {
                val fallback = XtreamSource.fromM3uUrl(source.address)
                if (previousReader == "xtream" && fallback != null) {
                    requireChannels(XtreamSource.read(fallback)) to "xtream"
                } else {
                    runCatching { requireChannels(PlaylistSource.read(context, source.address)) to "m3u" }
                        .getOrElse { error ->
                            if (previousReader != null || fallback == null) throw error
                            requireChannels(XtreamSource.read(fallback)) to "xtream"
                        }
                }
            }
        }
    }
}
