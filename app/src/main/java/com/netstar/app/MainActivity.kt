package com.netstar.app

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Environment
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.dnsoverhttps.DnsOverHttps
import org.json.JSONObject
import java.net.InetAddress

enum class AppTheme(val label: String, val accent: Color, val bg: Color, val card: Color) {
    PINK_NEON("Neon Pink", Color(0xFFFF2E7A), Color(0xFF0A060A), Color(0xFF1A101A)),
    OCEAN_BLUE("Ocean Blue", Color(0xFF38BDF8), Color(0xFF0B0F19), Color(0xFF1E293B)),
    EMERALD("Emerald", Color(0xFF10B981), Color(0xFF07110E), Color(0xFF112620)),
    PURPLE("Royal Purple", Color(0xFFA855F7), Color(0xFF0D0814), Color(0xFF1F142E))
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
    val bridgeType: String? = null
)

data class ExtensionSource(
    val name: String,
    val url: String,
    val type: String // "Stremio Bridge" or "CloudStream"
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
                    results.add(
                        MediaContent(
                            title = title,
                            category = category,
                            catalogName = catName,
                            language = "All",
                            info = catName,
                            iconUrl = poster,
                            streamUrl = "",
                            bridgeId = itemId,
                            bridgeType = type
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
                        currentTitle.contains("hindi", true) || currentGroup.contains("hindi", true) -> "Hindi"
                        else -> "English"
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
fun NetStarApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("netstar_prefs", Context.MODE_PRIVATE) }

    var currentThemeName by remember { mutableStateOf(prefs.getString("theme", AppTheme.PINK_NEON.name) ?: AppTheme.PINK_NEON.name) }
    val currentTheme = AppTheme.values().find { it.name == currentThemeName } ?: AppTheme.PINK_NEON
    var selectedLanguage by remember { mutableStateOf(prefs.getString("language", "All") ?: "All") }

    // NO default CNC Bridge — user adds & selects their own Stremio Bridge or CloudStream extension
    var savedExtensions by remember {
        val saved = prefs.getStringSet("extensions_v2", emptySet()) ?: emptySet()
        mutableStateOf(
            saved.mapNotNull {
                val parts = it.split("||")
                if (parts.size == 3) ExtensionSource(parts[0], parts[1], parts[2]) else null
            }
        )
    }
    var activeExtensionName by remember { mutableStateOf(prefs.getString("active_ext_v2", "") ?: "") }
    val activeExtension = savedExtensions.find { it.name == activeExtensionName }

    var selectedMedia by remember { mutableStateOf<MediaContent?>(null) }
    var useDoh by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showExtPicker by remember { mutableStateOf(false) }
    var savedPlaylistUrl by remember { mutableStateOf(prefs.getString("m3u_url", "") ?: "") }
    var customLiveChannels by remember { mutableStateOf<List<MediaContent>>(emptyList()) }
    var bridgeCatalogs by remember { mutableStateOf<List<String>>(emptyList()) }
    var bridgeItems by remember { mutableStateOf<List<MediaContent>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(activeExtension?.url, savedPlaylistUrl, useDoh) {
        isLoading = true
        customLiveChannels = if (savedPlaylistUrl.isNotBlank()) {
            fetchM3uChannels(savedPlaylistUrl, useDoh)
        } else {
            emptyList()
        }
        if (activeExtension != null && activeExtension.type == "Stremio Bridge") {
            val (cats, items) = fetchBridgeCatalog(activeExtension.url, useDoh)
            bridgeCatalogs = cats
            bridgeItems = items
        } else {
            bridgeCatalogs = emptyList()
            bridgeItems = emptyList()
        }
        isLoading = false
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = currentTheme.accent, background = currentTheme.bg, surface = currentTheme.card)) {
        Surface(modifier = Modifier.fillMaxSize(), color = currentTheme.bg) {
            if (selectedMedia != null) {
                BackHandler { selectedMedia = null }
                NetStarExoPlayerScreen(
                    media = selectedMedia!!,
                    theme = currentTheme,
                    onBack = { selectedMedia = null }
                )
            } else {
                NetStarHomeScreen(
                    theme = currentTheme,
                    selectedLanguage = selectedLanguage,
                    activeExtensionLabel = activeExtension?.name ?: "Select",
                    useDoh = useDoh,
                    onToggleDoh = { useDoh = !useDoh },
                    onOpenExtPicker = { showExtPicker = true },
                    onOpenSettings = { showSettings = true },
                    catalogNames = bridgeCatalogs,
                    allOriginalItems = customLiveChannels + bridgeItems,
                    isLoading = isLoading,
                    onPlay = { item ->
                        if (item.streamUrl.isNotBlank()) {
                            selectedMedia = item
                        } else if (activeExtension != null && item.bridgeId != null && item.bridgeType != null) {
                            Toast.makeText(context, "Fetching sources...", Toast.LENGTH_SHORT).show()
                            scope.launch {
                                val streams = fetchBridgeStreams(activeExtension.url, item.bridgeType, item.bridgeId, useDoh)
                                if (streams.isNotEmpty()) {
                                    selectedMedia = item.copy(
                                        streamUrl = streams.first().url,
                                        sources = streams
                                    )
                                } else {
                                    Toast.makeText(context, "Stream link kidaikkala.", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }
                )
            }

            // Extension / Bridge Picker Dialog ("Select")
            if (showExtPicker) {
                AlertDialog(
                    onDismissRequest = { showExtPicker = false },
                    containerColor = currentTheme.card,
                    title = { Text("Select Source", color = Color.White, fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (savedExtensions.isEmpty()) {
                                Text("Endha Bridge / Extension-um add pannala. Settings-la Add pannunga.", color = Color.Gray, fontSize = 13.sp)
                            } else {
                                savedExtensions.forEach { ext ->
                                    val isSelected = ext.name == activeExtensionName
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isSelected) currentTheme.accent.copy(alpha = 0.2f) else Color.Transparent)
                                            .clickable {
                                                activeExtensionName = ext.name
                                                prefs.edit().putString("active_ext_v2", ext.name).apply()
                                                showExtPicker = false
                                                Toast.makeText(context, "Active: ${ext.name}", Toast.LENGTH_SHORT).show()
                                            }
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(ext.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                            Text("${ext.type} • ${ext.url}", color = Color.Gray, fontSize = 10.sp, maxLines = 1)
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
                        TextButton(onClick = { showExtPicker = false; showSettings = true }) {
                            Text("Add / Manage", color = currentTheme.accent)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showExtPicker = false }) {
                            Text("Close", color = Color.LightGray)
                        }
                    }
                )
            }

            if (showSettings) {
                var inputM3u by remember { mutableStateOf(savedPlaylistUrl) }
                var newExtName by remember { mutableStateOf("") }
                var newExtUrl by remember { mutableStateOf("") }
                var newExtType by remember { mutableStateOf("Stremio Bridge") }

                AlertDialog(
                    onDismissRequest = { showSettings = false },
                    containerColor = currentTheme.card,
                    title = { Text("Settings", color = Color.White, fontWeight = FontWeight.Bold) },
                    text = {
                        Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("Color Theme", color = currentTheme.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AppTheme.values().forEach { t ->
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
                                }
                            }

                            Text("Language Filter", color = currentTheme.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("All", "Tamil", "Malayalam", "Hindi", "English").forEach { lang ->
                                    FilterChip(
                                        selected = selectedLanguage == lang,
                                        onClick = {
                                            selectedLanguage = lang
                                            prefs.edit().putString("language", lang).apply()
                                        },
                                        label = { Text(lang, fontSize = 12.sp) }
                                    )
                                }
                            }

                            Divider(color = Color.White.copy(alpha = 0.1f))

                            Text("Add Bridge / CloudStream Extension", color = currentTheme.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = newExtType == "Stremio Bridge",
                                    onClick = { newExtType = "Stremio Bridge" },
                                    label = { Text("Stremio Bridge", fontSize = 11.sp) }
                                )
                                FilterChip(
                                    selected = newExtType == "CloudStream",
                                    onClick = { newExtType = "CloudStream" },
                                    label = { Text("CloudStream", fontSize = 11.sp) }
                                )
                            }
                            OutlinedTextField(
                                value = newExtName,
                                onValueChange = { newExtName = it },
                                placeholder = { Text("Name (e.g., CNC Main)", fontSize = 12.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = newExtUrl,
                                onValueChange = { newExtUrl = it },
                                placeholder = { Text(if (newExtType == "Stremio Bridge") "https://.../manifest.json" else "https://.../repo.json", fontSize = 12.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    if (newExtName.isNotBlank() && newExtUrl.isNotBlank()) {
                                        val ext = ExtensionSource(newExtName.trim(), newExtUrl.trim(), newExtType)
                                        val updated = savedExtensions + ext
                                        savedExtensions = updated
                                        prefs.edit().putStringSet(
                                            "extensions_v2",
                                            updated.map { "${it.name}||${it.url}||${it.type}" }.toSet()
                                        ).apply()
                                        if (activeExtensionName.isBlank()) {
                                            activeExtensionName = ext.name
                                            prefs.edit().putString("active_ext_v2", ext.name).apply()
                                        }
                                        newExtName = ""
                                        newExtUrl = ""
                                        Toast.makeText(context, "${ext.type} added!", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = currentTheme.accent)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add Source")
                            }

                            if (savedExtensions.isNotEmpty()) {
                                Text("Saved Sources", color = Color.LightGray, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                savedExtensions.forEach { ext ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(currentTheme.bg)
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(ext.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            Text("${ext.type} • ${ext.url}", color = Color.Gray, fontSize = 10.sp, maxLines = 1)
                                        }
                                        IconButton(
                                            onClick = {
                                                val updated = savedExtensions.filterNot { it.name == ext.name && it.url == ext.url }
                                                savedExtensions = updated
                                                prefs.edit().putStringSet(
                                                    "extensions_v2",
                                                    updated.map { "${it.name}||${it.url}||${it.type}" }.toSet()
                                                ).apply()
                                                if (activeExtensionName == ext.name) {
                                                    activeExtensionName = ""
                                                    prefs.edit().remove("active_ext_v2").apply()
                                                }
                                                Toast.makeText(context, "Deleted: ${ext.name}", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFFF4D6D), modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }

                            Divider(color = Color.White.copy(alpha = 0.1f))

                            Text("Live TV Playlist (.m3u)", color = currentTheme.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            OutlinedTextField(
                                value = inputM3u,
                                onValueChange = { inputM3u = it },
                                placeholder = { Text("https://example.com/playlist.m3u", fontSize = 12.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        val trimmed = inputM3u.trim()
                                        if (trimmed.isNotBlank()) {
                                            prefs.edit().putString("m3u_url", trimmed).apply()
                                            savedPlaylistUrl = trimmed
                                            showSettings = false
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = currentTheme.accent)
                                ) {
                                    Text("Load M3U")
                                }
                                if (savedPlaylistUrl.isNotBlank()) {
                                    OutlinedButton(onClick = {
                                        prefs.edit().remove("m3u_url").apply()
                                        savedPlaylistUrl = ""
                                        inputM3u = ""
                                        customLiveChannels = emptyList()
                                    }) {
                                        Text("Clear", color = Color.Red)
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showSettings = false }) {
                            Text("Done", color = currentTheme.accent)
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun NetStarHomeScreen(
    theme: AppTheme,
    selectedLanguage: String,
    activeExtensionLabel: String,
    useDoh: Boolean,
    onToggleDoh: () -> Unit,
    onOpenExtPicker: () -> Unit,
    onOpenSettings: () -> Unit,
    catalogNames: List<String>,
    allOriginalItems: List<MediaContent>,
    isLoading: Boolean,
    onPlay: (MediaContent) -> Unit
) {
    val context = LocalContext.current
    val tabs = listOf("Live TV", "Movies", "Downloads")
    var selectedTab by remember { mutableStateOf("Live TV") }
    var selectedCatalog by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }
    var downloadedList by remember { mutableStateOf<List<MediaContent>>(emptyList()) }

    LaunchedEffect(selectedTab) {
        selectedCatalog = "All"
        if (selectedTab == "Downloads") {
            downloadedList = getDownloadedVideos(context)
        }
    }

    val baseList = if (selectedTab == "Downloads" && searchQuery.isBlank()) downloadedList else allOriginalItems
    val filteredList = baseList.filter { item ->
        val matchesTab = if (searchQuery.isNotBlank()) true else item.category == selectedTab
        val matchesCatalog = selectedCatalog == "All" || item.catalogName == selectedCatalog
        val matchesSearch = searchQuery.isBlank() || item.title.contains(searchQuery, ignoreCase = true)
        val matchesLang = selectedTab == "Downloads" || selectedLanguage == "All" || item.language == "All" || item.language == selectedLanguage
        matchesTab && matchesCatalog && matchesSearch && matchesLang
    }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Image(
                painter = painterResource(id = R.drawable.netstar_logo),
                contentDescription = "Net Star Logo",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, theme.accent.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = {
                        onToggleDoh()
                        Toast.makeText(context, if (!useDoh) "DoH ON" else "DoH OFF", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = if (useDoh) Color(0xFF059669) else theme.card),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(Icons.Default.Shield, contentDescription = "DoH", tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(if (useDoh) "ON" else "OFF", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = onOpenExtPicker,
                    colors = ButtonDefaults.buttonColors(containerColor = theme.card),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(34.dp).border(1.dp, theme.accent.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                ) {
                    Icon(Icons.Default.Extension, contentDescription = "Select", tint = theme.accent, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(activeExtensionLabel.take(10), color = Color.White, fontSize = 11.sp, maxLines = 1)
                }

                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(theme.card)
                ) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings", tint = theme.accent, modifier = Modifier.size(18.dp))
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search Live TV, Movies...", fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search", tint = theme.accent) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = theme.accent,
                unfocusedBorderColor = Color.White.copy(alpha = 0.15f)
            )
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tabs.forEach { tab ->
                var isFocused by remember { mutableStateOf(false) }
                val isSelected = selectedTab == tab && searchQuery.isBlank()
                Button(
                    onClick = {
                        selectedTab = tab
                        searchQuery = ""
                    },
                    modifier = Modifier
                        .onFocusChanged { isFocused = it.isFocused }
                        .border(
                            width = if (isFocused) 2.dp else 0.dp,
                            color = if (isFocused) Color.White else Color.Transparent,
                            shape = RoundedCornerShape(10.dp)
                        ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (isSelected) theme.accent else theme.card)
                ) {
                    Text(text = tab, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Catalogs Filter Bar
        if (catalogNames.isNotEmpty() && selectedTab != "Downloads") {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                (listOf("All") + catalogNames).forEach { cat ->
                    FilterChip(
                        selected = selectedCatalog == cat,
                        onClick = { selectedCatalog = cat },
                        label = { Text(cat, fontSize = 11.sp, maxLines = 1) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (isLoading && selectedTab != "Downloads") {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = theme.accent)
            }
        } else if (filteredList.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (activeExtensionLabel == "Select" && selectedTab != "Downloads") {
                        "Top bar-la 'Select' click panni Bridge / Extension add pannunga."
                    } else if (selectedTab == "Downloads") {
                        "Innum endha video-vum download pannala."
                    } else {
                        "No items found."
                    },
                    color = Color.Gray,
                    fontSize = 13.sp
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filteredList) { item ->
                    MediaCard(
                        item = item,
                        theme = theme,
                        onClick = { onPlay(item) },
                        onDownload = { downloadVideo(context, item) }
                    )
                }
            }
        }
    }
}

@Composable
fun MediaCard(item: MediaContent, theme: AppTheme, onClick: () -> Unit, onDownload: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(theme.card)
            .border(
                width = if (isFocused) 2.5.dp else 1.dp,
                color = if (isFocused) theme.accent else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(12.dp)
            )
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .clickable { onClick() }
            .padding(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(theme.bg),
            contentAlignment = Alignment.Center
        ) {
            if (!item.iconUrl.isNullOrBlank()) {
                AsyncImage(
                    model = item.iconUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = theme.accent, modifier = Modifier.size(36.dp))
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = item.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                Text(text = item.info, color = Color(0xFF94A3B8), fontSize = 10.sp, maxLines = 1)
            }
            if (item.category == "Movies" && item.streamUrl.isNotBlank()) {
                IconButton(onClick = onDownload, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Download, contentDescription = "Download", tint = theme.accent, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
fun NetStarExoPlayerScreen(media: MediaContent, theme: AppTheme, onBack: () -> Unit) {
    val context = LocalContext.current
    val availableSources = remember(media) {
        if (media.sources.isNotEmpty()) media.sources else listOf(StreamSource("Default", media.streamUrl))
    }
    var currentSourceUrl by remember(media) { mutableStateOf(media.streamUrl) }
    val activeSource = availableSources.find { it.url == currentSourceUrl } ?: availableSources.first()

    var resizeMode by remember { mutableStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSourcesDialog by remember { mutableStateOf(false) }
    var audioTracks by remember { mutableStateOf<List<Pair<String, TrackSelectionOverride>>>(emptyList()) }
    var qualityTracks by remember { mutableStateOf<List<Pair<String, TrackSelectionOverride?>>>(emptyList()) }
    var statusText by remember { mutableStateOf("Connecting...") }

    val exoPlayer = remember(currentSourceUrl) {
        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(15000)
            .setUserAgent(activeSource.headers["User-Agent"] ?: "Mozilla/5.0")
            .apply {
                if (activeSource.headers.isNotEmpty()) {
                    setDefaultRequestProperties(activeSource.headers)
                }
            }

        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(8))

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15000, 50000, 2500, 5000)
            .build()

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(currentSourceUrl))
                prepare()
                playWhenReady = true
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
                if (playbackState == Player.STATE_ENDED && media.category == "Live TV") {
                    exoPlayer.seekToDefaultPosition()
                    exoPlayer.prepare()
                    exoPlayer.play()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                statusText = "Stream error (${error.errorCodeName}). Tap Sources or retry."
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx -> PlayerView(ctx).apply { player = exoPlayer; useController = true; this.resizeMode = resizeMode } },
            update = { view -> view.resizeMode = resizeMode },
            modifier = Modifier.fillMaxSize()
        )

        if (statusText.isNotEmpty()) {
            Text(
                text = statusText,
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        // Top Bar Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.65f))
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(text = media.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(modifier = Modifier.width(6.dp))

            Button(
                onClick = { showSourcesDialog = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = theme.card)
            ) { Text("Sources", color = Color.White, fontSize = 12.sp) }

            Button(
                onClick = {
                    val list = mutableListOf<Pair<String, TrackSelectionOverride?>>()
                    list.add("Auto (Best)" to null)
                    for (group in exoPlayer.currentTracks.groups) {
                        if (group.type == C.TRACK_TYPE_VIDEO) {
                            for (i in 0 until group.length) {
                                val h = group.getTrackFormat(i).height
                                val label = when {
                                    h >= 2160 -> "4K (${h}p)"
                                    h >= 1080 -> "Full HD (${h}p)"
                                    h >= 720 -> "HD (${h}p)"
                                    h > 0 -> "${h}p"
                                    else -> "Track ${i + 1}"
                                }
                                list.add(label to TrackSelectionOverride(group.mediaTrackGroup, i))
                            }
                        }
                    }
                    qualityTracks = list.distinctBy { it.first }
                    showQualityDialog = true
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = theme.card)
            ) { Text("Quality", color = Color.White, fontSize = 12.sp) }

            Button(
                onClick = {
                    resizeMode = when (resizeMode) {
                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                    val modeName = when (resizeMode) {
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom (Full Screen)"
                        AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Stretch Fit"
                        else -> "Normal Fit"
                    }
                    Toast.makeText(context, modeName, Toast.LENGTH_SHORT).show()
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = theme.card)
            ) { Text("Fit/Zoom", color = Color.White, fontSize = 12.sp) }

            Button(
                onClick = {
                    val list = mutableListOf<Pair<String, TrackSelectionOverride>>()
                    for (group in exoPlayer.currentTracks.groups) {
                        if (group.type == C.TRACK_TYPE_AUDIO) {
                            for (i in 0 until group.length) {
                                val f = group.getTrackFormat(i)
                                val label = f.label ?: f.language ?: "Audio ${list.size + 1}"
                                list.add(label to TrackSelectionOverride(group.mediaTrackGroup, i))
                            }
                        }
                    }
                    audioTracks = list
                    showAudioDialog = true
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = theme.card)
            ) { Text("Audio", color = Color.White, fontSize = 12.sp) }
        }

        if (showSourcesDialog) {
            AlertDialog(
                onDismissRequest = { showSourcesDialog = false },
                containerColor = theme.card,
                title = { Text("Select Source", color = Color.White) },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        availableSources.forEach { src ->
                            val isCurrent = src.url == currentSourceUrl
                            TextButton(
                                onClick = {
                                    currentSourceUrl = src.url
                                    showSourcesDialog = false
                                    Toast.makeText(context, "Switched: ${src.name}", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (isCurrent) "✓ ${src.name}" else src.name,
                                    color = if (isCurrent) theme.accent else Color.White
                                )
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
                containerColor = theme.card,
                title = { Text("Video Quality", color = Color.White) },
                text = {
                    Column {
                        qualityTracks.forEach { (label, override) ->
                            TextButton(
                                onClick = {
                                    val b = exoPlayer.trackSelectionParameters.buildUpon()
                                    if (override == null) b.clearOverridesOfType(C.TRACK_TYPE_VIDEO) else b.setOverrideForType(override)
                                    exoPlayer.trackSelectionParameters = b.build()
                                    showQualityDialog = false
                                    Toast.makeText(context, "Quality: $label", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(label, color = theme.accent) }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showQualityDialog = false }) { Text("Close", color = theme.accent) } }
            )
        }

        if (showAudioDialog) {
            AlertDialog(
                onDismissRequest = { showAudioDialog = false },
                containerColor = theme.card,
                title = { Text("Select Audio Track", color = Color.White) },
                text = {
                    Column {
                        if (audioTracks.isEmpty()) {
                            Text("Oru audio track mattum dhaan irukku.", color = Color.Gray)
                        } else {
                            audioTracks.forEach { (label, override) ->
                                TextButton(
                                    onClick = {
                                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                            .buildUpon()
                                            .setOverrideForType(override)
                                            .build()
                                        showAudioDialog = false
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(label, color = theme.accent) }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showAudioDialog = false }) { Text("Close", color = theme.accent) } }
            )
        }
    }
}
