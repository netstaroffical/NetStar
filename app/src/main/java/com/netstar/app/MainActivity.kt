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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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

data class MediaContent(
    val title: String,
    val category: String, // "Movies", "Series", "Live TV", "Downloads"
    val info: String,
    val streamUrl: String
)

// Cloudflare DNS-over-HTTPS (DoH) client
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

    return baseClient.newBuilder()
        .dns(doh)
        .build()
}

// Parse .m3u / .m3u8 IPTV Playlist into Live TV channels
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
                    channels.add(
                        MediaContent(
                            title = currentTitle,
                            category = "Live TV",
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
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF0B0F19)) {
                    NetStarApp()
                }
            }
        }
    }
}

fun downloadVideo(context: Context, media: MediaContent) {
    if (!media.streamUrl.endsWith(".mp4", ignoreCase = true)) {
        Toast.makeText(
            context,
            "Direct .mp4 links mattum ippo download panna mudiyum.",
            Toast.LENGTH_SHORT
        ).show()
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
                info = "Offline • ${sizeMb} MB",
                streamUrl = Uri.fromFile(file).toString()
            )
        }
}

@Composable
fun NetStarApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("netstar_prefs", Context.MODE_PRIVATE) }

    var selectedMedia by remember { mutableStateOf<MediaContent?>(null) }
    var useDoh by remember { mutableStateOf(false) } // Default OFF for Indian servers
    var showSettings by remember { mutableStateOf(false) }
    var savedPlaylistUrl by remember {
        mutableStateOf(prefs.getString("m3u_url", "") ?: "")
    }
    var customLiveChannels by remember { mutableStateOf<List<MediaContent>>(emptyList()) }
    var isLoadingPlaylist by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Auto-load saved playlist on app start
    LaunchedEffect(savedPlaylistUrl) {
        if (savedPlaylistUrl.isNotBlank()) {
            isLoadingPlaylist = true
            customLiveChannels = fetchM3uChannels(savedPlaylistUrl, useDoh)
            isLoadingPlaylist = false
        }
    }

    if (selectedMedia != null) {
        BackHandler { selectedMedia = null }
        NetStarPlayerScreen(
            media = selectedMedia!!,
            onBack = { selectedMedia = null }
        )
    } else {
        NetStarHomeScreen(
            useDoh = useDoh,
            onToggleDoh = { useDoh = !useDoh },
            onOpenSettings = { showSettings = true },
            customLiveChannels = customLiveChannels,
            isLoadingPlaylist = isLoadingPlaylist,
            onPlay = { selectedMedia = it }
        )
    }

    // Settings Dialog: Live TV Playlist (.m3u / .m3u8) Manager
    if (showSettings) {
        var inputUrl by remember { mutableStateOf(savedPlaylistUrl) }
        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = Color(0xFF1E293B),
            title = {
                Text("Live TV Settings", color = Color.White, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Unga .m3u / .m3u8 IPTV provider link (e.g. JioTV+ / CNC Verse playlist URL) inga paste pannunga:",
                        color = Color(0xFFCBD5E1),
                        fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = inputUrl,
                        onValueChange = { inputUrl = it },
                        placeholder = { Text("https://example.com/playlist.m3u", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF38BDF8),
                            unfocusedBorderColor = Color(0xFF475569)
                        )
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val trimmed = inputUrl.trim()
                                if (trimmed.isNotBlank()) {
                                    prefs.edit().putString("m3u_url", trimmed).apply()
                                    savedPlaylistUrl = trimmed
                                    showSettings = false
                                    Toast.makeText(context, "Playlist loading...", Toast.LENGTH_SHORT).show()
                                    scope.launch {
                                        isLoadingPlaylist = true
                                        val loaded = fetchM3uChannels(trimmed, useDoh)
                                        customLiveChannels = loaded
                                        isLoadingPlaylist = false
                                        Toast.makeText(
                                            context,
                                            if (loaded.isNotEmpty()) "${loaded.size} channels loaded!" else "Channels load aagala. Link check pannunga.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add & Load")
                        }

                        if (savedPlaylistUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    prefs.edit().remove("m3u_url").apply()
                                    savedPlaylistUrl = ""
                                    inputUrl = ""
                                    customLiveChannels = emptyList()
                                    Toast.makeText(context, "Playlist cleared", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = Color.Red, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Clear", color = Color.Red)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettings = false }) {
                    Text("Close", color = Color(0xFF38BDF8))
                }
            }
        )
    }
}

@Composable
fun NetStarHomeScreen(
    useDoh: Boolean,
    onToggleDoh: () -> Unit,
    onOpenSettings: () -> Unit,
    customLiveChannels: List<MediaContent>,
    isLoadingPlaylist: Boolean,
    onPlay: (MediaContent) -> Unit
) {
    val context = LocalContext.current
    val tabs = listOf("Movies", "Series", "Live TV", "Downloads")
    var selectedTab by remember { mutableStateOf("Movies") }
    var searchQuery by remember { mutableStateOf("") }
    var downloadedList by remember { mutableStateOf<List<MediaContent>>(emptyList()) }

    LaunchedEffect(selectedTab) {
        if (selectedTab == "Downloads") {
            downloadedList = getDownloadedVideos(context)
        }
    }

    val defaultCatalog = remember {
        listOf(
            MediaContent("Big Buck Bunny", "Movies", "Animation • HD (HLS)", "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"),
            MediaContent("Big Buck Bunny (MP4)", "Movies", "Animation • MP4", "https://download.blender.org/peach/bigbuckbunny_movies/BigBuckBunny_320x180.mp4"),
            MediaContent("Sintel Trailer (MP4)", "Movies", "Fantasy • MP4", "https://download.blender.org/durian/trailer/sintel_trailer-480p.mp4"),
            MediaContent("Elephants Dream (MP4)", "Series", "S1 • EP1 (MP4)", "https://archive.org/download/ElephantsDream/ed_1024_512kb.mp4"),
            MediaContent("Sample Live Stream 1", "Live TV", "LIVE • HLS", "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8")
        )
    }

    val fullCatalog = defaultCatalog + customLiveChannels
    val baseList = if (selectedTab == "Downloads" && searchQuery.isBlank()) downloadedList else fullCatalog
    val filteredList = baseList.filter {
        (searchQuery.isNotBlank() && it.title.contains(searchQuery, ignoreCase = true)) ||
                (searchQuery.isBlank() && it.category == selectedTab)
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        // Header + DoH Toggle + Settings Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "NET STAR",
                color = Color(0xFF38BDF8),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // DoH ON/OFF Button
                Button(
                    onClick = {
                        onToggleDoh()
                        val msg = if (!useDoh) "DoH ON (Cloudflare 1.1.1.1)" else "DoH OFF"
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (useDoh) Color(0xFF059669) else Color(0xFF334155)
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = "DoH",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (useDoh) "DoH ON" else "DoH OFF",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Settings Button (Live TV Playlist)
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1E293B))
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Settings",
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search movies, series, live TV...", fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFF38BDF8),
                unfocusedBorderColor = Color(0xFF334155)
            )
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Category Tabs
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
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSelected) Color(0xFF0284C7) else Color(0xFF1E293B)
                    )
                ) {
                    Text(text = tab, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (selectedTab == "Live TV" && isLoadingPlaylist) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color(0xFF38BDF8))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Loading Live TV playlist...", color = Color.Gray)
                }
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
                columns = GridCells.Adaptive(minSize = 160.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filteredList) { item ->
                    MediaCard(
                        item = item,
                        onClick = { onPlay(item) },
                        onDownload = { downloadVideo(context, item) }
                    )
                }
            }
        }
    }
}

@Composable
fun MediaCard(item: MediaContent, onClick: () -> Unit, onDownload: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1E293B))
            .border(
                width = if (isFocused) 3.dp else 1.dp,
                color = if (isFocused) Color(0xFF38BDF8) else Color(0xFF334155),
                shape = RoundedCornerShape(12.dp)
            )
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .clickable { onClick() }
            .padding(12.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(80.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF0F172A)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = "Play",
                tint = Color(0xFF38BDF8),
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = item.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                Text(text = item.info, color = Color(0xFF94A3B8), fontSize = 11.sp, maxLines = 1)
            }
            if (item.category != "Live TV" && item.category != "Downloads") {
                IconButton(onClick = onDownload, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = "Download",
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun NetStarPlayerScreen(media: MediaContent, onBack: () -> Unit) {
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
            Text(
                text = "Error: $errorMessage",
                color = Color.Red,
                modifier = Modifier.align(Alignment.Center).padding(16.dp)
            )
        } else if (exoPlayer != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = true
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    text = media.title,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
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
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B))
            ) {
                Text(text = "Audio", color = Color.White)
            }
        }

        if (showAudioDialog) {
            AlertDialog(
                onDismissRequest = { showAudioDialog = false },
                title = { Text("Select Audio Track") },
                text = {
                    Column {
                        if (audioTracks.isEmpty()) {
                            Text("Indha video-la oru audio track mattum dhaan irukku.")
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
                                    Text(label, color = Color(0xFF38BDF8))
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showAudioDialog = false }) {
                        Text("Close")
                    }
                }
            )
        }
    }
}
