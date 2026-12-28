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

object TorrentBridge {
    private var torrentStream: TorrentStream? = null
    private var httpServer: LocalVideoServer? = null
    private var currentPort = 8080
    private val mainHandler = Handler(Looper.getMainLooper())

    fun startTorrent(
        context: Context,
        magnetOrInfoHash: String,
        onReady: (localStreamUrl: String) -> Unit,
        onProgress: (percent: Int, downloadSpeedKb: Int) -> Unit,
        onError: (String) -> Unit
    ) {
        stop()

        val saveDir = File(context.cacheDir, "netstar_torrents").apply { mkdirs() }
        val magnet = if (magnetOrInfoHash.startsWith("magnet:")) {
            magnetOrInfoHash
        } else {
            "magnet:?xt=urn:btih:$magnetOrInfoHash" +
                "&tr=udp://tracker.opentrackr.org:1337/announce" +
                "&tr=udp://open.stealth.si:80/announce" +
                "&tr=udp://tracker.torrent.eu.org:451/announce" +
                "&tr=udp://tracker.bittor.pw:1337/announce" +
                "&tr=udp://exodus.desync.com:6969/announce" +
                "&tr=udp://tracker.openbittorrent.com:6969/announce"
        }

        val options = TorrentOptions.Builder()
            .saveLocation(saveDir)
            .removeFilesAfterStop(true)
            .prepareSize(10 * 1024L * 1024L) // 10 MB buffer for faster start
            .maxConnections(200)
            .autoDownload(true)
            .build()

        torrentStream = TorrentStream.init(options).apply {
            addListener(object : TorrentListener {
                override fun onStreamPrepared(torrent: Torrent?) {
                    torrent?.startDownload()
                }

                override fun onStreamStarted(torrent: Torrent?) {}

                override fun onStreamError(torrent: Torrent?, e: Exception?) {
                    mainHandler.post {
                        onError(e?.localizedMessage ?: "Torrent error")
                    }
                }

                override fun onStreamReady(torrent: Torrent?) {
                    val videoFile = torrent?.videoFile
                    if (videoFile != null && videoFile.exists()) {
                        try {
                            httpServer?.stop()
                            httpServer = LocalVideoServer(currentPort, videoFile).also { it.start() }
                            mainHandler.post {
                                onReady("http://127.0.0.1:$currentPort/video")
                            }
                        } catch (e: Exception) {
                            mainHandler.post {
                                onError("Local server error: ${e.localizedMessage}")
                            }
                        }
                    } else {
                        mainHandler.post {
                            onError("Video file kidaikkala.")
                        }
                    }
                }

                override fun onStreamProgress(torrent: Torrent?, status: StreamStatus?) {
                    if (status != null) {
                        val speedKb = (status.downloadSpeed / 1024).toInt()
                        mainHandler.post {
                            onProgress(status.bufferProgress.toInt(), speedKb)
                        }
                    }
                }

                override fun onStreamStopped() {}
            })
            startStream(magnet)
        }
    }

    fun stop() {
        try {
            httpServer?.stop()
            httpServer = null
            torrentStream?.stopStream()
            torrentStream = null
        } catch (_: Exception) {}
    }

    private class LocalVideoServer(port: Int, private val videoFile: File) : NanoHTTPD(port) {
        override fun serve(session: IHTTPSession): Response {
            return try {
                val fileLength = videoFile.length()
                val rangeHeader = session.headers["range"]
                if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                    val parts = rangeHeader.removePrefix("bytes=").split("-")
                    val start = parts[0].toLongOrNull() ?: 0L
                    val end = if (parts.size > 1 && parts[1].isNotBlank()) parts[1].toLongOrNull() ?: (fileLength - 1) else fileLength - 1
                    val contentLength = (end - start) + 1
                    val fis = FileInputStream(videoFile)
                    fis.skip(start)
                    newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, "video/mp4", fis, contentLength).apply {
                        addHeader("Accept-Ranges", "bytes")
                        addHeader("Content-Range", "bytes $start-$end/$fileLength")
                    }
                } else {
                    newFixedLengthResponse(Response.Status.OK, "video/mp4", FileInputStream(videoFile), fileLength).apply {
                        addHeader("Accept-Ranges", "bytes")
                    }
                }
            } catch (e: Exception) {
                newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, e.localizedMessage)
            }
        }
    }
}
