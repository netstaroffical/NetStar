package com.netstar.app

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

fun downloadVideo(context: Context, media: MediaContent) {
    if (!media.streamUrl.endsWith(".mp4", ignoreCase = true)) {
        Toast.makeText(context, "Direct .mp4 links only.", Toast.LENGTH_SHORT).show()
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
    onRemoveContinueWatching: (MediaContent) -> Unit = {},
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
        "Web Series" -> allOriginalItems.filter {
            it.bridgeType == "series" ||
            it.catalogName.contains("series", true) ||
            it.catalogName.contains("show", true)
        }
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
            val matchesTab = item.category == "Movies" && item.bridgeType != "series"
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

    // Replaced Search tab with Web Series tab on both Phone & TV
    val navItems = if (isTv) {
        listOf(
            Triple("Live TV", Icons.Default.LiveTv, tLabel(systemLanguage, "Live TV")),
            Triple("Kids", Icons.Default.ChildCare, tLabel(systemLanguage, "Kids")),
            Triple("Movies", Icons.Default.Movie, tLabel(systemLanguage, "Movies")),
            Triple("Web Series", Icons.Default.Tv, "Web Series"),
            Triple("Favorite", Icons.Default.Favorite, tLabel(systemLanguage, "Favorite")),
            Triple("Downloads", Icons.Default.Download, tLabel(systemLanguage, "Downloads"))
        )
    } else {
        listOf(
            Triple("Live TV", Icons.Default.LiveTv, tLabel(systemLanguage, "Live TV")),
            Triple("Movies", Icons.Default.Movie, tLabel(systemLanguage, "Movies")),
            Triple("Web Series", Icons.Default.Tv, "Web Series"),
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
                    IconButton(onClick = { onSelectTab("Search") }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Search, contentDescription = "Search", tint = Color.White, modifier = Modifier.size(18.dp))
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
                    placeholder = { Text("Search Live TV, Movies, Web Series...", fontSize = 13.sp) },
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
                                Text("Web Series (${searchSeries.size})", color = theme.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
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
                        if (continueWatching.isNotEmpty() && (selectedTab == "Live TV" || selectedTab == "Movies" || selectedTab == "Web Series")) {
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
                                                    onLongClick = { onRemoveContinueWatching(cwItem) },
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaCard(
    item: MediaContent,
    theme: AppTheme,
    isTv: Boolean,
    isFav: Boolean,
    focusModifier: Modifier = Modifier,
    onToggleFav: () -> Unit,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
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
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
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
fun MediaDetailsScreen(
    media: MediaContent,
    episodes: List<SeriesEpisode>,
    streams: List<StreamSource>,
    isLoading: Boolean,
    isFav: Boolean,
    theme: AppTheme,
    onToggleFav: () -> Unit,
    onBack: () -> Unit,
    onPlayMovie: (StreamSource?) -> Unit,
    onPlayEpisode: (SeriesEpisode) -> Unit
) {
    val isSeries = episodes.isNotEmpty() ||
        media.bridgeType == "series" ||
        media.catalogName.contains("series", ignoreCase = true) ||
        media.catalogName.contains("show", ignoreCase = true)

    val seasons = remember(episodes) {
        episodes.map { it.season }.distinct().sorted()
    }
    var selectedSeason by remember(seasons) {
        mutableStateOf(seasons.firstOrNull() ?: 1)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.bg)
            .verticalScroll(rememberScrollState())
    ) {
        // Top Backdrop + Back & Fav Buttons
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp)
                .background(Color(0xFF121218))
        ) {
            if (!media.iconUrl.isNullOrBlank()) {
                AsyncImage(
                    model = media.iconUrl,
                    contentDescription = media.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                ) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                IconButton(
                    onClick = onToggleFav,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                ) {
                    Icon(
                        imageVector = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (isFav) theme.accent else Color.White
                    )
                }
            }
        }

        // Title & Metadata Section
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = media.title,
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isSeries) "Web Series" else "Movie",
                    color = theme.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(theme.accent.copy(alpha = 0.18f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
                if (media.language.isNotBlank()) {
                    Text(
                        text = media.language,
                        color = Color.LightGray,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF1C1C24))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                if (media.info.isNotBlank()) {
                    Text(
                        text = media.info,
                        color = Color.Gray,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
            }

            if (isLoading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 12.dp)
                ) {
                    CircularProgressIndicator(
                        color = theme.accent,
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp
                    )
                    Text("Loading details & sources...", color = Color.LightGray, fontSize = 13.sp)
                }
            } else if (isSeries) {
                // Season Selector Chips
                if (seasons.size > 1) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        seasons.forEach { seasonNum ->
                            FilterChip(
                                selected = selectedSeason == seasonNum,
                                onClick = { selectedSeason = seasonNum },
                                label = { Text("Season $seasonNum", fontSize = 12.sp) }
                            )
                        }
                    }
                }

                val filteredEps = episodes.filter { it.season == selectedSeason }
                Text(
                    text = "${filteredEps.size} Episodes",
                    color = Color.LightGray,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )

                filteredEps.forEach { ep ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF15151E))
                            .clickable { onPlayEpisode(ep) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(theme.accent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = Color.White)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${ep.episode}. ${ep.title.ifBlank { "Episode ${ep.episode}" }}",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            Text(
                                text = "S${ep.season} • E${ep.episode}",
                                color = Color.Gray,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            } else {
                // Movie Play Now Button + Sources List
                Button(
                    onClick = { onPlayMovie(streams.firstOrNull()) },
                    colors = ButtonDefaults.buttonColors(containerColor = theme.accent),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (streams.isNotEmpty() || media.streamUrl.isNotBlank()) "Play Now" else "No Stream Found",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (streams.isNotEmpty()) {
                    Text(
                        text = "Available Streams (${streams.size})",
                        color = Color.LightGray,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    streams.take(12).forEach { src ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF15151E))
                                .clickable { onPlayMovie(src) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = src.name,
                                color = Color.White,
                                fontSize = 12.sp,
                                maxLines = 2,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = theme.accent)
                        }
                    }
                }
            }
        }
    }
}
