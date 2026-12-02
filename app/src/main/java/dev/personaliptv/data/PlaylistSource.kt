package dev.personaliptv.data

import android.content.Context
import android.net.Uri
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object PlaylistSource {
    const val MAX_BYTES = 24L * 1024 * 1024

    fun read(context: Context, source: String): List<Channel> {
        val uri = Uri.parse(source)
        return open(context, source).use { input ->
            val bounded = BoundedInputStream(input, MAX_BYTES)
            val reader = BufferedReader(InputStreamReader(bounded, Charsets.UTF_8), 64 * 1024)
            val identity = if (uri.scheme == "http" || uri.scheme == "https")
                "${uri.scheme}://${uri.host}${uri.path}" else source
            M3uParser.parse(reader, M3uParser.sha256(identity))
        }
    }

    internal fun guideUrl(context: Context, source: String): String? =
        open(context, source).buffered().use { input ->
            val header = java.io.ByteArrayOutputStream()
            repeat(16_384) {
                val byte = input.read()
                if (byte == -1 || byte == 10) return@use M3uParser.guideUrl(header.toString("UTF-8"), source)
                header.write(byte)
            }
            null
        }

    private fun open(context: Context, source: String): InputStream {
        val uri = Uri.parse(source)
        return when (uri.scheme?.lowercase()) {
            "content" -> context.contentResolver.openInputStream(uri) ?: error("Cannot open playlist")
            "http", "https" -> {
                val connection = URL(source).openConnection() as HttpURLConnection
                connection.connectTimeout = 10_000
                connection.readTimeout = 20_000
                connection.instanceFollowRedirects = true
                connection.useCaches = false
                try {
                    val status = connection.responseCode
                    require(status in 200..299) { "Playlist download failed (HTTP $status)" }
                    object : java.io.FilterInputStream(connection.inputStream) {
                        override fun close() {
                            try { super.close() } finally { connection.disconnect() }
                        }
                    }
                } catch (failure: Exception) {
                    connection.disconnect()
                    throw failure
                }
            }
            else -> error("Select an M3U file or enter an HTTP(S) URL")
        }
    }
}

internal class InputLimitExceededException : IllegalStateException("Input exceeds size limit")

open class BoundedInputStream(private val source: InputStream, private val limit: Long) : InputStream() {
    private var count = 0L
    override fun read(): Int {
        val value = source.read()
        if (value >= 0 && ++count > limit) throw InputLimitExceededException()
        return value
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val n = source.read(buffer, offset, minOf(length, (limit - count + 1).coerceAtLeast(1).toInt()))
        if (n > 0 && (count + n).also { count = it } > limit) throw InputLimitExceededException()
        return n
    }
    override fun close() = source.close()
}
