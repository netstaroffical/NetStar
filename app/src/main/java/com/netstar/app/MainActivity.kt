package com.netstar.app

import android.app.DownloadManager
import android.app.UiModeManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.util.Base64
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.dnsoverhttps.DnsOverHttps
import org.json.JSONArray
import org.json.JSONObject
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer as VlcMediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import java.net.InetAddress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun isTvDevice(context: Context): Boolean {
    val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    val isTvMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    val hasLeanback = context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    return isTvMode || hasLeanback
}

fun formatTimeMs(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSec = ms / 1000
    val hrs = totalSec / 3600
    val min = (totalSec % 3600) / 60
    val sec = totalSec % 60
    return if (hrs > 0) String.format("%d:%02d:%02d", hrs, min, sec)
    else String.format("%02d:%02d", min, sec)
}

fun getCurrentClockText(): String {
    return SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
}

enum class AppTheme(val label: String, val accent: Color, val bg: Color, val card: Color) {
    OLED_DARK("Dark Mode", Color(0xFFFF2E7A), Color(0xFF000000), Color(0xFF121216)),
    MAROON_PINK("Maroon Pink", Color(0xFFFF2E7A), Color(0xFF0A0407), Color(0xFF1F0C14)),
    OCEAN_BLUE("Ocean Blue", Color(0xFF38BDF8), Color(0xFF06090F), Color(0xFF121A26)),
    EMERALD("Emerald", Color(0xFF10B981), Color(0xFF040A08), Color(0xFF0E1C18)),
    ROYAL_PURPLE("Purple", Color(0xFFA855F7), Color(0xFF08050D), Color(0xFF181024)),
    CRIMSON("Crimson", Color(0xFFEF4444), Color(0xFF0D0404), Color(0xFF1F0B0B)),
    SUNSET("Sunset", Color(0xFFF97316), Color(0xFF0F0703), Color(0xFF21120A)),
    CYBER_CYAN("Cyber Cyan", Color(0xFF06B6D4), Color(0xFF030B0D), Color(0xFF0B1C21)),
    GOLD("Gold Amber", Color(0xFFF59E0B), Color(0xFF0D0A03), Color(0xFF1F1908)),
    TEAL("Deep Teal", Color(0xFF14B8A6), Color(0xFF030D0B), Color(0xFF0A1F1C))
}

data class StreamSource(
    val name: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val clearKey: String? = null
)

data class MediaContent(
    val title: String,
    val category: String, // "Live TV", "Movies", "Downloads"
    val catalogName: String = "General", // For Live TV: "Tamil", "Malayalam", "Kids", "Others"
    val language: String = "All",
    val info: String = "",
    val iconUrl: String? = null,
    val streamUrl: String = "",
    val sources: List<StreamSource> = emptyList(),
    val bridgeId: String? = null,
    val bridgeType: String? = null, // "movie", "series", "tv", "channel"
    val bridgeUrl: String? = null,
    val clearKey: String? = null
)

data class SeriesEpisode(
    val id: String,
    val title: String,
    val season: Int,
    val episode: Int,
    val released: String = "",
    val overview: String = "",
    val thumbnail: String? = null
)

data class BridgeSource(
    val name: String,
    val url: String
)

fun serializeContinueWatching(list: List<MediaContent>): String {
    val arr = JSONArray()
    list.take(15).forEach { m ->
        val obj = JSONObject()
        obj.put("title", m.title)
        obj.put("category", m.category)
        obj.put("catalogName", m.catalogName)
        obj.put("info", m.info)
        obj.put("iconUrl", m.iconUrl ?: "")
        obj.put("streamUrl", m.streamUrl)
        obj.put("clearKey", m.clearKey ?: "")
        obj.put("bridgeType", m.bridgeType ?: "")
        obj.put("bridgeId", m.bridgeId ?: "")
        obj.put("bridgeUrl", m.bridgeUrl ?: "")
        arr.put(obj)
    }
    return arr.toString()
}

fun deserializeContinueWatching(jsonStr: String?): List<MediaContent> {
    if (jsonStr.isNullOrBlank()) return emptyList()
    return try {
        val arr = JSONArray(jsonStr)
        val out = mutableListOf<MediaContent>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val url = o.optString("streamUrl", "")
            val key = o.optString("clearKey", "").ifBlank { null }
            out.add(
                MediaContent(
                    title = o.optString("title", "Untitled"),
                    category = o.optString("category", "Live TV"),
                    catalogName = o.optString("catalogName", "General"),
                    info = o.optString("info", ""),
                    iconUrl = o.optString("iconUrl", "").ifBlank { null },
                    streamUrl = url,
                    sources = if (url.isNotBlank()) listOf(StreamSource("Saved", url, emptyMap(), key)) else emptyList(),
                    bridgeType = o.optString("bridgeType", "").ifBlank { null },
                    bridgeId = o.optString("bridgeId", "").ifBlank { null },
                    bridgeUrl = o.optString("bridgeUrl", "").ifBlank { null },
                    clearKey = key
                )
            )
        }
        out
    } catch (e: Exception) {
        emptyList()
    }
}

fun cleanBridgeBaseUrl(rawUrl: String): String {
    return rawUrl.trim()
        .removeSuffix("/")
        .removeSuffix("/manifest.json")
        .removeSuffix("/")
}

fun hexToBase64Url(hex: String): String {
    val clean = hex.replace("-", "").trim()
    val bytes = ByteArray(clean.length / 2)
    for (i in bytes.indices) {
        bytes[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
    }
    return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
}

fun buildClearKeyJson(keyIdKeyPair: String): String? {
    val parts = keyIdKeyPair.trim().split(":")
    if (parts.size != 2) return null
    return try {
        val kid = hexToBase64Url(parts[0])
        val k = hexToBase64Url(parts[1])
        """{"keys":[{"kty":"oct","k":"$k","kid":"$kid"}],"type":"temporary"}"""
    } catch (e: Exception) {
        null
    }
}

fun createOkHttpClient(useDoh: Boolean): OkHttpClient {
    val baseClient = OkHttpClient.Builder().build()
    if (!useDoh) return baseClient

    val doh = DnsOverHttps.Builder()
        .client(baseClient)
        .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
        .bootstrapDnsHosts(
            InetAddress.getByName("1.1.1.1"),
            InetAddress.getByName("1.0.0.1")
        )
        .build()

    return baseClient.newBuilder().dns(doh).build()
}

suspend fun fetchBridgeCatalog(rawBaseUrl: String, useDoh: Boolean): Pair<List<String>, List<MediaContent>> {
    return withContext(Dispatchers.IO) {
        try {
            val cleanBase = cleanBridgeBaseUrl(rawBaseUrl)
            val client = createOkHttpClient(useDoh)
            val manifestReq = Request.Builder()
                .url("$cleanBase/manifest.json")
                .header("User-Agent", "Mozilla/5.0")
                .build()
            val manifestRes = client.newCall(manifestReq).execute()
            val manifestJson = JSONObject(manifestRes.body?.string() ?: return@withContext emptyList<String>() to emptyList())

            val catalogs = manifestJson.optJSONArray("catalogs") ?: return@withContext emptyList<String>() to emptyList()
            val catalogNames = mutableListOf<String>()
            val results = mutableListOf<MediaContent>()

            val maxCatalogs = minOf(catalogs.length(), 18)
            for (i in 0 until maxCatalogs) {
                val cat = catalogs.getJSONObject(i)
                val type = cat.optString("type", "movie")
                val id = cat.optString("id", "")
                val catName = cat.optString("name", id).ifBlank { type.uppercase() }
                if (id.isBlank()) continue
                if (!type.equals("tv", true) && !type.equals("channel", true) && !catalogNames.contains(catName)) {
                    catalogNames.add(catName)
                }

                val catUrl = "$cleanBase/catalog/$type/$id.json"
                val catReq = Request.Builder()
                    .url(catUrl)
                    .header("User-Agent", "Mozilla/5.0")
                    .build()
                val catRes = client.newCall(catReq).execute()
                val catBody = catRes.body?.string() ?: continue
                val metas = JSONObject(catBody).optJSONArray("metas") ?: continue

                val limit = minOf(metas.length(), 30)
                for (j in 0 until limit) {
                    val m = metas.getJSONObject(j)
                    val title = m.optString("name", "Untitled")
                    val itemId = m.optString("id", "")
                    val poster = m.optString("poster", "").ifBlank { m.optString("logo", "") }.ifBlank { null }
                    if (itemId.isBlank()) continue

                    val isLiveBridge = type.equals("tv", true) || type.equals("channel", true)
                    val category = if (isLiveBridge) "Live TV" else "Movies"
                    val mappedCatalog = if (isLiveBridge) "Others" else catName
                    val lang = when {
                        title.contains("tamil", true) || catName.contains("tamil", true) -> "Tamil"
                        title.contains("malayalam", true) || catName.contains("malayalam", true) -> "Malayalam"
                        else -> "All"
                    }
                    results.add(
                        MediaContent(
                            title = title,
                            category = category,
                            catalogName = mappedCatalog,
                            language = lang,
                            info = "",
                            iconUrl = poster,
                            streamUrl = "",
                            bridgeId = itemId,
                            bridgeType = type.lowercase(Locale.ROOT),
                            bridgeUrl = rawBaseUrl
                        )
                    )
                }
            }
            catalogNames to results
        } catch (e: Exception) {
            emptyList<String>() to emptyList()
        }
    }
}
suspend fun fetchSeriesEpisodes(rawBaseUrl: String, rawSeriesId: String, useDoh: Boolean): List<SeriesEpisode> {
    return withContext(Dispatchers.IO) {
        try {
            val cleanBase = cleanBridgeBaseUrl(rawBaseUrl)
            val baseId = rawSeriesId.substringBefore(":")
            val client = createOkHttpClient(useDoh)
            val endpoints = listOf(
                "$cleanBase/meta/series/$baseId.json",
                "$cleanBase/meta/movie/$baseId.json",
                "$cleanBase/meta/series/$rawSeriesId.json"
            )
            for (metaUrl in endpoints) {
                try {
                    val req = Request.Builder().url(metaUrl).header("User-Agent", "Mozilla/5.0").build()
                    val res = client.newCall(req).execute()
                    val body = res.body?.string() ?: continue
                    val meta = JSONObject(body).optJSONObject("meta") ?: continue
                    val videos = meta.optJSONArray("videos") ?: continue
                    if (videos.length() == 0) continue

                    val list = mutableListOf<SeriesEpisode>()
                    for (i in 0 until videos.length()) {
                        val v = videos.getJSONObject(i)
                        val id = v.optString("id", "")
                        if (id.isBlank()) continue
                        val season = v.optInt("season", 1).coerceAtLeast(1)
                        val episode = v.optInt("episode", i + 1).coerceAtLeast(1)
                        val title = v.optString("title", "").ifBlank { v.optString("name", "Episode $episode") }
                        val released = v.optString("released", "").take(10)
                        val overview = v.optString("overview", "").ifBlank { v.optString("description", "") }
                        val thumb = v.optString("thumbnail", "").ifBlank { null }
                        list.add(SeriesEpisode(id, title, season, episode, released, overview, thumb))
                    }
                    if (list.isNotEmpty()) {
                        return@withContext list.sortedWith(compareBy({ it.season }, { it.episode }))
                    }
                } catch (_: Exception) {}
            }
            emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }
}



suspend fun fetchBridgeStreams(rawBaseUrl: String, type: String, id: String, useDoh: Boolean): List<StreamSource> {
    return withContext(Dispatchers.IO) {
        try {
            val cleanBase = cleanBridgeBaseUrl(rawBaseUrl)
            val client = createOkHttpClient(useDoh)
            val streamUrl = "$cleanBase/stream/$type/$id.json"
            val req = Request.Builder()
                .url(streamUrl)
                .header("User-Agent", "Mozilla/5.0")
                .build()
            val res = client.newCall(req).execute()
            val body = res.body?.string() ?: return@withContext emptyList()

            val streams = JSONObject(body).optJSONArray("streams") ?: return@withContext emptyList()
            val list = mutableListOf<StreamSource>()
            for (i in 0 until streams.length()) {
                val s = streams.getJSONObject(i)
                val direct = s.optString("url", "")
                if (direct.startsWith("http://") || direct.startsWith("https://")) {
                    val label = s.optString("title", "").ifBlank { s.optString("name", "Source ${list.size + 1}") }
                    val headersMap = mutableMapOf<String, String>()
                    val reqHeaders = s.optJSONObject("behaviorHints")
                        ?.optJSONObject("proxyHeaders")
                        ?.optJSONObject("request")
                    reqHeaders?.keys()?.forEach { key ->
                        headersMap[key] = reqHeaders.optString(key, "")
                    }
                    list.add(StreamSource(name = label, url = direct, headers = headersMap))
                }
            }
            list
        } catch (e: Exception) {
            emptyList()
        }
    }
}

suspend fun fetchM3uChannels(playlistUrl: String, useDoh: Boolean): List<MediaContent> {
    return withContext(Dispatchers.IO) {
        try {
            val client = createOkHttpClient(useDoh)
            val request = Request.Builder().url(playlistUrl).build()
            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: return@withContext emptyList()

            val channels = mutableListOf<MediaContent>()
            val lines = body.lines()
            var currentTitle = "Live Channel"
            var currentGroup = "Others"
            var currentLogo: String? = null
            var currentClearKey: String? = null
            var currentHeaders = mutableMapOf<String, String>()

            for (rawLine in lines) {
                val line = rawLine.trim()
                if (line.startsWith("#EXTINF:")) {
                    val commaIndex = line.lastIndexOf(',')
                    if (commaIndex != -1 && commaIndex < line.length - 1) {
                        currentTitle = line.substring(commaIndex + 1).trim()
                    }
                    val groupMatch = Regex("""group-title="([^"]*)"""").find(line)
                    currentGroup = groupMatch?.groupValues?.getOrNull(1)?.ifBlank { "Others" } ?: "Others"
                    val logoMatch = Regex("""tvg-logo="([^"]*)"""").find(line)
                    currentLogo = logoMatch?.groupValues?.getOrNull(1)?.ifBlank { null }
                } else if (line.startsWith("#KODIPROP:inputstream.adaptive.license_key=")) {
                    val value = line.substringAfter("license_key=").trim()
                    if (value.contains(":")) currentClearKey = value
                } else if (line.startsWith("#EXTVLCOPT:http-user-agent=")) {
                    currentHeaders["User-Agent"] = line.substringAfter("http-user-agent=").trim()
                } else if (line.startsWith("#EXTVLCOPT:http-referrer=")) {
                    currentHeaders["Referer"] = line.substringAfter("http-referrer=").trim()
                } else if (line.startsWith("http://") || line.startsWith("https://")) {
                    val lang = when {
                        currentTitle.contains("tamil", true) || currentGroup.contains("tamil", true) -> "Tamil"
                        currentTitle.contains("malayalam", true) || currentGroup.contains("malayalam", true) -> "Malayalam"
                        else -> "All"
                    }
                    val srcHeaders = currentHeaders.toMap()
                    val srcKey = currentClearKey
                    channels.add(
                        MediaContent(
                            title = currentTitle,
                            category = "Live TV",
                            catalogName = currentGroup,
                            language = lang,
                            info = "",
                            iconUrl = currentLogo,
                            streamUrl = line,
                            sources = listOf(StreamSource("Default Live", line, srcHeaders, srcKey)),
                            clearKey = srcKey
                        )
                    )
                    currentTitle = "Live Channel"
                    currentGroup = "Others"
                    currentLogo = null
                    currentClearKey = null
                    currentHeaders = mutableMapOf()
                }
            }
            channels
        } catch (e: Exception) {
            emptyList()
        }
    }
}

fun openVpnShortcut(context: Context) {
    val pm = context.packageManager
    val candidates = listOf("ch.protonvpn.android", "com.cloudflare.onedotonedotonedotone")
    for (pkg in candidates) {
        val intent = pm.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            context.startActivity(intent)
            return
        }
    }
    try {
        context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
    } catch (e: Exception) {
        Toast.makeText(context, "VPN app install pannunga (Proton VPN / WARP).", Toast.LENGTH_SHORT).show()
    }
}

fun openInExternalPlayer(context: Context, url: String, title: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(url), "video/*")
            putExtra("title", title)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Play with External Player"))
    } catch (e: Exception) {
        Toast.makeText(context, "External player kidaikkala.", Toast.LENGTH_SHORT).show()
    }
}

fun tLabel(sysLang: String, key: String): String {
    return when (sysLang) {
        "Tamil" -> when (key) {
            "Live TV" -> "நேரலை"
            "Kids" -> "குழந்தைகள்"
            "Movies" -> "திரைப்படம்"
            "Search" -> "தேடல்"
            "Favorite" -> "விருப்பம்"
            "Downloads" -> "பதிவிறக்கம்"
            "Settings" -> "அமைப்புகள்"
            else -> key
        }
        "Malayalam" -> when (key) {
            "Live TV" -> "ലൈവ് ടിവി"
            "Kids" -> "കുട്ടികൾ"
            "Movies" -> "സിനിമകൾ"
            "Search" -> "തിരയുക"
            "Favorite" -> "പ്രിയപ്പെട്ടവ"
            "Downloads" -> "ഡൗൺലോഡ്"
            "Settings" -> "ക്രമീകരണങ്ങൾ"
            else -> key
        }
        else -> key
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NetStarApp()
        }
    }
}

fun downloadVideo(context: Context, media: MediaContent) {
    if (!media.streamUrl.endsWith(".mp4", ignoreCase = true)) {
        Toast.makeText(context, "Direct .mp4 links mattum download panna mudiyum.", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val safeName = media.title.replace(Regex("[^a-zA-Z0-9._-]"), "_") + ".mp4"
        val request = DownloadManager.Request(Uri.parse(media.streamUrl))
            .setTitle(media.title)
            .setDescription("Downloading in Net Star...")
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(true)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_MOVIES, safeName)

        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        dm.enqueue(request)
        Toast.makeText(context, "Download started: ${media.title}", Toast.LENGTH_SHORT).show()
    } catch (e: Exception) {
        Toast.makeText(context, "Download failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
    }
}

fun getDownloadedVideos(context: Context): List<MediaContent> {
    val dir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: return emptyList()
    val files = dir.listFiles() ?: return emptyList()
    return files
        .filter { it.isFile && it.name.endsWith(".mp4", ignoreCase = true) }
        .map { file ->
            val uri = Uri.fromFile(file).toString()
            MediaContent(
                title = file.nameWithoutExtension.replace("_", " "),
                category = "Downloads",
                catalogName = "Downloads",
                language = "All",
                info = "",
                streamUrl = uri,
                sources = listOf(StreamSource("Local File", uri))
            )
        }
}

@Composable
fun TvFocusButton(
    text: String,
    theme: AppTheme,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    Button(
        onClick = onClick,
        modifier = modifier.onFocusChanged { isFocused = it.isFocused },
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isFocused) theme.accent.copy(alpha = 0.45f) else Color(0xFF1A1A22)
        ),
        border = if (isFocused) BorderStroke(2.dp, theme.accent) else BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
fun SplashVideoScreen(isTv: Boolean, onFinished: () -> Unit) {
    val context = LocalContext.current
    val rawResId = remember(isTv) {
        val tvId = if (isTv) {
            context.resources.getIdentifier("splash_video_tv", "raw", context.packageName)
        } else 0
        if (tvId != 0) tvId
        else context.resources.getIdentifier("splash_video", "raw", context.packageName)
    }

    if (rawResId == 0) {
        LaunchedEffect(Unit) { onFinished() }
        return
    }

    val splashPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            val uri = Uri.parse("android.resource://${context.packageName}/$rawResId")
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(splashPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) onFinished()
            }
            override fun onPlayerError(error: PlaybackException) {
                onFinished()
            }
        }
        splashPlayer.addListener(listener)
        onDispose {
            splashPlayer.removeListener(listener)
            splashPlayer.release()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = splashPlayer
                    useController = false
                    resizeMode = if (isTv) AspectRatioFrameLayout.RESIZE_MODE_FIT else AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        TextButton(
            onClick = onFinished,
            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)
        ) {
            Text("Skip", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
        }
    }
}

@Composable
fun NetStarApp() {
    val context = LocalContext.current
    val isTv = remember { isTvDevice(context) }
    val prefs = remember { context.getSharedPreferences("netstar_prefs", Context.MODE_PRIVATE) }

    var showSplash by remember { mutableStateOf(true) }
    var currentThemeName by remember {
        mutableStateOf(
            prefs.getString("theme", AppTheme.OLED_DARK.name) ?: AppTheme.OLED_DARK.name
        )
    }
    val currentTheme = AppTheme.values().find { it.name == currentThemeName } ?: AppTheme.OLED_DARK

    var accountName by remember { mutableStateOf(prefs.getString("account_name", "Net Star User") ?: "Net Star User") }
    var accountEmail by remember { mutableStateOf(prefs.getString("account_email", "") ?: "") }
    var accountPhotoUri by remember { mutableStateOf(prefs.getString("account_photo", "") ?: "") }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}
            val uriStr = uri.toString()
            accountPhotoUri = uriStr
            prefs.edit().putString("account_photo", uriStr).apply()
            Toast.makeText(context, "Profile photo updated!", Toast.LENGTH_SHORT).show()
        }
    }

    var systemLanguage by remember { mutableStateOf(prefs.getString("sys_lang", "English") ?: "English") }
    var filterLanguage by remember { mutableStateOf(prefs.getString("filter_lang", "All") ?: "All") }
    var playerMode by remember { mutableStateOf(prefs.getString("player_mode", "AUTO") ?: "AUTO") }

    var savedPlaylistUrl by remember {
        mutableStateOf(
            prefs.getString(
                "m3u_url",
                "https://iptv-org.github.io/iptv/languages/tam.m3u,https://iptv-org.github.io/iptv/languages/mal.m3u,https://iptv-org.github.io/iptv/categories/kids.m3u"
            ) ?: "https://iptv-org.github.io/iptv/languages/tam.m3u,https://iptv-org.github.io/iptv/languages/mal.m3u,https://iptv-org.github.io/iptv/categories/kids.m3u"
        )
    }

    var savedBridges by remember {
        val saved = prefs.getStringSet("bridges_v4", null)
        val initial = if (saved == null) {
            listOf(BridgeSource("Main", "https://cncverse.dpdns.org/u/p_uyxzqv47ueyzgp/manifest.json"))
        } else {
            saved.mapNotNull {
                val parts = it.split("||")
                if (parts.size == 2) BridgeSource(parts[0], parts[1]) else null
            }
        }
        mutableStateOf(initial)
    }
    var activeBridgeName by remember { mutableStateOf(prefs.getString("active_bridge_v4", "") ?: "") }
    val activeBridge = savedBridges.find { it.name == activeBridgeName }

    var favoriteTitles by remember {
        mutableStateOf(prefs.getStringSet("favorites", emptySet()) ?: emptySet())
    }

    var continueWatching by remember {
        mutableStateOf(deserializeContinueWatching(prefs.getString("continue_watching", "")))
    }

    fun addToContinueWatching(media: MediaContent) {
        if (media.streamUrl.isBlank()) return
        val updated = (listOf(media) + continueWatching.filterNot { it.title == media.title }).take(15)
        continueWatching = updated
        prefs.edit().putString("continue_watching", serializeContinueWatching(updated)).apply()
    }

    fun toggleFavorite(title: String) {
        val updated = if (favoriteTitles.contains(title)) favoriteTitles - title else favoriteTitles + title
        favoriteTitles = updated
        prefs.edit().putStringSet("favorites", updated).apply()
    }

    fun exportSyncCode(): String {
        val obj = JSONObject()
        obj.put("account_name", accountName)
        obj.put("account_email", accountEmail)
        obj.put("theme", currentThemeName)
        obj.put("m3u_url", savedPlaylistUrl)
        obj.put("favorites", JSONArray(favoriteTitles.toList()))
        val brArr = JSONArray()
        savedBridges.forEach { brArr.put("${it.name}||${it.url}") }
        obj.put("bridges_v4", brArr)
        obj.put("continue_watching", JSONArray(serializeContinueWatching(continueWatching)))
        return Base64.encodeToString(obj.toString().toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    }

    fun importSyncCode(code: String): Boolean {
        return try {
            val decoded = String(Base64.decode(code.trim(), Base64.DEFAULT), Charsets.UTF_8)
            val obj = JSONObject(decoded)
            val name = obj.optString("account_name", accountName)
            val email = obj.optString("account_email", accountEmail)
            val themeVal = obj.optString("theme", currentThemeName)
            val m3u = obj.optString("m3u_url", savedPlaylistUrl)

            val favSet = mutableSetOf<String>()
            obj.optJSONArray("favorites")?.let { arr ->
                for (i in 0 until arr.length()) favSet.add(arr.getString(i))
            }

            val bridgesList = mutableListOf<BridgeSource>()
            obj.optJSONArray("bridges_v4")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val parts = arr.getString(i).split("||")
                    if (parts.size == 2) bridgesList.add(BridgeSource(parts[0], parts[1]))
                }
            }

            val cwStr = obj.optJSONArray("continue_watching")?.toString() ?: ""

            accountName = name
            accountEmail = email
            currentThemeName = themeVal
            savedPlaylistUrl = m3u
            favoriteTitles = favSet
            if (bridgesList.isNotEmpty()) savedBridges = bridgesList
            continueWatching = deserializeContinueWatching(cwStr)

            prefs.edit()
                .putString("account_name", name)
                .putString("account_email", email)
                .putString("theme", themeVal)
                .putString("m3u_url", m3u)
                .putStringSet("favorites", favSet)
                .putStringSet("bridges_v4", savedBridges.map { "${it.name}||${it.url}" }.toSet())
                .putString("continue_watching", cwStr)
                .apply()
            true
        } catch (e: Exception) {
            false
        }
    }

    var selectedTab by remember { mutableStateOf(if (isTv) "Live TV" else "Movies") }
    var selectedCatalog by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }
    val gridState = remember { LazyGridState() }
    var lastFocusedIndex by remember { mutableStateOf(-1) }
    var returningFromPlayer by remember { mutableStateOf(false) }

    var selectedMedia by remember { mutableStateOf<MediaContent?>(null) }
    var selectedSeries by remember { mutableStateOf<MediaContent?>(null) }
    var seriesEpisodes by remember { mutableStateOf<List<SeriesEpisode>>(emptyList()) }
    var isSeriesLoading by remember { mutableStateOf(false) }

    var useDoh by remember { mutableStateOf(prefs.getBoolean("use_doh", false)) }
    var showSettings by remember { mutableStateOf(false) }
    var showBridgePicker by remember { mutableStateOf(false) }
    var customLiveChannels by remember { mutableStateOf<List<MediaContent>>(emptyList()) }
    var bridgeCatalogs by remember { mutableStateOf<List<String>>(emptyList()) }
    var bridgeItems by remember { mutableStateOf<List<MediaContent>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var refreshTrigger by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(showSplash, activeBridgeName, savedBridges, savedPlaylistUrl, useDoh, refreshTrigger) {
        if (showSplash) return@LaunchedEffect
        isLoading = true

        customLiveChannels = if (savedPlaylistUrl.isNotBlank()) {
            val urls = savedPlaylistUrl.split(",").map { it.trim() }.filter { it.isNotBlank() }
            val combined = mutableListOf<MediaContent>()
            for (u in urls) {
                val list = fetchM3uChannels(u, useDoh)
                val tagged = when {
                    u.contains("tam.m3u", true) -> list.map { it.copy(language = "Tamil", catalogName = "Tamil") }
                    u.contains("mal.m3u", true) -> list.map { it.copy(language = "Malayalam", catalogName = "Malayalam") }
                    u.contains("kids.m3u", true) -> list.map { it.copy(language = "Kids", catalogName = "Kids") }
                    else -> list.map { it.copy(catalogName = "Others") }
                }
                combined.addAll(tagged)
            }
            combined
        } else {
            emptyList()
        }

        val bridgesToLoad = if (activeBridge != null) listOf(activeBridge) else savedBridges
        val allCats = mutableListOf<String>()
        val allItems = mutableListOf<MediaContent>()

        for (bridge in bridgesToLoad) {
            val (cats, items) = fetchBridgeCatalog(bridge.url, useDoh)
            cats.forEach { if (!allCats.contains(it)) allCats.add(it) }
            allItems.addAll(items)
        }

        bridgeCatalogs = allCats
        bridgeItems = allItems
        isLoading = false
    }

    if (showSplash) {
        SplashVideoScreen(isTv = isTv, onFinished = { showSplash = false })
        return
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = currentTheme.accent, background = currentTheme.bg, surface = currentTheme.card)) {
        Surface(modifier = Modifier.fillMaxSize(), color = currentTheme.bg) {
            when {
                selectedMedia != null -> {
                    val goBack = {
                        returningFromPlayer = true
                        selectedMedia = null
                    }
                    BackHandler { goBack() }
                    val m = selectedMedia!!
                    val useLibVlc = when (playerMode) {
                        "LIBVLC" -> true
                        else -> m.category != "Live TV" && !m.streamUrl.contains(".mpd", true)
                    }
                    if (useLibVlc) {
                        NetStarLibVlcPlayerScreen(
                            media = m,
                            theme = currentTheme,
                            isFav = favoriteTitles.contains(m.title),
                            onToggleFav = { toggleFavorite(m.title) },
                            onBack = goBack
                        )
                    } else {
                        NetStarExoPlayerScreen(
                            media = m,
                            theme = currentTheme,
                            isFav = favoriteTitles.contains(m.title),
                            onToggleFav = { toggleFavorite(m.title) },
                            onBack = goBack
                        )
                    }
                }

                selectedSeries != null -> {
                    val s = selectedSeries!!
                    BackHandler { selectedSeries = null }
                    SeriesEpisodesScreen(
                        series = s,
                        episodes = seriesEpisodes,
                        isLoading = isSeriesLoading,
                        theme = currentTheme,
                        onBack = { selectedSeries = null },
                        onPlayEpisode = { ep ->
                            val sourceBridgeUrl = s.bridgeUrl ?: activeBridge?.url ?: savedBridges.firstOrNull()?.url
                            if (sourceBridgeUrl != null) {
                                Toast.makeText(context, "Fetching episode sources...", Toast.LENGTH_SHORT).show()
                                scope.launch {
                                    val streams = fetchBridgeStreams(sourceBridgeUrl, "series", ep.id, useDoh)
                                    if (streams.isNotEmpty()) {
                                        val playable = MediaContent(
                                            title = "${s.title} • S${ep.season}E${ep.episode} ${ep.title}",
                                            category = "Movies",
                                            catalogName = "Series",
                                            iconUrl = ep.thumbnail ?: s.iconUrl,
                                            streamUrl = streams.first().url,
                                            sources = streams,
                                            bridgeId = ep.id,
                                            bridgeType = "series",
                                            bridgeUrl = sourceBridgeUrl
                                        )
                                        addToContinueWatching(playable)
                                        if (playerMode == "EXTERNAL") {
                                            openInExternalPlayer(context, streams.first().url, playable.title)
                                        } else {
                                            selectedMedia = playable
                                        }
                                    } else {
                                        Toast.makeText(context, "Episode stream kidaikkala.", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        }
                    )
                }

                else -> {
                    NetStarHomeScreen(
                        isTv = isTv,
                        theme = currentTheme,
                        systemLanguage = systemLanguage,
                        filterLanguage = filterLanguage,
                        activeBridgeLabel = activeBridge?.name ?: "Select",
                        accountPhotoUri = accountPhotoUri,
                        onOpenVpn = { openVpnShortcut(context) },
                        onRefresh = {
                            refreshTrigger++
                            Toast.makeText(context, "Refreshing...", Toast.LENGTH_SHORT).show()
                        },
                        onOpenBridgePicker = { showBridgePicker = true },
                        onOpenSettings = { showSettings = true },
                        catalogNames = bridgeCatalogs,
                        continueWatching = continueWatching,
                        allOriginalItems = customLiveChannels + bridgeItems,
                        favoriteTitles = favoriteTitles,
                        onToggleFavorite = { toggleFavorite(it) },
                        selectedTab = selectedTab,
                        onSelectTab = {
                            selectedTab = it
                            selectedCatalog = "All"
                            lastFocusedIndex = -1
                        },
                        selectedCatalog = selectedCatalog,
                        onSelectCatalog = { selectedCatalog = it },
                        searchQuery = searchQuery,
                        onSearchQueryChange = { searchQuery = it },
                        gridState = gridState,
                        lastFocusedIndex = lastFocusedIndex,
                        returningFromPlayer = returningFromPlayer,
                        onConsumeReturn = { returningFromPlayer = false },
                        isLoading = isLoading,
                        onPlay = { item, index ->
                            lastFocusedIndex = index
                                                        val isSeriesCandidate = item.bridgeId != null && (
                                item.bridgeType == "series" ||
                                item.bridgeId.contains(":") ||
                                item.catalogName.contains("series", true) ||
                                item.catalogName.contains("show", true)
                            )
                            if (isSeriesCandidate && item.bridgeId != null) {
                                val sourceBridgeUrl = item.bridgeUrl ?: activeBridge?.url ?: savedBridges.firstOrNull()?.url
                                if (sourceBridgeUrl != null) {
                                    selectedSeries = item
                                    seriesEpisodes = emptyList()
                                    isSeriesLoading = true
                                    scope.launch {
                                        val eps = fetchSeriesEpisodes(sourceBridgeUrl, item.bridgeId, useDoh)
                                        if (eps.isNotEmpty()) {
                                            seriesEpisodes = eps
                                            isSeriesLoading = false
                                        } else {
                                            selectedSeries = null
                                            isSeriesLoading = false
                                            val streams = fetchBridgeStreams(sourceBridgeUrl, item.bridgeType ?: "movie", item.bridgeId, useDoh)
                                            if (streams.isNotEmpty()) {
                                                val playable = item.copy(streamUrl = streams.first().url, sources = streams)
                                                addToContinueWatching(playable)
                                                selectedMedia = playable
                                            } else {
                                                Toast.makeText(context, "Stream link illa.", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                

                                }
                            } else if (item.streamUrl.isNotBlank()) {
                                addToContinueWatching(item)
                                if (playerMode == "EXTERNAL") {
                                    openInExternalPlayer(context, item.streamUrl, item.title)
                                } else {
                                    selectedMedia = item
                                }
                            } else if (item.bridgeId != null && item.bridgeType != null) {
                                val sourceBridgeUrl = item.bridgeUrl ?: activeBridge?.url ?: savedBridges.firstOrNull()?.url
                                if (sourceBridgeUrl != null) {
                                    Toast.makeText(context, "Fetching sources...", Toast.LENGTH_SHORT).show()
                                    scope.launch {
                                        val streams = fetchBridgeStreams(sourceBridgeUrl, item.bridgeType, item.bridgeId, useDoh)
                                        if (streams.isNotEmpty()) {
                                            val playable = item.copy(streamUrl = streams.first().url, sources = streams)
                                            addToContinueWatching(playable)
                                            if (playerMode == "EXTERNAL") {
                                                openInExternalPlayer(context, streams.first().url, item.title)
                                            } else {
                                                selectedMedia = playable
                                            }
                                        } else {
                                            Toast.makeText(context, "Stream link illa. Settings-la stream bridge add pannunga.", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            }
                        }
                    )
                }
            }

            if (showBridgePicker) {
                AlertDialog(
                    onDismissRequest = { showBridgePicker = false },
                    containerColor = Color(0xFF0D0D11),
                    title = { Text("Select Bridge", color = Color.White, fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (activeBridgeName.isBlank()) currentTheme.accent.copy(alpha = 0.2f) else Color.Transparent)
                                    .clickable {
                                        activeBridgeName = ""
                                        prefs.edit().remove("active_bridge_v4").apply()
                                        showBridgePicker = false
                                    }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("All Sources (Auto)", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                if (activeBridgeName.isBlank()) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = currentTheme.accent)
                                }
                            }

                            savedBridges.forEach { b ->
                                val isSelected = b.name == activeBridgeName
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isSelected) currentTheme.accent.copy(alpha = 0.2f) else Color.Transparent)
                                        .clickable {
                                            activeBridgeName = b.name
                                            prefs.edit().putString("active_bridge_v4", b.name).apply()
                                            showBridgePicker = false
                                        }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(b.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        Text(b.url, color = Color.Gray, fontSize = 10.sp, maxLines = 1)
                                    }
                                    if (isSelected) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = currentTheme.accent)
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showBridgePicker = false; showSettings = true }) {
                            Text("Manage", color = currentTheme.accent)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showBridgePicker = false }) { Text("Close", color = Color.LightGray) }
                    }
                )
            }

            if (showSettings) {
                var expandedFolder by remember { mutableStateOf("DoH") }
                var inputM3u by remember { mutableStateOf(savedPlaylistUrl) }
                var newBridgeName by remember { mutableStateOf("") }
                var newBridgeUrl by remember { mutableStateOf("") }
                var directUrlTitle by remember { mutableStateOf("Direct Stream") }
                var directUrlInput by remember { mutableStateOf("") }
                var directClearKey by remember { mutableStateOf("") }
                var inputAccName by remember { mutableStateOf(accountName) }
                var inputAccEmail by remember { mutableStateOf(accountEmail) }
                var inputSyncCode by remember { mutableStateOf("") }

                AlertDialog(
                    onDismissRequest = { showSettings = false },
                    containerColor = Color(0xFF0A0A0D),
                    title = { Text(tLabel(systemLanguage, "Settings"), color = Color.White, fontWeight = FontWeight.Bold) },
                    text = {
                        Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SettingsFolderHeader("1. DoH (DNS over HTTPS)", expandedFolder == "DoH", currentTheme.accent) {
                                expandedFolder = if (expandedFolder == "DoH") "" else "DoH"
                            }
                            if (expandedFolder == "DoH") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF14141A))
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Enable Cloudflare DoH", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text("Indian sites-kku OFF vachukkonga", color = Color.Gray, fontSize = 10.sp)
                                    }
                                    Switch(
                                        checked = useDoh,
                                        onCheckedChange = {
                                            useDoh = it
                                            prefs.edit().putBoolean("use_doh", it).apply()
                                        }
                                    )
                                }
                            }

                            SettingsFolderHeader("2. Themes (Dark Mode + 9 Colors)", expandedFolder == "Themes", currentTheme.accent) {
                                expandedFolder = if (expandedFolder == "Themes") "" else "Themes"
                            }
                            if (expandedFolder == "Themes") {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AppTheme.values().forEach { t ->
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(CircleShape)
                                                    .background(t.bg)
                                                    .border(
                                                        width = if (t == currentTheme) 3.dp else 2.dp,
                                                        color = if (t == currentTheme) t.accent else Color.Gray,
                                                        shape = CircleShape
                                                    )
                                                    .clickable {
                                                        currentThemeName = t.name
                                                        prefs.edit().putString("theme", t.name).apply()
                                                    }
                                            )
                                            Text(t.label.split(" ").first(), color = Color.LightGray, fontSize = 9.sp)
                                        }
                                    }
                                }
                            }

                            SettingsFolderHeader("3. System Language", expandedFolder == "SysLang", currentTheme.accent) {
                                expandedFolder = if (expandedFolder == "SysLang") "" else "SysLang"
                            }
                            if (expandedFolder == "SysLang") {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("English", "Tamil", "Malayalam").forEach { lang ->
                                        FilterChip(
                                            selected = systemLanguage == lang,
                                            onClick = {
                                                systemLanguage = lang
                                                prefs.edit().putString("sys_lang", lang).apply()
                                            },
                                            label = { Text(lang, fontSize = 11.sp) }
                                        )
                                    }
                                }
                            }

                            SettingsFolderHeader("4. Filter Language", expandedFolder == "FilterLang", currentTheme.accent) {
                                expandedFolder = if (expandedFolder == "FilterLang") "" else "FilterLang"
                            }
                            if (expandedFolder == "FilterLang") {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("All", "Tamil", "Malayalam").forEach { lang ->
                                        FilterChip(
                                            selected = filterLanguage == lang,
                                            onClick = {
                                                filterLanguage = lang
                                                prefs.edit().putString("filter_lang", lang).apply()
                                            },
                                            label = { Text(lang, fontSize = 11.sp) }
                                        )
                                    }
                                }
                            }

                            SettingsFolderHeader("5. Account & Sync (Phone ↔ TV)", expandedFolder == "Account", currentTheme.accent) {
                                expandedFolder = if (expandedFolder == "Account") "" else "Account"
                            }
                            if (expandedFolder == "Account") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF1A1A22))
                                            .border(2.dp, currentTheme.accent, CircleShape)
                                            .clickable { photoPickerLauncher.launch(arrayOf("image/*")) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (accountPhotoUri.isNotBlank()) {
                                            AsyncImage(
                                                model = Uri.parse(accountPhotoUri),
                                                contentDescription = "Profile Photo",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(Icons.Default.Person, contentDescription = "Add Photo", tint = Color.White, modifier = Modifier.size(28.dp))
                                        }
                                    }
                                    Column {
                                        Button(
                                            onClick = { photoPickerLauncher.launch(arrayOf("image/*")) },
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F1F28)),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                        ) {
                                            Text("Add / Change Photo", color = Color.White, fontSize = 11.sp)
                                        }
                                        if (accountPhotoUri.isNotBlank()) {
                                            TextButton(
                                                onClick = {
                                                    accountPhotoUri = ""
                                                    prefs.edit().remove("account_photo").apply()
                                                },
                                                contentPadding = PaddingValues(0.dp)
                                            ) {
                                                Text("Remove Photo", color = Color(0xFFFF4D6D), fontSize = 10.sp)
                                            }
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = inputAccName,
                                    onValueChange = { inputAccName = it },
                                    placeholder = { Text("Profile Name", fontSize = 12.sp) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = inputAccEmail,
                                    onValueChange = { inputAccEmail = it },
                                    placeholder = { Text("Email (Optional)", fontSize = 12.sp) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        accountName = inputAccName.ifBlank { "Net Star User" }
                                        accountEmail = inputAccEmail.trim()
                                        prefs.edit()
                                            .putString("account_name", accountName)
                                            .putString("account_email", accountEmail)
                                            .apply()
                                        Toast.makeText(context, "Account saved!", Toast.LENGTH_SHORT).show()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = currentTheme.accent)
                                ) {
                                    Text("Save Account")
                                }

                                Divider(color = Color.White.copy(alpha = 0.1f))
                                Text("Sync Favorites, Sources & Continue Watching:", color = Color.LightGray, fontSize = 11.sp)
                                Button(
                                    onClick = {
                                        val code = exportSyncCode()
                                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cb.setPrimaryClip(ClipData.newPlainText("NetStarSync", code))
                                        Toast.makeText(context, "Sync Code copied! TV-la paste pannunga.", Toast.LENGTH_LONG).show()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669))
                                ) {
                                    Text("Copy Sync Code (Export)")
                                }
                                OutlinedTextField(
                                    value = inputSyncCode,
                                    onValueChange = { inputSyncCode = it },
                                    placeholder = { Text("Paste Sync Code here...", fontSize = 11.sp) },
                                    maxLines = 2,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        if (importSyncCode(inputSyncCode)) {
                                            Toast.makeText(context, "Data synced successfully!", Toast.LENGTH_SHORT).show()
                                            inputSyncCode = ""
                                            refreshTrigger++
                                        } else {
                                            Toast.makeText(context, "Invalid Sync Code.", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = currentTheme.accent)
                                ) {
                                    Text("Restore Sync Code (Import)")
                                }
                            }

                            SettingsFolderHeader("6. Player Engine", expandedFolder == "Player", currentTheme.accent) {
                                expandedFolder = if (expandedFolder == "Player") "" else "Player"
                            }
                            if (expandedFolder == "Player") {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf(
                                        "AUTO" to "In-App (Live/MPD: Exo, Movies: LibVLC)",
                                        "LIBVLC" to "LibVLC Player Only",
                                        "EXTERNAL" to "External Player (Phone / TV)"
                                    ).forEach { (code, label) ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (playerMode == code) currentTheme.accent.copy(alpha = 0.2f) else Color(0xFF14141A))
                                                .clickable {
                                                    playerMode = code
                                                    prefs.edit().putString("player_mode", code).apply()
                                                }
                                                .padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(selected = playerMode == code, onClick = {
                                                playerMode = code
                                                prefs.edit().putString("player_mode", code).apply()
                                            })
                                            Text(label, color = Color.White, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }

                            SettingsFolderHeader("7. Bridges & Live TV Playlist", expandedFolder == "Sources", currentTheme.accent) {
                                expandedFolder = if (expandedFolder == "Sources") "" else "Sources"
                            }
                            if (expandedFolder == "Sources") {
                                OutlinedTextField(
                                    value = newBridgeName,
                                    onValueChange = { newBridgeName = it },
                                    placeholder = { Text("Bridge Name", fontSize = 12.sp) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = newBridgeUrl,
                                    onValueChange = { newBridgeUrl = it },
                                    placeholder = { Text("https://.../manifest.json", fontSize = 12.sp) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        if (newBridgeName.isNotBlank() && newBridgeUrl.isNotBlank()) {
                                            val b = BridgeSource(newBridgeName.trim(), newBridgeUrl.trim())
                                            val updated = savedBridges + b
                                            savedBridges = updated
                                            prefs.edit().putStringSet("bridges_v4", updated.map { "${it.name}||${it.url}" }.toSet()).apply()
                                            newBridgeName = ""
                                            newBridgeUrl = ""
                                            Toast.makeText(context, "Bridge added!", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = currentTheme.accent)
                                ) {
                                    Text("Add Bridge")
                                }

                                savedBridges.forEach { b ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF14141A)).padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(b.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            Text(b.url, color = Color.Gray, fontSize = 10.sp, maxLines = 1)
                                        }
                                        IconButton(onClick = {
                                            val updated = savedBridges.filterNot { it.name == b.name && it.url == b.url }
                                            savedBridges = updated
                                            prefs.edit().putStringSet("bridges_v4", updated.map { "${it.name}||${it.url}" }.toSet()).apply()
                                            if (activeBridgeName == b.name) {
                                                activeBridgeName = ""
                                                prefs.edit().remove("active_bridge_v4").apply()
                                            }
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFFF4D6D))
                                        }
                                    }
                                }

                                Divider(color = Color.White.copy(alpha = 0.1f))
                                OutlinedTextField(
                                    value = inputM3u,
                                    onValueChange = { inputM3u = it },
                                    placeholder = { Text("Live TV .m3u URLs (comma separated)", fontSize = 12.sp) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {
                                        prefs.edit().putString("m3u_url", inputM3u.trim()).apply()
                                        savedPlaylistUrl = inputM3u.trim()
                                    }, colors = ButtonDefaults.buttonColors(containerColor = currentTheme.accent)) {
                                        Text("Load M3U")
                                    }
                                    if (savedPlaylistUrl.isNotBlank()) {
                                        OutlinedButton(onClick = {
                                            prefs.edit().putString("m3u_url", "").apply()
                                            savedPlaylistUrl = ""
                                            inputM3u = ""
                                            customLiveChannels = emptyList()
                                        }) { Text("Clear", color = Color.Red) }
                                    }
                                }
                            }

                            SettingsFolderHeader("8. Play Direct Video URL", expandedFolder == "DirectUrl", currentTheme.accent) {
                                expandedFolder = if (expandedFolder == "DirectUrl") "" else "DirectUrl"
                            }
                            if (expandedFolder == "DirectUrl") {
                                OutlinedTextField(
                                    value = directUrlTitle,
                                    onValueChange = { directUrlTitle = it },
                                    placeholder = { Text("Video Name (Optional)", fontSize = 12.sp) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = directUrlInput,
                                    onValueChange = { directUrlInput = it },
                                    placeholder = { Text("https://... (.m3u8 / .mp4 / .mpd)", fontSize = 12.sp) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = directClearKey,
                                    onValueChange = { directClearKey = it },
                                    placeholder = { Text("Optional ClearKey (keyId:key)", fontSize = 12.sp) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            val url = directUrlInput.trim()
                                            val key = directClearKey.trim().ifBlank { null }
                                            if (url.startsWith("http://") || url.startsWith("https://")) {
                                                val cat = if (url.contains(".m3u8", true) || url.contains(".mpd", true)) "Live TV" else "Movies"
                                                val m = MediaContent(
                                                    title = directUrlTitle.ifBlank { "Direct Stream" },
                                                    category = cat,
                                                    info = "",
                                                    streamUrl = url,
                                                    sources = listOf(StreamSource("Direct Link", url, emptyMap(), key)),
                                                    clearKey = key
                                                )
                                                addToContinueWatching(m)
                                                selectedMedia = m
                                                showSettings = false
                                            } else {
                                                Toast.makeText(context, "Valid http/https URL podunga.", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = currentTheme.accent)
                                    ) {
                                        Text("Play Now")
                                    }
                                    OutlinedButton(onClick = { directUrlInput = ""; directClearKey = "" }) {
                                        Text("Clear", color = Color.LightGray)
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showSettings = false }) { Text("Done", color = currentTheme.accent) }
                    }
                )
            }
        }
    }
}

@Composable
fun SettingsFolderHeader(title: String, isExpanded: Boolean, accent: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF16161C))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Icon(
            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = null,
            tint = accent
        )
    }
}

@Composable
fun SeriesEpisodesScreen(
    series: MediaContent,
    episodes: List<SeriesEpisode>,
    isLoading: Boolean,
    theme: AppTheme,
    onBack: () -> Unit,
    onPlayEpisode: (SeriesEpisode) -> Unit
) {
    val seasons = remember(episodes) { episodes.map { it.season }.distinct().sorted() }
    var selectedSeason by remember(seasons) { mutableStateOf(seasons.firstOrNull() ?: 1) }
    val visibleEpisodes = remember(episodes, selectedSeason) {
        episodes.filter { it.season == selectedSeason }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.bg)
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(
                text = series.title,
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = theme.accent)
            }
            return
        }

        if (seasons.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No episodes found.", color = Color.Gray, fontSize = 13.sp)
            }
            return
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            seasons.forEach { sNum ->
                val isSelected = sNum == selectedSeason
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (isSelected) Color(0xFF2563EB) else Color(0xFF1A1A22))
                        .clickable { selectedSeason = sNum }
                        .padding(horizontal = 18.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Season $sNum",
                        color = if (isSelected) Color.White else Color.LightGray,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        fontSize = 13.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(visibleEpisodes) { ep ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(theme.card)
                        .clickable { onPlayEpisode(ep) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(126.dp)
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black)
                    ) {
                        val thumb = ep.thumbnail ?: series.iconUrl
                        if (!thumb.isNullOrBlank()) {
                            AsyncImage(
                                model = thumb,
                                contentDescription = ep.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = theme.accent,
                                modifier = Modifier.size(30.dp).align(Alignment.Center)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.78f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("${ep.episode}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = ep.title,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (ep.released.isNotBlank()) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(ep.released, color = Color.LightGray, fontSize = 10.sp)
                            }
                        }
                        if (ep.overview.isNotBlank()) {
                            Text(
                                text = ep.overview,
                                color = Color(0xFF94A3B8),
                                fontSize = 12.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NetStarHomeScreen(
    isTv: Boolean,
    theme: AppTheme,
    systemLanguage: String,
    filterLanguage: String,
    activeBridgeLabel: String,
    accountPhotoUri: String,
    onOpenVpn: () -> Unit,
    onRefresh: () -> Unit,
    onOpenBridgePicker: () -> Unit,
    onOpenSettings: () -> Unit,
    catalogNames: List<String>,
    continueWatching: List<MediaContent>,
    allOriginalItems: List<MediaContent>,
    favoriteTitles: Set<String>,
    onToggleFavorite: (String) -> Unit,
    selectedTab: String,
    onSelectTab: (String) -> Unit,
    selectedCatalog: String,
    onSelectCatalog: (String) -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    gridState: LazyGridState,
    lastFocusedIndex: Int,
    returningFromPlayer: Boolean,
    onConsumeReturn: () -> Unit,
    isLoading: Boolean,
    onPlay: (MediaContent, Int) -> Unit
) {
    val context = LocalContext.current
    var downloadedList by remember { mutableStateOf<List<MediaContent>>(emptyList()) }
    val restoreFocusRequester = remember { FocusRequester() }

    LaunchedEffect(selectedTab) {
        if (selectedTab == "Downloads") downloadedList = getDownloadedVideos(context)
    }

    val liveCatalogChips = remember(isTv) {
        if (isTv) listOf("All", "Tamil", "Malayalam", "Others")
        else listOf("All", "Tamil", "Malayalam", "Kids", "Others")
    }

    val filteredList = when (selectedTab) {
        "Downloads" -> downloadedList
        "Kids" -> allOriginalItems.filter { it.category == "Live TV" && it.catalogName == "Kids" }
        "Favorite" -> allOriginalItems.filter { favoriteTitles.contains(it.title) }
        "Live TV" -> allOriginalItems.filter { item ->
            item.category == "Live TV" && when (selectedCatalog) {
                "All" -> true
                "Tamil" -> item.catalogName == "Tamil"
                "Malayalam" -> item.catalogName == "Malayalam"
                "Kids" -> item.catalogName == "Kids"
                "Others" -> item.catalogName == "Others"
                else -> item.catalogName == selectedCatalog
            }
        }
        "Movies" -> allOriginalItems.filter { item ->
            val matchesTab = item.category == "Movies"
            val matchesCat = selectedCatalog == "All" || item.catalogName == selectedCatalog
            val matchesLang = filterLanguage == "All" || item.language == "All" || item.language == filterLanguage
            matchesTab && matchesCat && matchesLang
        }
        else -> emptyList()
    }

    val searchLive = remember(searchQuery, allOriginalItems) {
        if (searchQuery.isBlank()) emptyList()
        else allOriginalItems.filter { it.category == "Live TV" && it.title.contains(searchQuery, true) }
    }
    val searchMovies = remember(searchQuery, allOriginalItems) {
        if (searchQuery.isBlank()) emptyList()
        else allOriginalItems.filter { it.category == "Movies" && it.bridgeType != "series" && it.title.contains(searchQuery, true) }
    }
    val searchSeries = remember(searchQuery, allOriginalItems) {
        if (searchQuery.isBlank()) emptyList()
        else allOriginalItems.filter { it.bridgeType == "series" && it.title.contains(searchQuery, true) }
    }

    LaunchedEffect(returningFromPlayer, filteredList.size) {
        if (returningFromPlayer && lastFocusedIndex in filteredList.indices) {
            gridState.scrollToItem(lastFocusedIndex)
            delay(120)
            try { restoreFocusRequester.requestFocus() } catch (_: Exception) {}
            onConsumeReturn()
        }
    }

    val navItems = if (isTv) {
        listOf(
            Triple("Live TV", Icons.Default.LiveTv, tLabel(systemLanguage, "Live TV")),
            Triple("Kids", Icons.Default.ChildCare, tLabel(systemLanguage, "Kids")),
            Triple("Movies", Icons.Default.Movie, tLabel(systemLanguage, "Movies")),
            Triple("Search", Icons.Default.Search, tLabel(systemLanguage, "Search")),
            Triple("Favorite", Icons.Default.Favorite, tLabel(systemLanguage, "Favorite")),
            Triple("Downloads", Icons.Default.Download, tLabel(systemLanguage, "Downloads"))
        )
    } else {
        listOf(
            Triple("Live TV", Icons.Default.LiveTv, tLabel(systemLanguage, "Live TV")),
            Triple("Movies", Icons.Default.Movie, tLabel(systemLanguage, "Movies")),
            Triple("Search", Icons.Default.Search, tLabel(systemLanguage, "Search")),
            Triple("Favorite", Icons.Default.Favorite, tLabel(systemLanguage, "Favorite")),
            Triple("Downloads", Icons.Default.Download, tLabel(systemLanguage, "Downloads"))
        )
    }

    val gridMinSize = if (selectedTab == "Live TV" || selectedTab == "Kids") {
        if (isTv) 172.dp else 155.dp
    } else {
        if (isTv) 136.dp else 112.dp
    }

    val mainContent: @Composable (Modifier) -> Unit = { mod ->
        Column(modifier = mod.fillMaxSize().padding(if (isTv) 16.dp else 12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF121218))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.netstar_logo),
                        contentDescription = "Logo",
                        contentScale = ContentScale.Crop,
                        modifier = (if (isTv) Modifier.width(68.dp).height(38.dp) else Modifier.size(36.dp))
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, theme.accent, RoundedCornerShape(8.dp))
                    )
                    if (isTv) {
                        Text(
                            text = tLabel(systemLanguage, selectedTab),
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(onClick = onOpenVpn, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.VpnKey, contentDescription = "VPN", tint = theme.accent, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onRefresh, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    TextButton(
                        onClick = onOpenBridgePicker,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text(activeBridgeLabel.take(10), color = Color.White, fontSize = 11.sp, maxLines = 1)
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1E1E28))
                            .border(1.5.dp, theme.accent, CircleShape)
                            .clickable { onOpenSettings() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (accountPhotoUri.isNotBlank()) {
                            AsyncImage(
                                model = Uri.parse(accountPhotoUri),
                                contentDescription = "Account",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(Icons.Default.Person, contentDescription = "Account", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            if (selectedTab == "Search") {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Search Live TV, Movies, Series...", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = theme.accent) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))

                if (searchQuery.isBlank()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Type channel, movie or web series name...", color = Color.Gray, fontSize = 13.sp)
                    }
                } else if (searchLive.isEmpty() && searchMovies.isEmpty() && searchSeries.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No results found.", color = Color.Gray, fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (searchLive.isNotEmpty()) {
                            item {
                                Text("Live TV (${searchLive.size})", color = theme.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(6.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(searchLive) { item ->
                                        Box(modifier = Modifier.width(if (isTv) 172.dp else 150.dp)) {
                                            MediaCard(
                                                item = item,
                                                theme = theme,
                                                isTv = isTv,
                                                isFav = favoriteTitles.contains(item.title),
                                                onToggleFav = { onToggleFavorite(item.title) },
                                                onClick = { onPlay(item, -1) },
                                                onDownload = { downloadVideo(context, item) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (searchMovies.isNotEmpty()) {
                            item {
                                Text("Movies (${searchMovies.size})", color = theme.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(6.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(searchMovies) { item ->
                                        Box(modifier = Modifier.width(if (isTv) 136.dp else 112.dp)) {
                                            MediaCard(
                                                item = item,
                                                theme = theme,
                                                isTv = isTv,
                                                isFav = favoriteTitles.contains(item.title),
                                                onToggleFav = { onToggleFavorite(item.title) },
                                                onClick = { onPlay(item, -1) },
                                                onDownload = { downloadVideo(context, item) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (searchSeries.isNotEmpty()) {
                            item {
                                Text("Series (${searchSeries.size})", color = theme.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(6.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(searchSeries) { item ->
                                        Box(modifier = Modifier.width(if (isTv) 136.dp else 112.dp)) {
                                            MediaCard(
                                                item = item,
                                                theme = theme,
                                                isTv = isTv,
                                                isFav = favoriteTitles.contains(item.title),
                                                onToggleFav = { onToggleFavorite(item.title) },
                                                onClick = { onPlay(item, -1) },
                                                onDownload = { downloadVideo(context, item) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (selectedTab == "Live TV") {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        liveCatalogChips.forEach { cat ->
                            FilterChip(
                                selected = selectedCatalog == cat,
                                onClick = { onSelectCatalog(cat) },
                                label = { Text(cat, fontSize = 11.sp, maxLines = 1) }
                            )
                        }
                    }
                } else if (catalogNames.isNotEmpty() && selectedTab == "Movies") {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (listOf("All") + catalogNames).forEach { cat ->
                            FilterChip(
                                selected = selectedCatalog == cat,
                                onClick = { onSelectCatalog(cat) },
                                label = { Text(cat, fontSize = 11.sp, maxLines = 1) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (isLoading && selectedTab != "Downloads") {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = theme.accent)
                    }
                } else {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = gridMinSize),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Continue Watching scrolls WITH the grid content!
                        if (continueWatching.isNotEmpty() && (selectedTab == "Live TV" || selectedTab == "Movies")) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Column {
                                    Text("Continue Watching", color = theme.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        items(continueWatching) { cwItem ->
                                            val cwWidth = if (cwItem.category == "Live TV") {
                                                if (isTv) 168.dp else 148.dp
                                            } else {
                                                if (isTv) 130.dp else 108.dp
                                            }
                                            Box(modifier = Modifier.width(cwWidth)) {
                                                MediaCard(
                                                    item = cwItem,
                                                    theme = theme,
                                                    isTv = isTv,
                                                    isFav = favoriteTitles.contains(cwItem.title),
                                                    onToggleFav = { onToggleFavorite(cwItem.title) },
                                                    onClick = { onPlay(cwItem, -1) },
                                                    onDownload = { downloadVideo(context, cwItem) }
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                }
                            }
                        }

                        if (filteredList.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("No items found.", color = Color.Gray, fontSize = 13.sp)
                                }
                            }
                        } else {
                            itemsIndexed(filteredList) { index, item ->
                                MediaCard(
                                    item = item,
                                    theme = theme,
                                    isTv = isTv,
                                    isFav = favoriteTitles.contains(item.title),
                                    focusModifier = if (index == lastFocusedIndex) Modifier.focusRequester(restoreFocusRequester) else Modifier,
                                    onToggleFav = { onToggleFavorite(item.title) },
                                    onClick = { onPlay(item, index) },
                                    onDownload = { downloadVideo(context, item) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isTv) {
        Row(modifier = Modifier.fillMaxSize().background(theme.bg)) {
            NavigationRail(
                containerColor = theme.card,
                modifier = Modifier.width(84.dp).fillMaxHeight()
            ) {
                Spacer(modifier = Modifier.height(12.dp))
                navItems.forEach { (id, icon, label) ->
                    NavigationRailItem(
                        selected = selectedTab == id,
                        onClick = { onSelectTab(id) },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label, fontSize = 10.sp, maxLines = 1) },
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = theme.accent,
                            selectedTextColor = theme.accent,
                            unselectedIconColor = Color.Gray,
                            unselectedTextColor = Color.Gray,
                            indicatorColor = theme.accent.copy(alpha = 0.18f)
                        )
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                NavigationRailItem(
                    selected = false,
                    onClick = onOpenSettings,
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                    label = { Text(tLabel(systemLanguage, "Settings"), fontSize = 10.sp, maxLines = 1) },
                    colors = NavigationRailItemDefaults.colors(
                        unselectedIconColor = theme.accent,
                        unselectedTextColor = Color.LightGray
                    )
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
            mainContent(Modifier.weight(1f))
        }
    } else {
        Scaffold(
            containerColor = theme.bg,
            bottomBar = {
                NavigationBar(containerColor = theme.card) {
                    navItems.forEach { (id, icon, label) ->
                        NavigationBarItem(
                            selected = selectedTab == id,
                            onClick = { onSelectTab(id) },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label, fontSize = 10.sp, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = theme.accent,
                                selectedTextColor = theme.accent,
                                unselectedIconColor = Color.Gray,
                                unselectedTextColor = Color.Gray,
                                indicatorColor = theme.accent.copy(alpha = 0.15f)
                            )
                        )
                    }
                }
            }
        ) { innerPadding ->
            mainContent(Modifier.padding(innerPadding))
        }
    }
}

@Composable
fun MediaCard(
    item: MediaContent,
    theme: AppTheme,
    isTv: Boolean,
    isFav: Boolean,
    focusModifier: Modifier = Modifier,
    onToggleFav: () -> Unit,
    onClick: () -> Unit,
    onDownload: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val isLive = item.category == "Live TV"
    val aspect = if (isLive) 16f / 9f else 2f / 3f

    Column(
        modifier = focusModifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (isFocused) theme.accent.copy(alpha = 0.14f) else theme.card)
            .border(
                width = if (isFocused) (if (isTv) 3.dp else 2.dp) else 1.dp,
                color = if (isFocused) theme.accent else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(10.dp)
            )
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .clickable { onClick() }
            .padding(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspect)
                .clip(RoundedCornerShape(8.dp))
                .background(theme.bg)
        ) {
            if (!item.iconUrl.isNullOrBlank()) {
                AsyncImage(
                    model = item.iconUrl,
                    contentDescription = item.title,
                    contentScale = if (isLive) ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = theme.accent,
                    modifier = Modifier.size(32.dp).align(Alignment.Center)
                )
            }
            IconButton(
                onClick = onToggleFav,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(if (isTv) 28.dp else 24.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.65f))
            ) {
                Icon(
                    imageVector = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Fav",
                    tint = if (isFav) theme.accent else Color.White,
                    modifier = Modifier.size(if (isTv) 16.dp else 14.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = item.title,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (isTv) 12.sp else 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (item.category == "Movies" && item.streamUrl.isNotBlank() && !isTv) {
                IconButton(onClick = onDownload, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Download, contentDescription = "Download", tint = theme.accent, modifier = Modifier.size(15.dp))
                }
            }
        }
    }
}

@Composable
fun NetStarExoPlayerScreen(
    media: MediaContent,
    theme: AppTheme,
    isFav: Boolean,
    onToggleFav: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val availableSources = remember(media) {
        if (media.sources.isNotEmpty()) media.sources else listOf(StreamSource("Default", media.streamUrl, emptyMap(), media.clearKey))
    }
    var currentSourceUrl by remember(media) { mutableStateOf(media.streamUrl) }
    val activeSource = availableSources.find { it.url == currentSourceUrl } ?: availableSources.first()
    var resizeMode by remember { mutableStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var showSourcesDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var qualityTracks by remember { mutableStateOf<List<Pair<String, TrackSelectionOverride?>>>(emptyList()) }
    var audioTracks by remember { mutableStateOf<List<Pair<String, TrackSelectionOverride>>>(emptyList()) }
    var statusText by remember { mutableStateOf("Live TV (ExoPlayer)...") }

    var isPlayingState by remember { mutableStateOf(true) }
    var currentTimeMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var clockText by remember { mutableStateOf(getCurrentClockText()) }
    var volumePercent by remember { mutableStateOf(100) }

    val focusRequester = remember { FocusRequester() }
    val playBtnFocus = remember { FocusRequester() }

    val exoPlayer = remember(currentSourceUrl, activeSource.clearKey) {
        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent(activeSource.headers["User-Agent"] ?: "Mozilla/5.0")
            .apply { if (activeSource.headers.isNotEmpty()) setDefaultRequestProperties(activeSource.headers) }

        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(8))

        val clearKeyJson = activeSource.clearKey?.let { buildClearKeyJson(it) }
        if (clearKeyJson != null) {
            val drmCallback = LocalMediaDrmCallback(clearKeyJson.toByteArray(Charsets.UTF_8))
            val drmSessionManager = DefaultDrmSessionManager.Builder()
                .setUuidAndExoMediaDrmProvider(C.CLEARKEY_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
                .build(drmCallback)
            mediaSourceFactory.setDrmSessionManagerProvider { drmSessionManager }
        }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(8000, 30000, 1000, 2000)
            .build()

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .build()
            .apply {
                trackSelectionParameters = trackSelectionParameters
                    .buildUpon()
                    .setForceHighestSupportedBitrate(true)
                    .build()
                setMediaItem(MediaItem.fromUri(currentSourceUrl))
                prepare()
                playWhenReady = true
            }
    }

    val loudnessEnhancer = remember(exoPlayer.audioSessionId) {
        try {
            LoudnessEnhancer(exoPlayer.audioSessionId).apply { enabled = true }
        } catch (_: Exception) { null }
    }

    LaunchedEffect(volumePercent, loudnessEnhancer) {
        val gainMb = ((volumePercent - 100) * 10).coerceAtLeast(0)
        try {
            loudnessEnhancer?.setTargetGain(gainMb)
            loudnessEnhancer?.enabled = gainMb > 0
        } catch (_: Exception) {}
    }

    LaunchedEffect(Unit) {
        while (true) {
            currentTimeMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            clockText = getCurrentClockText()
            delay(1000)
        }
    }

    LaunchedEffect(isPlayingState) {
        delay(80)
        if (!isPlayingState) {
            try { playBtnFocus.requestFocus() } catch (_: Exception) {}
        } else {
            try { focusRequester.requestFocus() } catch (_: Exception) {}
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                statusText = when (playbackState) {
                    Player.STATE_BUFFERING -> "Buffering..."
                    Player.STATE_READY -> ""
                    Player.STATE_ENDED -> "Reconnecting..."
                    else -> ""
                }
                if (playbackState == Player.STATE_ENDED) {
                    exoPlayer.seekToDefaultPosition()
                    exoPlayer.prepare()
                    exoPlayer.play()
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                statusText = "Stream error (${error.errorCodeName})"
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            try { loudnessEnhancer?.release() } catch (_: Exception) {}
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
            isPlayingState = false
        } else {
            exoPlayer.play()
            isPlayingState = true
        }
    }

    fun seekBy(deltaMs: Long) {
        val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, durationMs.coerceAtLeast(1L))
        exoPlayer.seekTo(target)
        currentTimeMs = target
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    when (keyEvent.key) {
                        Key.Back, Key.Escape -> { onBack(); true }
                        Key.DirectionLeft -> { seekBy(-10_000L); true }
                        Key.DirectionRight -> { seekBy(10_000L); true }
                        Key.DirectionCenter, Key.Enter -> {
                            if (isPlayingState) { togglePlayPause(); true } else false
                        }
                        else -> false
                    }
                } else false
            }
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {
                togglePlayPause()
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    isClickable = false
                    isFocusable = false
                    this.resizeMode = resizeMode
                }
            },
            update = { it.resizeMode = resizeMode },
            modifier = Modifier.fillMaxSize()
        )
        if (statusText.isNotEmpty()) {
            Text(
                statusText,
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.65f)).padding(10.dp)
            )
        }

        if (!isPlayingState) {
            Row(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    IconButton(onClick = { exoPlayer.seekToDefaultPosition(); exoPlayer.play(); isPlayingState = true }) {
                        Icon(Icons.Default.Replay, contentDescription = "Restart", tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(clockText, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(media.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(activeSource.name, color = Color.LightGray, fontSize = 12.sp, maxLines = 1)
                }
            }

            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(28.dp)
            ) {
                IconButton(
                    onClick = { seekBy(-10_000L) },
                    modifier = Modifier.size(54.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(Icons.Default.Replay10, contentDescription = "Back 10s", tint = Color.White, modifier = Modifier.size(34.dp))
                }
                IconButton(
                    onClick = { togglePlayPause() },
                    modifier = Modifier.size(66.dp).clip(CircleShape).background(theme.accent).focusRequester(playBtnFocus)
                ) {
                    Icon(
                        imageVector = if (isPlayingState) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = Color.White,
                        modifier = Modifier.size(40.dp)
                    )
                }
                IconButton(
                    onClick = { seekBy(10_000L) },
                    modifier = Modifier.size(54.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(Icons.Default.Forward10, contentDescription = "Forward 10s", tint = Color.White, modifier = Modifier.size(34.dp))
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(formatTimeMs(currentTimeMs), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = if (durationMs > 0) (currentTimeMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                        onValueChange = { frac ->
                            if (durationMs > 0) {
                                val target = (frac * durationMs).toLong()
                                currentTimeMs = target
                                exoPlayer.seekTo(target)
                            }
                        },
                        colors = SliderDefaults.colors(thumbColor = theme.accent, activeTrackColor = Color.White, inactiveTrackColor = Color.Gray),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        if (durationMs > 0) "-${formatTimeMs((durationMs - currentTimeMs).coerceAtLeast(0L))}" else "LIVE",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvFocusButton(
                        text = "Vol: $volumePercent%",
                        theme = theme,
                        onClick = { volumePercent = if (volumePercent >= 200) 100 else volumePercent + 25 }
                    )
                    TvFocusButton(
                        text = "Resize",
                        theme = theme,
                        onClick = {
                            resizeMode = if (resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT)
                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    )
                    TvFocusButton(
                        text = "Audio",
                        theme = theme,
                        onClick = {
                            val list = mutableListOf<Pair<String, TrackSelectionOverride>>()
                            for (group in exoPlayer.currentTracks.groups) {
                                if (group.type == C.TRACK_TYPE_AUDIO) {
                                    for (i in 0 until group.length) {
                                        val f = group.getTrackFormat(i)
                                        list.add((f.label ?: f.language ?: "Audio ${list.size + 1}") to TrackSelectionOverride(group.mediaTrackGroup, i))
                                    }
                                }
                            }
                            audioTracks = list
                            showAudioDialog = true
                        }
                    )
                    TvFocusButton(text = "Source", theme = theme, onClick = { showSourcesDialog = true })
                    TvFocusButton(
                        text = "Quality",
                        theme = theme,
                        onClick = {
                            val list = mutableListOf<Pair<String, TrackSelectionOverride?>>("Auto" to null)
                            for (group in exoPlayer.currentTracks.groups) {
                                if (group.type == C.TRACK_TYPE_VIDEO) {
                                    for (i in 0 until group.length) {
                                        val h = group.getTrackFormat(i).height
                                        val label = if (h > 0) "${h}p" else "Track ${i + 1}"
                                        list.add(label to TrackSelectionOverride(group.mediaTrackGroup, i))
                                    }
                                }
                            }
                            qualityTracks = list.distinctBy { it.first }
                            showQualityDialog = true
                        }
                    )
                    TvFocusButton(text = if (isFav) "Fav ★" else "Fav ☆", theme = theme, onClick = onToggleFav)
                    TvFocusButton(text = "External", theme = theme, onClick = { openInExternalPlayer(context, currentSourceUrl, media.title) })
                }
            }
        }

        if (showSourcesDialog) {
            AlertDialog(
                onDismissRequest = { showSourcesDialog = false },
                containerColor = Color(0xFF0D0D11),
                title = { Text("Select Source", color = Color.White) },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        availableSources.forEach { src ->
                            TextButton(onClick = { currentSourceUrl = src.url; showSourcesDialog = false; isPlayingState = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(src.name, color = if (src.url == currentSourceUrl) theme.accent else Color.White)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showSourcesDialog = false }) { Text("Close", color = theme.accent) } }
            )
        }
        if (showQualityDialog) {
            AlertDialog(
                onDismissRequest = { showQualityDialog = false },
                containerColor = Color(0xFF0D0D11),
                title = { Text("Video Quality", color = Color.White) },
                text = {
                    Column {
                        qualityTracks.forEach { (label, override) ->
                            TextButton(onClick = {
                                val b = exoPlayer.trackSelectionParameters.buildUpon()
                                if (override == null) b.clearOverridesOfType(C.TRACK_TYPE_VIDEO) else b.setOverrideForType(override)
                                exoPlayer.trackSelectionParameters = b.build()
                                showQualityDialog = false
                            }, modifier = Modifier.fillMaxWidth()) { Text(label, color = theme.accent) }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showQualityDialog = false }) { Text("Close", color = theme.accent) } }
            )
        }
        if (showAudioDialog) {
            AlertDialog(
                onDismissRequest = { showAudioDialog = false },
                containerColor = Color(0xFF0D0D11),
                title = { Text("Audio Track", color = Color.White) },
                text = {
                    Column {
                        if (audioTracks.isEmpty()) Text("No extra audio tracks.", color = Color.Gray)
                        else audioTracks.forEach { (label, override) ->
                            TextButton(onClick = {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon().setOverrideForType(override).build()
                                showAudioDialog = false
                            }, modifier = Modifier.fillMaxWidth()) { Text(label, color = theme.accent) }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showAudioDialog = false }) { Text("Close", color = theme.accent) } }
            )
        }
    }
}

@Composable
fun NetStarLibVlcPlayerScreen(
    media: MediaContent,
    theme: AppTheme,
    isFav: Boolean,
    onToggleFav: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val availableSources = remember(media) {
        if (media.sources.isNotEmpty()) media.sources else listOf(StreamSource("Default", media.streamUrl))
    }
    var currentSourceUrl by remember(media) { mutableStateOf(media.streamUrl) }
    val activeSource = availableSources.find { it.url == currentSourceUrl } ?: availableSources.first()
    var useHw by remember { mutableStateOf(true) }
    var statusText by remember { mutableStateOf("Loading...") }
    var scaleMode by remember { mutableStateOf(VlcMediaPlayer.ScaleType.SURFACE_BEST_FIT) }
    var showSourcesDialog by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var audioTracks by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }

    var isPlayingState by remember { mutableStateOf(true) }
    var currentTimeMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var clockText by remember { mutableStateOf(getCurrentClockText()) }
    var volumePercent by remember { mutableStateOf(100) }

    val focusRequester = remember { FocusRequester() }
    val playBtnFocus = remember { FocusRequester() }

    val libVlc = remember { LibVLC(context, arrayListOf("--network-caching=2000", "--http-reconnect", "--avcodec-fast")) }
    val vlcPlayer = remember(libVlc) { VlcMediaPlayer(libVlc) }

    LaunchedEffect(currentSourceUrl, useHw) {
        val m = Media(libVlc, Uri.parse(currentSourceUrl)).apply {
            setHWDecoderEnabled(useHw, false)
            addOption(":http-user-agent=${activeSource.headers["User-Agent"] ?: "Mozilla/5.0"}")
            activeSource.headers["Referer"]?.let { if (it.isNotBlank()) addOption(":http-referrer=$it") }
        }
        vlcPlayer.media = m
        m.release()
        vlcPlayer.videoScale = scaleMode
        vlcPlayer.volume = volumePercent
        vlcPlayer.play()
        isPlayingState = true
    }

    LaunchedEffect(volumePercent) {
        vlcPlayer.volume = volumePercent
    }

    LaunchedEffect(Unit) {
        while (true) {
            currentTimeMs = vlcPlayer.time.coerceAtLeast(0L)
            durationMs = vlcPlayer.length.coerceAtLeast(0L)
            clockText = getCurrentClockText()
            delay(1000)
        }
    }

    LaunchedEffect(isPlayingState) {
        delay(80)
        if (!isPlayingState) {
            try { playBtnFocus.requestFocus() } catch (_: Exception) {}
        } else {
            try { focusRequester.requestFocus() } catch (_: Exception) {}
        }
    }

    DisposableEffect(vlcPlayer) {
        vlcPlayer.setEventListener { event ->
            when (event.type) {
                VlcMediaPlayer.Event.Playing -> statusText = ""
                VlcMediaPlayer.Event.Buffering -> statusText = if (event.buffering < 100f) "Buffering ${event.buffering.toInt()}%..." else ""
                VlcMediaPlayer.Event.EncounteredError -> statusText = "Error! Try SW or External."
            }
        }
                onDispose {
            vlcPlayer.setEventListener(null)
            vlcPlayer.detachViews()
            kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
                try {
                    vlcPlayer.stop()
                    vlcPlayer.release()
                    libVlc.release()
                } catch (_: Exception) {}
            }
        }    

   }    
    fun togglePlayPause() {
        if (vlcPlayer.isPlaying) {
            vlcPlayer.pause()
            isPlayingState = false
        } else {
            vlcPlayer.play()
            isPlayingState = true
        }
    }

    fun seekBy(deltaMs: Long) {
        val target = (vlcPlayer.time + deltaMs).coerceIn(0L, durationMs.coerceAtLeast(1L))
        vlcPlayer.time = target
        currentTimeMs = target
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    when (keyEvent.key) {
                        Key.Back, Key.Escape -> { onBack(); true }
                        Key.DirectionLeft -> { seekBy(-10_000L); true }
                        Key.DirectionRight -> { seekBy(10_000L); true }
                        Key.DirectionCenter, Key.Enter -> {
                            if (isPlayingState) { togglePlayPause(); true } else false
                        }
                        else -> false
                    }
                } else false
            }
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {
                togglePlayPause()
            }
    ) {
        AndroidView(
            factory = { ctx ->
                VLCVideoLayout(ctx).apply {
                    isClickable = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    if (!vlcPlayer.vlcVout.areViewsAttached()) {
                        vlcPlayer.attachViews(this, null, false, false)
                    }
                }
            },
            update = { vlcPlayer.videoScale = scaleMode },
            modifier = Modifier.fillMaxSize()
        )
        if (statusText.isNotEmpty()) {
            Text(
                statusText,
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.65f)).padding(10.dp)
            )
        }

        if (!isPlayingState) {
            Row(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    IconButton(onClick = { vlcPlayer.time = 0L; vlcPlayer.play(); isPlayingState = true }) {
                        Icon(Icons.Default.Replay, contentDescription = "Restart", tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(clockText, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(media.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(activeSource.name, color = Color.LightGray, fontSize = 12.sp, maxLines = 1)
                }
            }

            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(28.dp)
            ) {
                IconButton(
                    onClick = { seekBy(-10_000L) },
                    modifier = Modifier.size(54.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(Icons.Default.Replay10, contentDescription = "Back 10s", tint = Color.White, modifier = Modifier.size(34.dp))
                }
                IconButton(
                    onClick = { togglePlayPause() },
                    modifier = Modifier.size(66.dp).clip(CircleShape).background(theme.accent).focusRequester(playBtnFocus)
                ) {
                    Icon(
                        imageVector = if (isPlayingState) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = Color.White,
                        modifier = Modifier.size(40.dp)
                    )
                }
                IconButton(
                    onClick = { seekBy(10_000L) },
                    modifier = Modifier.size(54.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(Icons.Default.Forward10, contentDescription = "Forward 10s", tint = Color.White, modifier = Modifier.size(34.dp))
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(formatTimeMs(currentTimeMs), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = if (durationMs > 0) (currentTimeMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                        onValueChange = { frac ->
                            if (durationMs > 0) {
                                val target = (frac * durationMs).toLong()
                                currentTimeMs = target
                                vlcPlayer.time = target
                            }
                        },
                        colors = SliderDefaults.colors(thumbColor = theme.accent, activeTrackColor = Color.White, inactiveTrackColor = Color.Gray),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        if (durationMs > 0) "-${formatTimeMs((durationMs - currentTimeMs).coerceAtLeast(0L))}" else "--:--",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvFocusButton(
                        text = "Vol: $volumePercent%",
                        theme = theme,
                        onClick = { volumePercent = if (volumePercent >= 200) 100 else volumePercent + 25 }
                    )
                    TvFocusButton(
                        text = "Resize",
                        theme = theme,
                        onClick = {
                            scaleMode = if (scaleMode == VlcMediaPlayer.ScaleType.SURFACE_BEST_FIT)
                                VlcMediaPlayer.ScaleType.SURFACE_FILL else VlcMediaPlayer.ScaleType.SURFACE_BEST_FIT
                            vlcPlayer.videoScale = scaleMode
                        }
                    )
                    TvFocusButton(
                        text = "Audio",
                        theme = theme,
                        onClick = {
                            audioTracks = vlcPlayer.audioTracks?.mapNotNull { t -> if (t.id >= 0) t.id to (t.name ?: "Audio ${t.id}") else null } ?: emptyList()
                            showAudioDialog = true
                        }
                    )
                    TvFocusButton(text = "Source", theme = theme, onClick = { showSourcesDialog = true })
                    TvFocusButton(text = if (useHw) "HW" else "SW", theme = theme, onClick = { useHw = !useHw })
                    TvFocusButton(text = if (isFav) "Fav ★" else "Fav ☆", theme = theme, onClick = onToggleFav)
                    TvFocusButton(text = "External", theme = theme, onClick = { openInExternalPlayer(context, currentSourceUrl, media.title) })
                }
            }
        }

        if (showSourcesDialog) {
            AlertDialog(
                onDismissRequest = { showSourcesDialog = false },
                containerColor = Color(0xFF0D0D11),
                title = { Text("Select Source", color = Color.White) },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        availableSources.forEach { src ->
                            TextButton(onClick = { currentSourceUrl = src.url; showSourcesDialog = false; isPlayingState = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(src.name, color = if (src.url == currentSourceUrl) theme.accent else Color.White)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showSourcesDialog = false }) { Text("Close", color = theme.accent) } }
            )
        }
        if (showAudioDialog) {
            AlertDialog(
                onDismissRequest = { showAudioDialog = false },
                containerColor = Color(0xFF0D0D11),
                title = { Text("Audio Track", color = Color.White) },
                text = {
                    Column {
                        if (audioTracks.isEmpty()) Text("No extra audio tracks.", color = Color.Gray)
                        else audioTracks.forEach { (id, name) ->
                            TextButton(onClick = { vlcPlayer.audioTrack = id; showAudioDialog = false }, modifier = Modifier.fillMaxWidth()) {
                                Text(name, color = theme.accent)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showAudioDialog = false }) { Text("Close", color = theme.accent) } }
            )
        }
    }
}
