package com.netstar.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.github.se_bastiaan.torrentstream.StreamStatus
import com.github.se_bastiaan.torrentstream.Torrent
import com.github.se_bastiaan.torrentstream.TorrentOptions
import com.github.se_bastiaan.torrentstream.TorrentStream
import com.github.se_bastiaan.torrentstream.listeners.TorrentListener
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/** Bridges an authorized magnet/info-hash source to a local HTTP video URL. */
object TorrentBridge {
    private var torrentStream: TorrentStream? = null
    private var httpServer: LocalVideoServer? = null
    private var currentPort = 8765
    private val mainHandler = Handler(Looper.getMainLooper())
    private val starting = AtomicBoolean(false)

    fun isTorrentSource(value: String): Boolean {
        val v = value.trim()
        return v.startsWith("magnet:", ignoreCase = true) ||
            v.matches(Regex("(?i)^[a-f0-9]{40}$")) ||
            v.matches(Regex("(?i)^[a-z2-7]{32}$"))
    }

    private fun toMagnet(value: String): String {
        val v = value.trim()
        if (v.startsWith("magnet:", ignoreCase = true)) return v
        require(isTorrentSource(v)) { "Invalid magnet link or info hash." }
        return "magnet:?xt=urn:btih:$v" +
            "&tr=udp://tracker.opentrackr.org:1337/announce" +
            "&tr=udp://open.stealth.si:80/announce" +
            "&tr=udp://tracker.torrent.eu.org:451/announce"
    }

    @Synchronized
    fun startTorrent(
        context: Context,
        magnetOrInfoHash: String,
        onReady: (localStreamUrl: String) -> Unit,
        onProgress: (percent: Int, downloadSpeedKb: Int) -> Unit,
        onError: (String) -> Unit
    ) {
        stop()
        if (!starting.compareAndSet(false, true)) {
            mainHandler.post { onError("Torrent is already starting.") }
            return
        }

        val magnet = try { toMagnet(magnetOrInfoHash) } catch (e: Exception) {
            starting.set(false)
            mainHandler.post { onError(e.localizedMessage ?: "Invalid torrent source") }
            return
        }

        val saveDir = File(context.cacheDir, "netstar_torrents").apply { mkdirs() }
        val options = TorrentOptions.Builder()
            .saveLocation(saveDir)
            .removeFilesAfterStop(true)
            .prepareSize(10L * 1024L * 1024L)
            .maxConnections(50)
            .autoDownload(true)
            .build()

        try {
            torrentStream = TorrentStream.init(options).apply {
                addListener(object : TorrentListener {
                    override fun onStreamPrepared(torrent: Torrent?) {
                        if (torrent == null) {
                            starting.set(false)
                            mainHandler.post { onError("Torrent metadata unavailable.") }
                        } else {
                            torrent.startDownload()
                        }
                    }

                    override fun onStreamStarted(torrent: Torrent?) = Unit

                    override fun onStreamError(torrent: Torrent?, e: Exception?) {
                        starting.set(false)
                        mainHandler.post { onError(e?.localizedMessage ?: "Torrent error") }
                    }

                    override fun onStreamReady(torrent: Torrent?) {
                        val videoFile = torrent?.videoFile
                        if (videoFile == null || !videoFile.exists() || !videoFile.isFile) {
                            starting.set(false)
                            mainHandler.post { onError("Torrent-la video file kidaikkala.") }
                            return
                        }
                        try {
                            synchronized(this@TorrentBridge) {
                                httpServer?.stop()
                                currentPort = findAvailablePort()
                                httpServer = LocalVideoServer(currentPort, videoFile).also {
                                    it.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
                                }
                            }
                            starting.set(false)
                            mainHandler.post { onReady("http://127.0.0.1:$currentPort/video") }
                        } catch (e: Exception) {
                            starting.set(false)
                            mainHandler.post { onError("Local video server error: ${e.localizedMessage}") }
                        }
                    }

                    override fun onStreamProgress(torrent: Torrent?, status: StreamStatus?) {
                        if (status != null) {
                            val speedKb = (status.downloadSpeed / 1024).toInt().coerceAtLeast(0)
                            val percent = status.bufferProgress.toInt().coerceIn(0, 100)
                            mainHandler.post { onProgress(percent, speedKb) }
                        }
                    }

                    override fun onStreamStopped() {
                        starting.set(false)
                    }
                })
                startStream(magnet)
            }
        } catch (e: Exception) {
            starting.set(false)
            mainHandler.post { onError(e.localizedMessage ?: "Unable to start torrent") }
        }
    }

    private fun findAvailablePort(): Int {
        for (port in 8765..8795) {
            try {
                java.net.ServerSocket(port).use { return port }
            } catch (_: Exception) { }
        }
        throw IllegalStateException("No free local streaming port")
    }

    @Synchronized
    fun stop() {
        starting.set(false)
        try { httpServer?.stop() } catch (_: Exception) { }
        httpServer = null
        try { torrentStream?.stopStream() } catch (_: Exception) { }
        torrentStream = null
    }

    private class LocalVideoServer(port: Int, private val videoFile: File) : NanoHTTPD(port) {
        override fun serve(session: IHTTPSession): Response {
            if (!videoFile.exists() || !videoFile.isFile) {
                return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Video file not found")
            }
            return try {
                val length = videoFile.length()
                if (length <= 0L) return newFixedLengthResponse(Response.Status.SERVICE_UNAVAILABLE, MIME_PLAINTEXT, "Video is not ready")
                val range = session.headers["range"]
                val mime = mimeType(videoFile)
                if (range.isNullOrBlank()) {
                    val body = if (session.method == Method.HEAD) null else FileInputStream(videoFile)
                    newFixedLengthResponse(Response.Status.OK, mime, body, if (body == null) 0L else length).apply {
                        addHeader("Accept-Ranges", "bytes")
                        addHeader("Content-Length", length.toString())
                    }
                } else {
                    val match = Regex("bytes=(\\d*)-(\\d*)", RegexOption.IGNORE_CASE).matchEntire(range.trim())
                        ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Invalid byte range")
                    val start = match.groupValues[1].toLongOrNull() ?: 0L
                    val requestedEnd = match.groupValues[2].toLongOrNull() ?: (length - 1L)
                    if (start < 0L || start >= length || requestedEnd < start) {
                        return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Range not satisfiable")
                    }
                    val end = requestedEnd.coerceAtMost(length - 1L)
                    val count = end - start + 1L
                    val body: InputStream? = if (session.method == Method.HEAD) null else FileInputStream(videoFile).apply { skipFully(start) }
                    newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, mime, body, if (body == null) 0L else count).apply {
                        addHeader("Accept-Ranges", "bytes")
                        addHeader("Content-Range", "bytes $start-$end/$length")
                        addHeader("Content-Length", count.toString())
                    }
                }
            } catch (e: Exception) {
                newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, e.localizedMessage ?: "Streaming error")
            }
        }

        private fun InputStream.skipFully(amount: Long) {
            var remaining = amount
            while (remaining > 0L) {
                val skipped = skip(remaining)
                if (skipped <= 0L) {
                    if (read() == -1) throw java.io.IOException("Unable to seek video stream")
                    remaining--
                } else remaining -= skipped
            }
        }

        private fun mimeType(file: File): String = when (file.extension.lowercase(Locale.ROOT)) {
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "ts" -> "video/mp2t"
            "m4v" -> "video/x-m4v"
            else -> "video/mp4"
        }
    }
}
