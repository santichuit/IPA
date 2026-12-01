package dev.personaliptv.dvr

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean

/** One local video consumer. Slow playback cannot block disk writes. */
class LiveRelay(private val token: String) : AutoCloseable {
    private val running = AtomicBoolean(true)
    private val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
    private val queue = ArrayBlockingQueue<ByteArray>(128)
    @Volatile private var client: Socket? = null
    val url = "http://127.0.0.1:${server.localPort}/$token.ts"

    init {
        Thread({ acceptLoop() }, "iptv-relay").apply { isDaemon = true }.start()
    }

    fun offer(packet: ByteArray) {
        if (client != null && !queue.offer(packet)) {
            // Restart this consumer on overflow; the recorder continues uninterrupted.
            client?.close()
            client = null
            queue.clear()
        }
    }

    private fun acceptLoop() {
        while (running.get()) {
            val socket = try { server.accept() } catch (_: Exception) { break }
            try {
                socket.soTimeout = 10_000
                val input = socket.getInputStream().bufferedReader()
                val request = input.readLine() ?: ""
                var line: String?
                do { line = input.readLine() } while (line != null && line.isNotEmpty())
                if (request != "GET /$token.ts HTTP/1.1" && request != "GET /$token.ts HTTP/1.0") {
                    socket.getOutputStream().write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".toByteArray())
                    socket.close()
                    continue
                }
                client = socket
                queue.clear()
                socket.soTimeout = 0
                val output = socket.getOutputStream()
                output.write("HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".toByteArray())
                while (running.get() && client === socket) {
                    val packet = queue.take()
                    output.write(packet)
                }
            } catch (_: Exception) {
                // A disconnected local player can reconnect.
            } finally {
                if (client === socket) client = null
                queue.clear()
                socket.close()
            }
        }
    }

    override fun close() {
        running.set(false)
        client?.close()
        server.close()
        queue.offer(ByteArray(0))
    }
}
