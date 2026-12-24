package com.netstar.app

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import org.json.JSONObject
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer as VlcMediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import java.net.InetAddress

enum class AppTheme(val label: String, val accent: Color, val bg: Color, val card: Color) {
    MAROON_PINK("Maroon Pink", Color(0xFFFF2E7A), Color(0xFF0A0407), Color(0xFF1F0C14)),
    OCEAN_BLUE("Ocean Blue", Color(0xFF38BDF8), Color(0xFF0B0F19), Color(0xFF1E293B)),
    EMERALD("Emerald", Color(0xFF10B981), Color(0xFF07110E), Color(0xFF112620)),
    ROYAL_PURPLE("Purple", Color(0xFFA855F7), Color(0xFF0D0814), Color(0xFF1F142E)),
    CRIMSON("Crimson", Color(0xFFEF4444), Color(0xFF120606), Color(0xFF261010)),
    SUNSET("Sunset", Color(0xFFF97316), Color(0xFF140B06), Color(0xFF2B180E)),
    CYBER_CYAN("Cyber Cyan", Color(0xFF06B6D4), Color(0xFF061114), Color(0xFF0E242B)),
    GOLD("Gold Amber", Color(0xFFF59E0B), Color(0xFF141005), Color(0xFF29210B)),
    TEAL("Deep Teal", Color(0xFF14B8A6), Color(0xFF051210), Color(0xFF0D2622)),
    ROSE("Soft Rose", Color(0xFFF43F5E), Color(0xFF14070B), Color(0xFF2B1018))
}

data class StreamSource(
    val name: String,
    val url: String,
    val headers: Map<String, String> = emptyMap()
)

data class MediaContent(
    val title: String,
    val category: String, // "Live TV", "Movies", "Downloads"
    val catalogName: String = "General",
    val language: String = "All",
    val info: String,
    val iconUrl: String? = null,
    val streamUrl: String,
    val sources: List<StreamSource> = emptyList(),
    val bridgeId: String? = null,
    val bridgeType: String? = null,
    val bridgeUrl: String? = null
)

data class BridgeSource(
    val name: String,
    val url: String
)

fun cleanBridgeBaseUrl(rawUrl: String): String {
    return rawUrl.trim()
        .removeSuffix("/")
        .removeSuffix("/manifest.json")
        .removeSuffix("/")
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

            val maxCatalogs = minOf(catalogs.length(), 20)
            for (i in 0 until maxCatalogs) {
                val cat = catalogs.getJSONObject(i)
                val type = cat.optString("type", "movie")
                val id = cat.optString("id", "")
                val catName = cat.optString("name", id).ifBlank { type.uppercase() }
                if (id.isBlank()) continue
                if (!catalogNames.contains(catName)) catalogNames.add(catName)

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

                    val category = if (type.equals("tv", true) || type.equals("channel", true)) "Live TV" else "Movies"
                    val lang = when {
                        title.contains("tamil", true) || catName.contains("tamil", true) -> "Tamil"
                        title.contains("malayalam", true) || catName.contains("malayalam", true) -> "Malayalam"
                        else -> "All"
                    }
                    results.add(
                        MediaContent(
                            title = title,
                            category = category,
                            catalogName = catName,
                            language = lang,
                            info = catName,
                            iconUrl = poster,
                            streamUrl = "",
                            bridgeId = itemId,
                            bridgeType = type,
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
            var currentGroup = "Live TV"
            var currentLogo: String? = null

            for (rawLine in lines) {
                val line = rawLine.trim()
                if (line.startsWith("#EXTINF:")) {
                    val commaIndex = line.lastIndexOf(',')
                    if (commaIndex != -1 && commaIndex < line.length - 1) {
                        currentTitle = line.substring(commaIndex + 1).trim()
                    }
                    val groupMatch = Regex("""group-title="([^"]*)"""").find(line)
                    currentGroup = groupMatch?.groupValues?.getOrNull(1)?.ifBlank { "Live TV" } ?: "Live TV"
                    val logoMatch = Regex("""tvg-logo="([^"]*)"""").find(line)
                    currentLogo = logoMatch?.groupValues?.getOrNull(1)?.ifBlank { null }
                } else if (line.startsWith("http://") || line.startsWith("https://")) {
                    val lang = when {
                        currentTitle.contains("tamil", true) || currentGroup.contains("tamil", true) -> "Tamil"
                        currentTitle.contains("malayalam", true) || currentGroup.contains("malayalam", true) -> "Malayalam"
                        else -> "All"
                    }
                    channels.add(
                        MediaContent(
                            title = currentTitle,
                            category = "Live TV",
                            catalogName = currentGroup,
                            language = lang,
                            info = "LIVE • $currentGroup",
                            iconUrl = currentLogo,
                            streamUrl = line,
                            sources = listOf(StreamSource("Default Live", line))
                        )
                    )
                    currentTitle = "Live Channel"
                    currentGroup = "Live TV"
                    currentLogo = null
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
            "Movies" -> "திரைப்படம்"
            "Search" -> "தேடல்"
            "Favorite" -> "விருப்பம்"
            "Downloads" -> "பதிவிறக்கம்"
            "Settings" -> "அமைப்புகள்"
            else -> key
        }
        "Malayalam" -> when (key) {
            "Live TV" -> "ലൈവ് ടിവി"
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
            val sizeMb = file.length() / (1024 * 1024)
            val uri = Uri.fromFile(file).toString()
            MediaContent(
                title = file.nameWithoutExtension.replace("_", " "),
                category = "Downloads",
                catalogName = "Downloads",
                language = "All",
                info = "Offline • ${sizeMb} MB",
                streamUrl = uri,
                sources = listOf(StreamSource("Local File", uri))
            )
        }
}

@Composable
fun SplashVideoScreen(onFinished: () -> Unit) {
    val context = LocalContext.current
    val rawResId = remember {
        context.resources.getIdentifier("splash_video", "raw", context.packageName)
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
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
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
    val prefs = remember { context.getSharedPreferences("netstar_prefs", Context.MODE_PRIVATE) }

    var showSplash by remember { mutableStateOf(true) }
    var currentThemeName by remember { mutableStateOf(prefs.getString("theme", AppTheme.MAROON_PINK.name) ?: AppTheme.MAROON_PINK.name) }
    val currentTheme = AppTheme.values().find { it.name == currentThemeName } ?: AppTheme.MAROON_PINK

    var systemLanguage by remember { mutableStateOf(prefs.getString("sys_lang", "English") ?: "English") }
    var filterLanguage by remember { mutableStateOf(prefs.getString("filter_lang", "All") ?: "All") }
    // Player Mode: "AUTO" (Live TV->Exo, Movies->LibVLC), "LIBVLC", "EXTERNAL"
    var playerMode by remember { mutableStateOf(prefs.getString("player_mode", "AUTO") ?: "AUTO") }

    var savedBridges by remember {
        val saved = prefs.getStringSet("bridges_v3", emptySet()) ?: emptySet()
        mutableStateOf(
            saved.mapNotNull {
                val parts = it.split("||")
                if (parts.size == 2) BridgeSource(parts[0], parts[1]) else null
            }
        )
    }
    var activeBridgeName by remember { mutableStateOf(prefs.getString("active_bridge_v3", "") ?: "") }
    val activeBridge = savedBridges.find { it.name == activeBridgeName }

    var favoriteTitles by remember {
        mutableStateOf(prefs.getStringSet("favorites", emptySet()) ?: emptySet())
    }

    var selectedMedia by remember { mutableStateOf<MediaContent?>(null) }
    var useDoh by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showBridgePicker by remember { mutableStateOf(false) }
    var savedPlaylistUrl by remember { mutableStateOf(prefs.getString("m3u_url", "") ?: "") }
    var customLiveChannels by remember { mutableStateOf<List<MediaContent>>(emptyList()) }
    var bridgeCatalogs by remember { mutableStateOf<List<String>>(emptyList()) }
    var bridgeItems by remember { mutableStateOf<List<MediaContent>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var refreshTrigger by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    // Netflix-style Auto-Load & Auto-Reload from ALL saved bridges on launch (or selected bridge)
    LaunchedEffect(showSplash, activeBridgeName, savedBridges, savedPlaylistUrl, useDoh, refreshTrigger) {
        if (showSplash) return@LaunchedEffect
        isLoading = true

        customLiveChannels = if (savedPlaylistUrl.isNotBlank()) {
            fetchM3uChannels(savedPlaylistUrl, useDoh)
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
        SplashVideoScreen(onFinished = { showSplash = false })
        return
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = currentTheme.accent, background = currentTheme.bg, surface = currentTheme.card)) {
        Surface(modifier = Modifier.fillMaxSize(), color = currentTheme.bg) {
            if (selectedMedia != null) {
                BackHandler { selectedMedia = null }
                val m = selectedMedia!!
                val useLibVlc = when (playerMode) {
                    "LIBVLC" -> true
                    else -> m.category != "Live TV"
                }
                if (useLibVlc) {
                    NetStarLibVlcPlayerScreen(media = m, theme = currentTheme, onBack = { selectedMedia = null })
                } else {
                    NetStarExoPlayerScreen(media = m, theme = currentTheme, onBack = { selectedMedia = null })
                }
            } else {
                NetStarHomeScreen(
                    theme = currentTheme,
                    systemLanguage = systemLanguage,
                    filterLanguage = filterLanguage,
                    activeBridgeLabel = activeBridge?.name ?: "Select",
                    useDoh = useDoh,
                    onToggleDoh = { useDoh = !useDoh },
                    onOpenVpn = { openVpnShortcut(context) },
                    onRefresh = {
                        refreshTrigger++
                        Toast.makeText(context, "Refreshing...", Toast.LENGTH_SHORT).show()
                    },
                    onOpenBridgePicker = { showBridgePicker = true },
                    onOpenSettings = { showSettings = true },
                    catalogNames = bridgeCatalogs,
                    allOriginalItems = customLiveChannels + bridgeItems,
                    favoriteTitles = favoriteTitles,
                    onToggleFavorite = { title ->
                        val updated = if (favoriteTitles.contains(title)) favoriteTitles - title else favoriteTitles + title
                        favoriteTitles = updated
                        prefs.edit().putStringSet("favorites", updated).apply()
                    },
                    isLoading = isLoading,
                    onPlay = { item ->
                        if (item.streamUrl.isNotBlank()) {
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
                                        if (playerMode == "EXTERNAL") {
                                            openInExternalPlayer(context, streams.first().url, item.title)
                                        } else {
                                            selectedMedia = item.copy(streamUrl = streams.first().url, sources = streams)
                                        }
                                    } else {
                                        Toast.makeText(context, "Stream link kidaikkala.", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        }
                    }
                )
            }

            // Bridge Picker
            if (showBridgePicker) {
                AlertDialog(
                    onDismissRequest = { showBridgePicker = false },
                    containerColor = currentTheme.card,
                    title = { Text("Select Bridge", color = Color.White, fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            // Option to show All saved bridges combined
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (activeBridgeName.isBlank()) currentTheme.accent.copy(alpha = 0.2f) else Color.Transparent)
                                    .clickable {
                                        activeBridgeName = ""
                                        prefs.edit().remove("active_bridge_v3").apply()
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

                            if (savedBridges.isEmpty()) {
                                Text("Bridge illa. Settings-la add pannunga.", color = Color.Gray, fontSize = 13.sp)
                            } else {
                                savedBridges.forEach { b ->
                                    val isSelected = b.name == activeBridgeName
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isSelected) currentTheme.accent.copy(alpha = 0.2f) else Color.Transparent)
                                            .clickable {
                                                activeBridgeName = b.name
                                                prefs.edit().putString("active_bridge_v3", b.name).apply()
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

            // Organized Settings Dialog with Folders
            if (showSettings) {
                var expandedFolder by remember { mutableStateOf("Themes") }
                var inputM3u by remember { mutableStateOf(savedPlaylistUrl) }
                var newBridgeName by remember { mutableStateOf("") }
                var newBridgeUrl by remember { mutableStateOf("") }

                AlertDialog(
                    onDismissRequest = { showSettings = false },
                    containerColor = currentTheme.card,
                    title = { Text(tLabel(systemLanguage, "Settings"), color = Color.White, fontWeight = FontWeight.Bold) },
                    text = {
                        Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SettingsFolderHeader("1. Themes (10 Colors)", expandedFolder == "Themes", currentTheme.accent) {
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
                                                    .background(t.accent)
                                                    .border(
                                                        width = if (t == currentTheme) 3.dp else 1.dp,
                                                        color = Color.White,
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

                            SettingsFolderHeader("2. System Language", expandedFolder == "SysLang", currentTheme.accent) {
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

                            SettingsFolderHeader("3. Filter Language", expandedFolder == "FilterLang", currentTheme.accent) {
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

                            SettingsFolderHeader("4. Player Engine", expandedFolder == "Player", currentTheme.accent) {
                                expandedFolder = if (expandedFolder == "Player") "" else "Player"
                            }
                            if (expandedFolder == "Player") {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf(
                                        "AUTO" to "In-App (Live: Exo, Movies: LibVLC)",
                                        "LIBVLC" to "LibVLC Player Only",
                                        "EXTERNAL" to "External Player (Phone / TV)"
                                    ).forEach { (code, label) ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (playerMode == code) currentTheme.accent.copy(alpha = 0.2f) else currentTheme.bg)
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

                            SettingsFolderHeader("5. Bridges & Live TV Playlist", expandedFolder == "Sources", currentTheme.accent) {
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
                                            prefs.edit().putStringSet("bridges_v3", updated.map { "${it.name}\vert{}\vert{}${it.url}" }.toSet()).apply()
                                            newBridgeName = ""
                                            newBridgeUrl = ""
                                            Toast.makeText(context, "Bridge added!", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    
