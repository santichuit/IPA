package dev.personaliptv.dvr

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.documentfile.provider.DocumentFile
import dev.personaliptv.MainActivity
import dev.personaliptv.data.AppDatabase
import dev.personaliptv.data.Recording
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class RecordingService : Service() {
    companion object {
        const val ACTION_START = "dev.personaliptv.START_RECORDING"
        const val ACTION_STOP = "dev.personaliptv.STOP_RECORDING"
        const val EXTRA_ID = "id"
        const val EXTRA_NAME = "name"
        const val EXTRA_URL = "url"
        const val EXTRA_HEADERS = "headers"
        const val EXTRA_TREE = "tree"
        private const val CHANNEL = "dvr"
        private const val NOTIFICATION_ID = 10
        private const val SEGMENT_MS = 30_000L
    }

    private val stopping = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())
    private var worker: Thread? = null
    private var connection: HttpURLConnection? = null
    private var relay: LiveRelay? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(
            NotificationChannel(CHANNEL, "Recordings", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopping.set(true)
            connection?.disconnect()
            return START_NOT_STICKY
        }
        if (intent?.action != ACTION_START || worker?.isAlive == true) return START_NOT_STICKY
        val id = intent.getStringExtra(EXTRA_ID) ?: return START_NOT_STICKY
        val name = intent.getStringExtra(EXTRA_NAME) ?: return START_NOT_STICKY
        val url = intent.getStringExtra(EXTRA_URL) ?: return START_NOT_STICKY
        val tree = intent.getStringExtra(EXTRA_TREE) ?: return START_NOT_STICKY
        @Suppress("DEPRECATION")
        val headers = (intent.getSerializableExtra(EXTRA_HEADERS) as? Map<*, *>)
            ?.mapNotNull { (key, value) -> if (key is String && value is String) key to value else null }
            ?.toMap() ?: emptyMap()
        stopping.set(false)
        val notification = notification("Starting $name")
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(NOTIFICATION_ID, notification)
        worker = Thread({ record(id, name, url, headers, tree) }, "iptv-recorder").apply { start() }
        return START_NOT_STICKY
    }

    private fun record(channelId: String, name: String, url: String, headers: Map<String, String>, treeUri: String) {
        val db = AppDatabase(this)
        val recordId = UUID.randomUUID().toString()
        var row: Recording? = null
        var failed: String? = null
        try {
            val root = RecordingStorage.root(this, treeUri) ?: error("Recording folder unavailable")
            if (!root.canWrite()) error("Recording folder is read-only")
            val recordings = root.findFile("Recordings") ?: root.createDirectory("Recordings") ?: error("Cannot create recording directory")
            val folder = recordings.createDirectory(recordId) ?: error("Cannot create recording folder")
            row = Recording(recordId, name, System.currentTimeMillis(), null, 0, "RECORDING", treeUri, folder.uri.toString())
            db.addRecording(row)
            val source = URL(url).openConnection() as HttpURLConnection
            connection = source
            source.connectTimeout = 10_000
            source.readTimeout = 15_000
            source.instanceFollowRedirects = true
            headers.forEach { (key, value) -> if (key.lowercase() in setOf("user-agent", "referer", "origin")) source.setRequestProperty(key, value) }
            val code = source.responseCode
            if (code !in 200..299) error("Stream unavailable (HTTP $code)")
            val type = source.contentType.orEmpty().lowercase()
            if (type.contains("mpegurl") || type.contains("m3u8") || URL(url).path.endsWith(".m3u8", true)) {
                error("HLS recording is not yet supported; MPEG-TS only")
            }
            relay = LiveRelay(recordId)
            main.post {
                RecordingRuntime.channelId = channelId
                RecordingRuntime.relayUrl = relay?.url
                RecordingRuntime.status = "Recording $name"
            }
            updateNotification("Recording $name")
            copyTransportStream(BufferedInputStream(source.inputStream, 188 * 256), folder, row, db)
        } catch (e: Exception) {
            if (!stopping.get()) failed = if (e is java.io.IOException) "Network or storage I/O error"
                else e.message?.replace(Regex("https?://\\S+"), "[source]")?.take(120) ?: "Recording failed"
        } finally {
            connection?.disconnect()
            connection = null
            relay?.close()
            relay = null
            row?.let {
                val last = db.recording(it.id) ?: it
                db.saveRecording(last.copy(endedAt = System.currentTimeMillis(),
                    status = when {
                        last.bytes == 0L -> "FAILED"
                        failed == null -> "COMPLETED"
                        else -> "PARTIAL"
                    }, error = failed ?: if (last.bytes == 0L) "No media was recorded" else null))
            }
            main.post {
                RecordingRuntime.channelId = null
                RecordingRuntime.relayUrl = null
                RecordingRuntime.status = failed ?: "Idle"
            }
            db.close()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun copyTransportStream(input: BufferedInputStream, folder: DocumentFile, initial: Recording, db: AppDatabase) {
        val packets = ByteArray(188)
        var segment: DocumentFile? = null
        var output: java.io.OutputStream? = null
        var segmentStart = System.currentTimeMillis()
        var sequence = 0
        var bytes = 0L
        val relayChunk = ByteArray(188 * 64)
        var relayLength = 0
        val completed = ArrayList<Pair<DocumentFile, Long>>()

        fun finishSegment() {
            output?.flush()
            output?.close()
            output = null
            segment?.let { completed += it to (System.currentTimeMillis() - segmentStart).coerceAtLeast(1) }
            segment = null
            if (completed.isNotEmpty()) writeIndex(folder, completed, false)
            db.saveRecording(initial.copy(bytes = bytes))
        }

        try {
            while (!stopping.get()) {
                var offset = 0
                while (offset < 188) {
                    val count = input.read(packets, offset, 188 - offset)
                    if (count < 0) error("Stream ended before recording was stopped")
                    offset += count
                }
                if (offset < 188) break
                if (packets[0] != 0x47.toByte()) error("Stream is not MPEG-TS")
                val pid = ((packets[1].toInt() and 0x1f) shl 8) or (packets[2].toInt() and 0xff)
                val pat = pid == 0 && (packets[1].toInt() and 0x40) != 0
                val now = System.currentTimeMillis()
                if (segment != null && now - segmentStart >= SEGMENT_MS && pat) finishSegment()
                if (segment == null) {
                    // A segment starts at a PAT so Media3 can discover its program map.
                    if (!pat) continue
                    sequence++
                    segment = RecordingStorage.createFile(folder, "video/mp2t", "part_%06d.ts".format(sequence))
                        ?: error("Storage write failed")
                    output = BufferedOutputStream(contentResolver.openOutputStream(segment!!.uri, "w") ?: error("Storage write failed"), 188 * 512)
                    segmentStart = now
                }
                output!!.write(packets)
                packets.copyInto(relayChunk, relayLength)
                relayLength += 188
                if (relayLength == relayChunk.size) {
                    relay?.offer(relayChunk.copyOf())
                    relayLength = 0
                }
                bytes += 188
                if (bytes % (188 * 8192L) == 0L) db.saveRecording(initial.copy(bytes = bytes))
            }
        } catch (e: Exception) {
            if (!stopping.get()) throw e
        } finally {
            if (segment != null) runCatching { finishSegment() }
            if (completed.isNotEmpty()) runCatching { writeIndex(folder, completed, true) }
            runCatching { output?.close() }
        }
    }

    private fun writeIndex(folder: DocumentFile, segments: List<Pair<DocumentFile, Long>>, ended: Boolean) {
        val index = folder.findFile("index.m3u8") ?: RecordingStorage.createFile(folder, "application/vnd.apple.mpegurl", "index.m3u8")
            ?: error("Cannot create recording index")
        val target = segments.maxOf { ((it.second + 999) / 1000).toInt() }.coerceAtLeast(1)
        val manifest = buildString {
            append("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-PLAYLIST-TYPE:EVENT\n#EXT-X-MEDIA-SEQUENCE:0\n#EXT-X-TARGETDURATION:$target\n")
            segments.forEach { (file, duration) ->
                append("#EXTINF:${duration / 1000.0},\n")
                append(file.uri).append('\n')
            }
            if (ended) append("#EXT-X-ENDLIST\n")
        }
        contentResolver.openOutputStream(index.uri, "wt")?.use { it.write(manifest.toByteArray(Charsets.UTF_8)) }
            ?: error("Cannot update recording index")
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, RecordingService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL).setContentTitle("Personal IPTV").setContentText(text)
            .setSmallIcon(android.R.drawable.presence_video_online).setContentIntent(open)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stop).setOngoing(true).build()
    }

    private fun updateNotification(text: String) = (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
        .notify(NOTIFICATION_ID, notification(text))

    override fun onDestroy() {
        stopping.set(true)
        connection?.disconnect()
        relay?.close()
        super.onDestroy()
    }
}
