package com.netstar.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NetStarApp()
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
        val saved = prefs.getStringSet("bridges_v5", null)
        val initial = if (saved == null) {
            listOf(
                BridgeSource("Cinemeta", "https://v3-cinemeta.strem.io/manifest.json"),
                BridgeSource("Torrentio (TA/HI/TE)", "https://torrentio.strem.fun/language=tamil,hindi,telugu/manifest.json"),
                BridgeSource("CNCVerse", "https://cncverse.dpdns.org/u/p_uyxzqv47ueyzgp/manifest.json")
            )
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
    fun removeFromContinueWatching(media: MediaContent) {
        val updated = continueWatching.filterNot { it.title == media.title }
        continueWatching = updated
        prefs.edit().putString("continue_watching", serializeContinueWatching(updated)).apply()
        Toast.makeText(context, "Removed from Continue Watching", Toast.LENGTH_SHORT).show()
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
        obj.put("bridges_v5", brArr)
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
            obj.optJSONArray("bridges_v5")?.let { arr ->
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
                .putStringSet("bridges_v5", savedBridges.map { "${it.name}||${it.url}" }.toSet())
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
    var detailMedia by remember { mutableStateOf<MediaContent?>(null) }
    var detailEpisodes by remember { mutableStateOf<List<SeriesEpisode>>(emptyList()) }
    var detailStreams by remember { mutableStateOf<List<StreamSource>>(emptyList()) }
    var isDetailLoading by remember { mutableStateOf(false) }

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

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = currentTheme.accent,
            background = currentTheme.bg,
            surface = currentTheme.card
        )
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = currentTheme.bg) {
            when {
                selectedMedia != null -> {
                    val goBack = {
                        TorrentBridge.stop()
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

                detailMedia != null -> {
                    val dm = detailMedia!!
                    BackHandler { detailMedia = null }
                    MediaDetailsScreen(
                        media = dm,
                        episodes = detailEpisodes,
                        streams = detailStreams,
                        isLoading = isDetailLoading,
                        isFav = favoriteTitles.contains(dm.title),
                        theme = currentTheme,
                        onToggleFav = { toggleFavorite(dm.title) },
                        onBack = { detailMedia = null },
                        onPlayMovie = { chosenSource ->
                            val targetUrl = chosenSource?.url ?: dm.streamUrl
                            if (targetUrl.isBlank()) {
                                Toast.makeText(context, "Stream link illa.", Toast.LENGTH_SHORT).show()
                            } else if (TorrentBridge.isTorrentSource(targetUrl)) {
                                Toast.makeText(context, "Buffering torrent...", Toast.LENGTH_SHORT).show()
                                TorrentBridge.startTorrent(
                                    context = context,
                                    magnetOrInfoHash = targetUrl,
                                    onReady = { localUrl ->
                                        val playable = dm.copy(streamUrl = localUrl, sources = detailStreams)
                                        addToContinueWatching(playable)
                                        if (playerMode == "EXTERNAL") openInExternalPlayer(context, localUrl, playable.title)
                                        else selectedMedia = playable
                                    },
                                    onProgress = { _, _ -> },
                                    onError = { err -> Toast.makeText(context, "Torrent Error: $err", Toast.LENGTH_LONG).show() }
                                )
                            } else {
                                val playable = dm.copy(streamUrl = targetUrl, sources = detailStreams)
                                addToContinueWatching(playable)
                                if (playerMode == "EXTERNAL") openInExternalPlayer(context, targetUrl, playable.title)
                                else selectedMedia = playable
                            }
                        },
                        onPlayEpisode = { ep ->
                            val sourceBridgeUrl = dm.bridgeUrl ?: activeBridge?.url ?: savedBridges.firstOrNull()?.url
                            if (sourceBridgeUrl != null) {
                                Toast.makeText(context, "Fetching episode sources...", Toast.LENGTH_SHORT).show()
                                scope.launch {
                                    val streams = fetchAllBridgeStreams(sourceBridgeUrl, "series", ep.id, useDoh)
                                    if (streams.isNotEmpty()) {
                                        val firstUrl = streams.first().url
                                        val epTitle = "${dm.title} • S${ep.season}E${ep.episode} ${ep.title}"
                                        if (TorrentBridge.isTorrentSource(firstUrl)) {
                                            Toast.makeText(context, "Buffering torrent...", Toast.LENGTH_SHORT).show()
                                            TorrentBridge.startTorrent(
                                                context = context,
                                                magnetOrInfoHash = firstUrl,
                                                onReady = { localUrl ->
                                                    val playable = MediaContent(
                                                        title = epTitle,
                                                        category = "Movies",
                                                        catalogName = "Series",
                                                        iconUrl = ep.thumbnail ?: dm.iconUrl,
                                                        streamUrl = localUrl,
                                                        sources = streams,
                                                        bridgeId = ep.id,
                                                        bridgeType = "series",
                                                        bridgeUrl = sourceBridgeUrl
                                                    )
                                                    addToContinueWatching(playable)
                                                    if (playerMode == "EXTERNAL") openInExternalPlayer(context, localUrl, playable.title)
                                                    else selectedMedia = playable
                                                },
                                                onProgress = { _, _ -> },
                                                onError = { err -> Toast.makeText(context, "Torrent Error: $err", Toast.LENGTH_LONG).show() }
                                            )
                                        } else {
                                            val playable = MediaContent(
                                                title = epTitle,
                                                category = "Movies",
                                                catalogName = "Series",
                                                iconUrl = ep.thumbnail ?: dm.iconUrl,
                                                streamUrl = firstUrl,
                                                sources = streams,
                                                bridgeId = ep.id,
                                                bridgeType = "series",
                                                bridgeUrl = sourceBridgeUrl
                                            )
                                            addToContinueWatching(playable)
                                            if (playerMode == "EXTERNAL") openInExternalPlayer(context, firstUrl, playable.title)
                                            else selectedMedia = playable
                                        }
                                    } else {
                                        Toast.makeText(context, "Episode stream kidaikkala.", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        }
                    )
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
                                    val streams = fetchAllBridgeStreams(sourceBridgeUrl, "series", ep.id, useDoh)
                                    if (streams.isNotEmpty()) {
                                        val firstUrl = streams.first().url
                                        val epTitle = "${s.title} • S${ep.season}E${ep.episode} ${ep.title}"
                                        if (TorrentBridge.isTorrentSource(firstUrl)) {
                                            Toast.makeText(context, "Buffering torrent...", Toast.LENGTH_SHORT).show()
                                            TorrentBridge.startTorrent(
                                                context = context,
                                                magnetOrInfoHash = firstUrl,
                                                onReady = { localUrl ->
                                                    val playable = MediaContent(
                                                        title = epTitle,
                                                        category = "Movies",
                                                        catalogName = "Series",
                                                        iconUrl = ep.thumbnail ?: s.iconUrl,
                                                        streamUrl = localUrl,
                                                        sources = streams,
                                                        bridgeId = ep.id,
                                                        bridgeType = "series",
                                                        bridgeUrl = sourceBridgeUrl
                                                    )
                                                    addToContinueWatching(playable)
                                                    if (playerMode == "EXTERNAL") openInExternalPlayer(context, localUrl, playable.title)
                                                    else selectedMedia = playable
                                                },
                                                onProgress = { _, _ -> },
                                                onError = { err -> Toast.makeText(context, "Torrent Error: $err", Toast.LENGTH_LONG).show() }
                                            )
                                        } else {
                                            val playable = MediaContent(
                                                title = epTitle,
                                                category = "Movies",
                                                catalogName = "Series",
                                                iconUrl = ep.thumbnail ?: s.iconUrl,
                                                streamUrl = firstUrl,
                                                sources = streams,
                                                bridgeId = ep.id,
                                                bridgeType = "series",
                                                bridgeUrl = sourceBridgeUrl
                                            )
                                            addToContinueWatching(playable)
                                            if (playerMode == "EXTERNAL") openInExternalPlayer(context, firstUrl, playable.title)
                                            else selectedMedia = playable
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
                        onRemoveContinueWatching = { removeFromContinueWatching(it) },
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
                            // Live TV channels matum straight-a play aagum; Movies/Series details page pogum
                            if (item.category == "Live TV" && item.streamUrl.isNotBlank()) {
                                addToContinueWatching(item)
                                if (playerMode == "EXTERNAL") openInExternalPlayer(context, item.streamUrl, item.title)
                                else selectedMedia = item
                            } else {
                                detailMedia = item
                                detailEpisodes = emptyList()
                                detailStreams = item.sources
                                isDetailLoading = true

                                val sourceBridgeUrl = item.bridgeUrl ?: activeBridge?.url ?: savedBridges.firstOrNull()?.url
                                val isLikelySeries = item.bridgeType == "series" ||
                                    item.catalogName.contains("series", ignoreCase = true) ||
                                    item.catalogName.contains("show", ignoreCase = true)

                                scope.launch {
                                    if (item.bridgeId != null && sourceBridgeUrl != null) {
                                        if (isLikelySeries) {
                                            detailEpisodes = fetchSeriesEpisodes(sourceBridgeUrl, item.bridgeId, useDoh)
                                        } else {
                                            val foundStreams = fetchAllBridgeStreams(
                                                sourceBridgeUrl,
                                                item.bridgeType ?: "movie",
                                                item.bridgeId,
                                                useDoh
                                            )
                                            if (foundStreams.isNotEmpty()) {
                                                detailStreams = foundStreams
                                            } else {
                                                // Movie stream illaatti series episodes irukkaa nu check pannum
                                                val eps = fetchSeriesEpisodes(sourceBridgeUrl, item.bridgeId, useDoh)
                                                if (eps.isNotEmpty()) detailEpisodes = eps
                                            }
                                        }
                                    }
                                    isDetailLoading = false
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

                                HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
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
                                            prefs.edit().putStringSet("bridges_v5", updated.map { "${it.name}||${it.url}" }.toSet()).apply()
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
                                            prefs.edit().putStringSet("bridges_v5", updated.map { "${it.name}||${it.url}" }.toSet()).apply()
                                            if (activeBridgeName == b.name) {
                                                activeBridgeName = ""
                                                prefs.edit().remove("active_bridge_v4").apply()
                                            }
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFFF4D6D))
                                        }
                                    }
                                }

                                HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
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
