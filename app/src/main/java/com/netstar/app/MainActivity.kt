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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.dnsoverhttps.DnsOverHttps
import org.json.JSONObject
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import java.net.InetAddress

enum class AppTheme(val label: String, val accent: Color, val bg: Color, val card: Color) {
    PINK_NEON("Neon Pink", Color(0xFFFF2E7A), Color(0xFF0A060A), Color(0xFF1A101A)),
    OCEAN_BLUE("Ocean Blue", Color(0xFF38BDF8), Color(0xFF0B0F19), Color(0xFF1E293B)),
    EMERALD("Emerald", Color(0xFF10B981), Color(0xFF07110E), Color(0xFF112620)),
    PURPLE("Royal Purple", Color(0xFFA855F7), Color(0xFF0D0814), Color(0xFF1F142E))
}

data class StreamSource(
    val name: String,
    val url: String
)

data class MediaContent(
    val title: String,
    val category: String, // "Live TV", "Movies", "Downloads"
    val language: String,
    val info: String,
    val streamUrl: String,
    val sources: List<StreamSource> = emptyList(),
    val bridgeId: String? = null,
    val bridgeType: String? = null
)

data class ExtensionSource(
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

suspend fun fetchBridgeCatalog(rawBaseUrl: String, useDoh: Boolean): List<MediaContent> {
    return withContext(Dispatchers.IO) {
        try {
            val cleanBase = cleanBridgeBaseUrl(rawBaseUrl)
            val client = createOkHttpClient(useDoh)
            val manifestReq = Request.Builder()
                .url("$cleanBase/manifest.json")
                .header("User-Agent", "Mozilla/5.0")
                .build()
            val manifestRes = client.newCall(manifestReq).execute()
            val manifestJson = JSONObject(manifestRes.body?.string() ?: return@withContext emptyList())

            val catalogs = manifestJson.optJSONArray("catalogs") ?: return@withContext emptyList()
            val results = mutableListOf<MediaContent>()

            val maxCatalogs = minOf(catalogs.length(), 4)
            for (i in 0 until maxCatalogs) {
                val cat = catalogs.getJSONObject(i)
                val type = cat.optString("type", "movie")
                val id = cat.optString("id", "")
                if (id.isBlank()) continue

                val catUrl = "$cleanBase/catalog/$type/$id.json"
                val catReq = Request.Builder()
                    .url(catUrl)
                    .header("User-Agent", "Mozilla/5.0")
                    .build()
                val catRes = client.newCall(catReq).execute()
                val catBody = catRes.body?.string() ?: continue
                val metas = JSONObject(catBody).optJSONArray("metas") ?: continue

                val limit = minOf(metas.length(), 25)
                for (j in 0 until limit) {
                    val m = metas.getJSONObject(j)
                    val title = m.optString("name", "Untitled")
                    val itemId = m.optString("id", "")
                    if (itemId.isBlank()) continue

                    val category = if (type.equals("tv", true) || type.equals("channel", true)) "Live TV" else "Movies"
                    results.add(
                        MediaContent(
                            title = title,
                            category = category,
                            language = "All",
                            info = "Bridge • ${type.uppercase()}",
                            streamUrl = "",
                            bridgeId = itemId,
                            bridgeType = type
                        )
                    )
                }
            }
            results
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
                    list.add(StreamSource(name = label, url = direct))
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

            for (rawLine in lines) {
                val line = rawLine.trim()
                if (line.startsWith("#EXTINF:")) {
                    val commaIndex = line.lastIndexOf(',')
                    if (commaIndex != -1 && commaIndex < line.length - 1) {
                        currentTitle = line.substring(commaIndex + 1).trim()
                    }
                    val groupMatch = Regex("""group-title="([^"]*)"""").find(line)
                    currentGroup = groupMatch?.groupValues?.getOrNull(1)?.ifBlank { "Live TV" } ?: "Live TV"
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
                            language = lang,
                            info = "LIVE • $currentGroup",
                            streamUrl = line,
                            sources = listOf(StreamSource("Default Live", line))
                        )
                    )
                    currentTitle = "Live Channel"
                    currentGroup = "Live TV"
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

    // Default CNC Bridge updated to user's profile manifest URL (old .org removed)
    val defaultExtensions = remember {
        listOf(
            ExtensionSource("CNC Bridge", "https://cncverse.dpdns.org/u/p_uyxzqv47ueyzgp/manifest.json")
        )
    }
    var customExtensions by remember {
        val saved = prefs.getStringSet("extensions", emptySet()) ?: emptySet()
        mutableStateOf(
            saved.mapNotNull {
                val parts = it.split("||")
                if (parts.size == 2) ExtensionSource(parts[0], parts[1]) else null
            }
        )
    }
    val allExtensions = defaultExtensions + customExtensions
    var activeExtensionName by remember { mutableStateOf(prefs.getString("active_ext", "CNC Bridge") ?: "CNC Bridge") }
    val activeExtension = allExtensions.find { it.name == activeExtensionName } ?: allExtensions.first()

    var selectedMedia by remember { mutableStateOf<MediaContent?>(null) }
    var useDoh by remember { mutableStateOf(false) } // Default OFF for Indian servers
    var showSettings by remember { mutableStateOf(false) }
    var showExtPicker by remember { mutableStateOf(false) }
    var savedPlaylistUrl by remember { mutableStateOf(prefs.getString("m3u_url", "") ?: "") }
    var customLiveChannels by remember { mutableStateOf<List<MediaContent>>(emptyList()) }
    var bridgeCatalog by remember { mutableStateOf<List<MediaContent>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(activeExtension.url, savedPlaylistUrl, useDoh) {
        isLoading = true
        if (savedPlaylistUrl.isNotBlank()) {
            customLiveChannels = fetchM3uChannels(savedPlaylistUrl, useDoh)
        }
        bridgeCatalog = fetchBridgeCatalog(activeExtension.url, useDoh)
        isLoading = false
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = currentTheme.accent, background = currentTheme.bg, surface = currentTheme.card)) {
        Surface(modifier = Modifier.fillMaxSize(), color = currentTheme.bg) {
            if (selectedMedia != null) {
                BackHandler { selectedMedia = null }
                NetStarLibVlcPlayerScreen(
                    media = selectedMedia!!,
                    theme = currentTheme,
                    onBack = { selectedMedia = null }
                )
            } else {
                NetStarHomeScreen(
                    theme = currentTheme,
                    selectedLanguage = selectedLanguage,
                    activeExtensionName = activeExtensionName,
                    useDoh = useDoh,
                    onToggleDoh = { useDoh = !useDoh },
                    onOpenExtPicker = { showExtPicker = true },
                    onOpenSettings = { showSettings = true },
                    allOriginalItems = customLiveChannels + bridgeCatalog,
                    isLoading = isLoading,
                    onPlay = { item ->
                        if (item.streamUrl.isNotBlank()) {
                            selectedMedia = item
                        } else if (item.bridgeId != null && item.bridgeType != null) {
                            Toast.makeText(context, "Fetching sources...", Toast.LENGTH_SHORT).show()
                            scope.launch {
                                val streams = fetchBridgeStreams(activeExtension.url, item.bridgeType, item.bridgeId, useDoh)
                                if (streams.isNotEmpty()) {
                                    selectedMedia = item.copy(
                                        streamUrl = streams.first().url,
                                        sources = streams
                                    )
                                } else {
                                    Toast.makeText(context, "Stream link kidaikkala. DoH ON panni try pannunga.", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }
                )
            }

            if (showExtPicker) {
                AlertDialog(
                    onDismissRequest = { showExtPicker = false },
                    containerColor = currentTheme.card,
                    title = { Text("Select Extension / Bridge", color = Color.White, fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            allExtensions.forEach { ext ->
                                val isSelected = ext.name == activeExtensionName
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isSelected) currentTheme.accent.copy(alpha = 0.2f) else Color.Transparent)
                                        .clickable {
                                            activeExtensionName = ext.name
                                            prefs.edit().putString("active_ext", ext.name).apply()
                                            showExtPicker = false
                                            Toast.makeText(context, "Active: ${ext.name}", Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(ext.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                                        Text(ext.url, color = Color.Gray, fontSize = 11.sp, maxLines = 1)
                                    }
                                    if (isSelected) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = currentTheme.accent)
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showExtPicker = false }) {
                            Text("Close", color = currentTheme.accent)
                        }
                    }
                )
            }

            if (showSettings) {
                var inputM3u by remember { mutableStateOf(savedPlaylistUrl) }
                var newExtName by remember { mutableStateOf("") }
                var newExtUrl by remember { mutableStateOf("") }

                AlertDialog(
                    onDismissRequest = { showSettings = false },
                    containerColor = currentTheme.card,
                    title = { Text("Settings", color = Color.White, fontWeight = FontWeight.Bold) },
                    text = {
                        Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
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

                            Text("Extensions & Bridge", color = currentTheme.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            OutlinedTextField(
                                value = newExtName,
                                onValueChange = { newExtName = it },
                                placeholder = { Text("Bridge Name", fontSize = 12.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = newExtUrl,
                                onValueChange = { newExtUrl = it },
                                placeholder = { Text("https://.../manifest.json", fontSize = 12.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    if (newExtName.isNotBlank() && newExtUrl.isNotBlank()) {
                                        val updated = customExtensions + ExtensionSource(newExtName.trim(), newExtUrl.trim())
                                        customExtensions = updated
                                        prefs.edit().putStringSet(
                                            "extensions",
                                            updated.map { "${it.name}\vert{}\vert{}${it.url}" }.toSet()
                                        ).apply()
                                        newExtName = ""
                                        newExtUrl = ""
                                        Toast.makeText(context, "Bridge added!", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = currentTheme.accent)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add Bridge")
                            }

                            // List & Delete added custom bridges/extensions
                            if (customExtensions.isNotEmpty()) {
                                Text("Added Bridges", color = Color.LightGray, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                customExtensions.forEach { ext ->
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
                                            Text(ext.url, color = Color.Gray, fontSize = 10.sp, maxLines = 1)
                                        }
                                        IconButton(
                                            onClick = {
                                                val updated = customExtensions.filterNot { it.name == ext.name && it.url == ext.url }
                                                customExtensions = updated
                                                prefs.edit().putStringSet(
                                                    "extensions",
                                                    updated.map { "${it.name}\vert{}\vert{}${it.url}" }.toSet()
                                                ).apply()
                                                if (activeExtensionName == ext.name) {
                                                    activeExtensionName = "CNC Bridge"
                                                    prefs.edit().putString("active_ext", "CNC Bridge").apply()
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
    activeExtensionName: String,
    useDoh: Boolean,
    onToggleDoh: () -> Unit,
    onOpenExtPicker: () -> Unit,
    onOpenSettings: () -> Unit,
    allOriginalItems: List<MediaContent>,
    isLoading: Boolean,
    onPlay: (MediaContent) -> Unit
) {
    val context = LocalContext.current
    val tabs = listOf("Live TV", "Movies", "Downloads")
    var selectedTab by remember { mutableStateOf("Live TV") }
    var searchQuery by remember { mutableStateOf("") }
    var downloadedList by remember { mutableStateOf<List<MediaContent>>(emptyList()) }

    LaunchedEffect(selectedTab) {
        if (selectedTab == "Downloads") {
            downloadedList = getDownloadedVideos(context)
        }
    }

    val baseList = if (selectedTab == "Downloads" && searchQuery.isBlank()) downloadedList else allOriginalItems
    val filteredList = baseList.filter { item ->
        val matchesTab = if (searchQuery.isNotBlank()) true else item.category == selectedTab
        val matchesSearch
