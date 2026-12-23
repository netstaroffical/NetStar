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
                                            updated.map { "${it.name}||${it.url}" }.toSet()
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
                                                    updated.map { "${it.name}||${it.url}" }.toSet()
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
        val matchesSearch = searchQuery.isBlank() || item.title.contains(searchQuery, ignoreCase = true)
        val matchesLang = selectedTab == "Downloads" || selectedLanguage == "All" || item.language == "All" || item.language == selectedLanguage
        matchesTab && matchesSearch && matchesLang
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
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(34.dp).border(1.dp, theme.accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                ) {
                    Icon(Icons.Default.Extension, contentDescription = "Ext", tint = theme.accent, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(activeExtensionName.take(10), color = Color.White, fontSize = 11.sp, maxLines = 1)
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

        Spacer(modifier = Modifier.height(14.dp))

        if (isLoading && selectedTab != "Downloads") {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = theme.accent)
            }
        } else if (filteredList.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = when (selectedTab) {
                        "Downloads" -> "Innum endha video-vum download pannala."
                        "Live TV" -> "Channels illa. Settings-la .m3u playlist add pannunga alladhu Bridge check pannunga."
                        else -> "Movies illa. Bridge link check pannunga / DoH ON panni paarunga."
                    },
                    color = Color.Gray,
                    fontSize = 13.sp
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 155.dp),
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
            .padding(10.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(78.dp).clip(RoundedCornerShape(8.dp)).background(theme.bg),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = theme.accent, modifier = Modifier.size(36.dp))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = item.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                Text(text = item.info, color = Color(0xFF94A3B8), fontSize = 10.sp, maxLines = 1)
            }
            if (item.category == "Movies" && item.streamUrl.isNotBlank()) {
                IconButton(onClick = onDownload, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Download, contentDescription = "Download", tint = theme.accent, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
fun NetStarLibVlcPlayerScreen(media: MediaContent, theme: AppTheme, onBack: () -> Unit) {
    val context = LocalContext.current
    val availableSources = remember(media) {
        if (media.sources.isNotEmpty()) media.sources else listOf(StreamSource("Default", media.streamUrl))
    }
    var currentSourceUrl by remember(media) { mutableStateOf(media.streamUrl) }
    var isPlaying by remember { mutableStateOf(true) }
    var useHwDecoder by remember { mutableStateOf(true) }
    var statusText by remember { mutableStateOf("Loading stream...") }
    var scaleMode by remember { mutableStateOf(MediaPlayer.ScaleType.SURFACE_BEST_FIT) }

    var showAudioDialog by remember { mutableStateOf(false) }
    var showSourcesDialog by remember { mutableStateOf(false) }
    var audioTracks by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }

    val libVlc = remember {
        LibVLC(
            context,
            arrayListOf(
                "--network-caching=2000",
                "--live-caching=2000",
                "--file-caching=1000",
                "--http-reconnect",
                "--http-user-agent=VLC/3.0.18",
                "--avcodec-fast"
            )
        )
    }

    val mediaPlayer = remember(libVlc) {
        MediaPlayer(libVlc)
    }

    LaunchedEffect(currentSourceUrl, useHwDecoder) {
        statusText = if (useHwDecoder) "Connecting (HW)..." else "Connecting (SW)..."
        val vlcMedia = Media(libVlc, Uri.parse(currentSourceUrl)).apply {
            setHWDecoderEnabled(useHwDecoder, false)
            addOption(":http-reconnect")
            addOption(":live-caching=2000")
            addOption(":network-caching=2000")
        }
        mediaPlayer.media = vlcMedia
        vlcMedia.release()
        mediaPlayer.videoScale = scaleMode
        mediaPlayer.play()
        isPlaying = true
    }

    DisposableEffect(mediaPlayer) {
        val listener = MediaPlayer.EventListener { event ->
            when (event.type) {
                MediaPlayer.Event.Playing -> statusText = ""
                MediaPlayer.Event.Buffering -> {
                    val pct = event.buffering.toInt()
                    statusText = if (pct < 100) "Buffering $pct%..." else ""
                }
                MediaPlayer.Event.EncounteredError -> statusText = "Stream error! Try SW mode or switch Source."
                MediaPlayer.Event.EndReached -> statusText = "Stream ended."
            }
        }
        mediaPlayer.setEventListener(listener)
        onDispose {
            mediaPlayer.setEventListener(null)
            mediaPlayer.stop()
            mediaPlayer.detachViews()
            mediaPlayer.release()
            libVlc.release()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                VLCVideoLayout(ctx).also { layout ->
                    mediaPlayer.attachViews(layout, null, false, false)
                    mediaPlayer.videoScale = scaleMode
                }
            },
            update = {
                mediaPlayer.videoScale = scaleMode
            },
            modifier = Modifier.fillMaxSize()
        )

        if (statusText.isNotEmpty()) {
            Text(
                text = statusText,
                color = Color.White,
                fontSize = 13.sp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        // Top Bar: Back + Title + Sources + HW/SW + Fit/Zoom + Audio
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
            Text(text = media.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(modifier = Modifier.width(6.dp))

            Button(
                onClick = { showSourcesDialog = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = theme.card)
            ) {
                Text("Sources", color = Color.White, fontSize = 12.sp)
            }

            Button(
                onClick = {
                    useHwDecoder = !useHwDecoder
                    Toast.makeText(context, if (useHwDecoder) "HW Decoding" else "SW Decoding", Toast.LENGTH_SHORT).show()
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = theme.card)
            ) {
                Text(if (useHwDecoder) "HW" else "SW", color = theme.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }

            Button(
                onClick = {
                    scaleMode = when (scaleMode) {
                        MediaPlayer.ScaleType.SURFACE_BEST_FIT -> MediaPlayer.ScaleType.SURFACE_FILL
                        MediaPlayer.ScaleType.SURFACE_FILL -> MediaPlayer.ScaleType.SURFACE_FIT_SCREEN
                        MediaPlayer.ScaleType.SURFACE_FIT_SCREEN -> MediaPlayer.ScaleType.SURFACE_16_9
                        else -> MediaPlayer.ScaleType.SURFACE_BEST_FIT
                    }
                    mediaPlayer.videoScale = scaleMode
                    val label = when (scaleMode) {
                        MediaPlayer.ScaleType.SURFACE_FILL -> "Zoom (Full Screen)"
                        MediaPlayer.ScaleType.SURFACE_FIT_SCREEN -> "Stretch Fit"
                        MediaPlayer.ScaleType.SURFACE_16_9 -> "16:9"
                        else -> "Best Fit"
                    }
                    Toast.makeText(context, label, Toast.LENGTH_SHORT).show()
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = theme.card)
            ) {
                Text("Fit/Zoom", color = Color.White, fontSize = 12.sp)
            }

            Button(
                onClick = {
                    val tracks = mediaPlayer.audioTracks?.mapNotNull { t ->
                        if (t.id >= 0) t.id to (t.name ?: "Audio ${t.id}") else null
                    } ?: emptyList()
                    audioTracks = tracks
                    showAudioDialog = true
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = theme.card)
            ) {
                Text("Audio", color = Color.White, fontSize = 12.sp)
            }
        }

        // Bottom Center Play/Pause Control
        IconButton(
            onClick = {
                if (mediaPlayer.isPlaying) {
                    mediaPlayer.pause()
                    isPlaying = false
                } else {
                    mediaPlayer.play()
                    isPlaying = true
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp)
                .size(56.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.6f))
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = "Play/Pause",
                tint = Color.White,
                modifier = Modifier.size(32.dp)
            )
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
                confirmButton = {
                    TextButton(onClick = { showSourcesDialog = false }) { Text("Close", color = theme.accent) }
                }
            )
        }

        if (showAudioDialog) {
            AlertDialog(
                onDismissRequest = { showAudioDialog = false },
                containerColor = theme.card,
                title = { Text("Select Audio Language", color = Color.White) },
                text = {
                    Column {
                        if (audioTracks.isEmpty()) {
                            Text("No extra audio tracks available.", color = Color.Gray)
                        } else {
                            audioTracks.forEach { (id, name) ->
                                TextButton(
                                    onClick = {
                                        mediaPlayer.audioTrack = id
                                        showAudioDialog = false
                                        Toast.makeText(context, "Audio: $name", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(name, color = theme.accent)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showAudioDialog = false }) { Text("Close", color = theme.accent) }
                }
            )
        }
    }
}
