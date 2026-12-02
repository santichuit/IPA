package dev.personaliptv.data

import android.net.Uri
import android.util.JsonReader
import android.util.JsonToken
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/** Provider-authorized Xtream-compatible live catalog import. */
object XtreamSource {
    private const val USER_AGENT = "PersonalIPTV/0.1"
    private const val MAX_JSON_BYTES = 24L * 1024 * 1024
    private val numericId = Regex("[0-9]+")

    data class Login(val server: String, val username: String, val password: String, val output: String = "ts") {
        fun normalized(): Login {
            val uri = URI(server.trim())
            require(uri.scheme?.lowercase() in setOf("http", "https") && uri.host != null && uri.userInfo == null) {
                "Enter an HTTP(S) server URL"
            }
            require(username.isNotBlank() && password.isNotBlank()) { "Enter username and password" }
            val path = uri.path.orEmpty().trimEnd('/').let {
                if (it.endsWith("/get.php") || it.endsWith("/player_api.php")) it.substringBeforeLast('/') else it
            }
            val base = "${uri.scheme.lowercase()}://${uri.rawAuthority}$path".trimEnd('/')
            return copy(server = base, output = if (output == "m3u8") "m3u8" else "ts")
        }

        fun apiUrl(action: String? = null): String = buildString {
            append(server).append("/player_api.php?username=").append(Uri.encode(username))
            append("&password=").append(Uri.encode(password))
            if (action != null) append("&action=").append(Uri.encode(action))
        }

        fun streamUrl(id: String): String = "$server/live/${Uri.encode(username)}/${Uri.encode(password)}/$id.$output"

        fun xmltvUrl(): String = "$server/xmltv.php?username=${Uri.encode(username)}&password=${Uri.encode(password)}"
    }

    fun fromM3uUrl(source: String): Login? = runCatching {
        val uri = Uri.parse(source)
        if (uri.scheme !in listOf("http", "https") || !uri.path.orEmpty().endsWith("/get.php")) return@runCatching null
        val username = uri.getQueryParameter("username") ?: return@runCatching null
        val password = uri.getQueryParameter("password") ?: return@runCatching null
        Login("${uri.scheme}://${uri.authority}${uri.path.orEmpty().substringBeforeLast('/')}", username, password,
            uri.getQueryParameter("output") ?: "ts").normalized()
    }.getOrNull()

    internal fun hasCatalogIdentity(login: Login, channels: List<Channel>): Boolean {
        val playlistKey = M3uParser.sha256(login.server)
        return channels.any { channel ->
            val streamId = Uri.parse(channel.url).lastPathSegment?.substringBeforeLast('.') ?: return@any false
            streamId.matches(numericId) && channel.id == catalogId(playlistKey, streamId)
        }
    }

    private fun catalogId(playlistKey: String, streamId: String) = M3uParser.sha256("$playlistKey|xtream|$streamId")

    fun read(loginInput: Login): List<Channel> {
        val login = loginInput.normalized()
        val auth = fetch(login.apiUrl(), 64 * 1024).use { input ->
            JSONObject(InputStreamReader(input, Charsets.UTF_8).readText())
        }
        val userInfo = auth.optJSONObject("user_info") ?: error("Provider did not return account information")
        require(userInfo.optInt("auth") == 1) { "Provider rejected this login" }
        val allowed = userInfo.optJSONArray("allowed_output_formats")
        if (allowed != null && (0 until allowed.length()).none { allowed.optString(it) == login.output }) {
            error("Provider does not allow ${login.output.uppercase()} output")
        }
        val categories = parseCategories(login)
        return parseStreams(login, categories)
    }

    private fun parseCategories(login: Login): Map<String, String> = fetch(login.apiUrl("get_live_categories"), MAX_JSON_BYTES).use { input ->
        val result = HashMap<String, String>()
        JsonReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
            reader.beginArray()
            while (reader.hasNext()) {
                var id = ""
                var name = ""
                reader.beginObject()
                while (reader.hasNext()) when (reader.nextName()) {
                    "category_id" -> id = reader.stringOrEmpty()
                    "category_name" -> name = reader.stringOrEmpty().take(160)
                    else -> reader.skipValue()
                }
                reader.endObject()
                if (id.isNotBlank()) result[id] = name.ifBlank { "Other" }
            }
            reader.endArray()
        }
        result
    }

    private fun parseStreams(login: Login, categories: Map<String, String>): List<Channel> =
        fetch(login.apiUrl("get_live_streams"), MAX_JSON_BYTES).use { input ->
            val channels = ArrayList<Channel>()
            val playlistKey = M3uParser.sha256(login.server)
            JsonReader(BufferedReader(InputStreamReader(input, Charsets.UTF_8), 64 * 1024)).use { reader ->
                reader.beginArray()
                while (reader.hasNext()) {
                    var streamId = ""
                    var name = ""
                    var categoryId = ""
                    var icon = ""
                    var epgId = ""
                    var directSource = ""
                    reader.beginObject()
                    while (reader.hasNext()) when (reader.nextName()) {
                        "stream_id" -> streamId = reader.stringOrEmpty()
                        "name" -> name = reader.stringOrEmpty().take(300)
                        "category_id" -> categoryId = reader.stringOrEmpty()
                        "stream_icon" -> icon = reader.stringOrEmpty().take(2048)
                        "epg_channel_id" -> epgId = reader.stringOrEmpty().take(300)
                        "direct_source" -> directSource = reader.stringOrEmpty()
                        else -> reader.skipValue()
                    }
                    reader.endObject()
                    if (streamId.matches(numericId) && name.isNotBlank()) {
                        val directScheme = runCatching { URI(directSource).scheme?.lowercase() }.getOrNull()
                        val url = if (directScheme == "http" || directScheme == "https") directSource else login.streamUrl(streamId)
                        channels += Channel(
                            id = catalogId(playlistKey, streamId),
                            name = name, group = categories[categoryId] ?: "Other", tvgId = epgId,
                            logo = icon, url = url, headers = mapOf("User-Agent" to USER_AGENT)
                        )
                        require(channels.size <= M3uParser.MAX_CHANNELS) { "Catalog has too many channels" }
                    }
                }
                reader.endArray()
            }
            channels
        }

    private fun JsonReader.stringOrEmpty(): String = if (peek() == JsonToken.NULL) {
        nextNull(); ""
    } else nextString()

    private fun fetch(url: String, limit: Long): java.io.InputStream {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = true
        connection.useCaches = false
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Accept", "application/json")
        val status = connection.responseCode
        if (status !in 200..299) {
            connection.disconnect()
            error("Provider API returned HTTP $status")
        }
        return object : BoundedInputStream(connection.inputStream, limit) {
            override fun close() {
                super.close()
                connection.disconnect()
            }
        }
    }
}
