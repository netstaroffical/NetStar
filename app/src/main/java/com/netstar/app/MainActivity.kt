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
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress

// App Color Themes
enum class AppTheme(val label: String, val accent: Color, val bg: Color, val card: Color) {
    PINK_NEON("Neon Pink", Color(0xFFFF2E7A), Color(0xFF0A060A), Color(0xFF1A101A)),
    OCEAN_BLUE("Ocean Blue", Color(0xFF38BDF8), Color(0xFF0B0F19), Color(0xFF1E293B)),
    EMERALD("Emerald", Color(0xFF10B981), Color(0xFF07110E), Color(0xFF112620)),
    PURPLE("Royal Purple", Color(0xFFA855F7), Color(0xFF0D0814), Color(0xFF1F142E))
}

data class MediaContent(
    val title: String,
    val category: String, // "Live TV", "Movies", "Downloads"
    val language: String, // "Tamil", "Malayalam", "Hindi", "English"
    val info: String,
    val streamUrl: String
)

data class ExtensionSource(
    val name: String,
    val url: String
)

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
                            streamUrl = line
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
            MediaContent(
                title = file.nameWithoutExtension.replace("_", " "),
                category = "Downloads",
                language = "All",
                info = "Offline • ${sizeMb} MB",
                streamUrl = Uri.fromFile(file).toString()
            )
        }
}

@Composable
fun NetStarApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("netstar_prefs", Context.MODE_PRIVATE) }

    // Theme & Language (Saved in SharedPreferences)
    var currentThemeName by remember { mutableStateOf(prefs.getString("theme", AppTheme.PINK_NEON.name) ?: AppTheme.PINK_NEON.name) }
    val currentTheme = AppTheme.values().find { it.name == currentThemeName } ?: AppTheme.PINK_NEON
    var selectedLanguage by remember { mutableStateOf(prefs.getString("language", "All") ?: "All") }

    // Extensions (Default CNC Verse + Bridge)
    val defaultExtensions = remember {
        listOf(
            ExtensionSource("CNC Verse", "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/refs/heads/builds/CNC.json"),
            ExtensionSource("CNC Bridge", "https://cncverse.dpdns.org")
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
    var activeExtensionName by remember { mutableStateOf(prefs.getString("active_ext", "CNC Verse") ?: "CNC Verse") }

    var selectedMedia by remember { mutableStateOf<MediaContent?>(null) }
    var useDoh by remember { mutableStateOf(false) } // Default OFF for Indian servers
    var showSettings by remember { mutableStateOf(false) }
    var showExtPicker by remember { mutableStateOf(false) }
    var savedPlaylistUrl by remember { mutableStateOf(prefs.getString("m3u_url", "") ?: "") }
    var customLiveChannels by remember { mutableStateOf<List<MediaContent>>(emptyList()) }
    var isLoadingPlaylist by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(savedPlaylistUrl) {
        if (savedPlaylistUrl.isNotBlank()) {
            isLoadingPlaylist = true
            customLiveChannels = fetchM3uChannels(savedPlaylistUrl, useDoh)
            isLoadingPlaylist = false
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = currentTheme.accent, background = currentTheme.bg, surface = currentTheme.card)) {
        Surface(modifier = Modifier.fillMaxSize(), color = currentTheme.bg) {
            if (selectedMedia != null) {
                BackHandler { selectedMedia = null }
                NetStarPlayerScreen(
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
                    customLiveChannels = customLiveChannels,
                    isLoadingPlaylist = isLoadingPlaylist,
                    onPlay = { selectedMedia = it }
                )
            }

            // Quick Extension Switcher Dialog (next to DoH)
            if (showExtPicker) {
                AlertDialog(
                    onDismissRequest = { showExtPicker = false },
                    containerColor = currentTheme.card,
                    title = { Text("Select Extension", color = Color.White, fontWeight = FontWeight.Bold) },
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

            // Full Settings Dialog (Themes, Languages, Live TV M3U, Extensions & Bridge)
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
                            // 1. Themes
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

                            // 2. Languages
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

                            // 3. Extensions & Bridge (CloudStream / Stremio style)
                            Text("Extensions & Bridge", color = currentTheme.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Default: CNC Verse & CNC Bridge pre-loaded", color = Color.Gray, fontSize = 11.sp)
                            OutlinedTextField(
                                value = newExtName,
                                onValueChange = { newExtName = it },
                                placeholder = { Text("Extension Name (e.g. My Addon)", fontSize = 12.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = newExtUrl,
                                onValueChange = { newExtUrl = it },
                                placeholder = { Text("Repo / Bridge URL", fontSize = 12.sp) },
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
                                        Toast.makeText(context, "Extension added!", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = currentTheme.accent)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add Extension")
                            }

                            Divider(color = Color.White.copy(alpha = 0.1f))

                            // 4. Live TV M3U Playlist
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
                                            scope.launch {
                                                isLoadingPlaylist = true
                                                val loaded = fetchM3uChannels(trimmed, useDoh)
                                                customLiveChannels = loaded
                                                isLoadingPlaylist = false
                                                Toast.makeText(
                                                    context,
                                                    if (loaded.isNotEmpty()) "${loaded.size} channels loaded!" else "Load aagala. Link check pannunga.",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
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
    customLiveChannels: List<MediaContent>,
    isLoadingPlaylist: Boolean,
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

    val defaultCatalog = remember {
        listOf(
            MediaContent("Sample Live Stream", "Live TV", "English", "LIVE • HLS", "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"),
            MediaContent("Big Buck Bunny (MP4)", "Movies", "English", "Animation • MP4", "https://download.blender.org/peach/bigbuckbunny_movies/BigBuckBunny_320x180.mp4"),
            MediaContent("Sintel Trailer (MP4)", "Movies", "English", "Fantasy • MP4", "https://download.blender.org/durian/trailer/sintel_trailer-480p.mp4"),
            MediaContent("Elephants Dream (MP4)", "Movies", "English", "Sci-Fi • MP4", "https://archive.org/download/ElephantsDream/ed_1024_512kb.mp4")
        )
    }

    val fullCatalog = defaultCatalog + customLiveChannels
    val baseList = if (selectedTab == "Downloads" && searchQuery.isBlank()) downloadedList else fullCatalog
    val filteredList = baseList.filter { item ->
        val matchesTab = if (searchQuery.isNotBlank()) true else item.category == selectedTab
        val matchesSearch = searchQuery.isBlank() || item.title.contains(searchQuery, ignoreCase = true)
        val matchesLang = selectedTab == "Downloads" || selectedLanguage == "All" || item.language == selectedLanguage
        matchesTab && matchesSearch && matchesLang
    }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        // Top Header: Logo + DoH + Extension Switcher + Settings
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Custom Logo instead of text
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
                // DoH Toggle
                Button(
                    onClick = {
                        onToggleDoh()
                        Toast.makeText(context, if (!useDoh) "DoH ON" else "DoH OFF", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (useDoh) Color(0xFF059669) else theme.card
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(Icons.Default.Shield, contentDescription = "DoH", tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(if (useDoh) "ON" else "OFF", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                // Extension Switcher (next to DoH)
                Button(
                    onClick = onOpenExtPicker,
                    colors = ButtonDefaults.buttonColors(containerColor = theme.card),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(34.dp).border(1.dp, theme.accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                ) {
                    Icon(Icons.Default.Extension, contentDescription = "Ext", tint = theme.accent, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(activeExtensionName.take(9), color = Color.White, fontSize = 11.sp, maxLines = 1)
                }

                // Settings Button
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(theme.card)
                ) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings", tint = theme.accent, modifier = Modifier.size(18.dp))
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Search Bar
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

        // Home Tabs: Live TV, Movies, Downloads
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
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSelected) theme.accent else theme.card
                    )
                ) {
                    Text(text = tab, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (selectedTab == "Live TV" && isLoadingPlaylist) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = theme.accent)
            }
        } else if (filteredList.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (selectedTab == "Downloads") "Innum endha video-vum download pannala." else "No results found",
                    color = Color.Gray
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
            modifier = Modifier
                .fillMaxWidth()
                .height(78.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(theme.bg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = "Play",
                tint = theme.accent,
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = item.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                Text(text = "${item.info} • ${item.language}", color = Color(0xFF94A3B8), fontSize = 10.sp, maxLines = 1)
            }
            if (item.category == "Movies") {
                IconButton(onClick = onDownload, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Download, contentDescription = "Download", tint = theme.accent, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
fun NetStarPlayerScreen(media: MediaContent, theme: AppTheme, onBack: () -> Unit) {
    val context = LocalContext.current
    var showAudioDialog by remember { mutableStateOf(false) }
    var audioTracks by remember { mutableStateOf<List<Pair<String, TrackSelectionOverride>>>(emptyList()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val exoPlayer = remember(media.streamUrl) {
        try {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(media.streamUrl))
                prepare()
                playWhenReady = true
            }
        } catch (e: Exception) {
            errorMessage = e.localizedMessage ?: "Player error"
            null
        }
    }

    DisposableEffect(media.streamUrl) {
        onDispose { exoPlayer?.release() }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (errorMessage != null) {
            Text(text = "Error: $errorMessage", color = Color.Red, modifier = Modifier.align(Alignment.Center).padding(16.dp))
        } else if (exoPlayer != null) {
            AndroidView(
                factory = { ctx -> PlayerView(ctx).apply { player = exoPlayer; useController = true } },
                modifier = Modifier.fillMaxSize()
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.6f))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(text = media.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = {
                    val list = mutableListOf<Pair<String, TrackSelectionOverride>>()
                    val groups = exoPlayer?.currentTracks?.groups ?: emptyList()
                    for (group in groups) {
                        if (group.type == C.TRACK_TYPE_AUDIO) {
                            for (i in 0 until group.length) {
                                val format = group.getTrackFormat(i)
                                val label = format.label ?: format.language ?: "Audio Track ${list.size + 1}"
                                list.add(label to TrackSelectionOverride(group.mediaTrackGroup, i))
                            }
                        }
                    }
                    audioTracks = list
                    showAudioDialog = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = theme.card)
            ) {
                Text(text = "Audio", color = Color.White)
            }
        }

        if (showAudioDialog) {
            AlertDialog(
                onDismissRequest = { showAudioDialog = false },
                containerColor = theme.card,
                title = { Text("Select Audio Track", color = Color.White) },
                text = {
                    Column {
                        if (audioTracks.isEmpty()) {
                            Text("Indha video-la oru audio track mattum dhaan irukku.", color = Color.Gray)
                        } else {
                            audioTracks.forEach { (label, override) ->
                                TextButton(
                                    onClick = {
                                        exoPlayer?.let { player ->
                                            player.trackSelectionParameters = player.trackSelectionParameters
                                                .buildUpon()
                                                .setOverrideForType(override)
                                                .build()
                                        }
                                        showAudioDialog = false
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(label, color = theme.accent)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showAudioDialog = false }) {
                        Text("Close", color = theme.accent)
                    }
                }
            )
        }
    }
}
