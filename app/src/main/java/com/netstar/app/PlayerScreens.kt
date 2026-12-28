package com.netstar.app

import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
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
import kotlinx.coroutines.delay
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer as VlcMediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout

@Composable
fun HideSystemBarsForPlayer(displayUnderNotch: Boolean) {
    val context = LocalContext.current
    DisposableEffect(displayUnderNotch) {
        val window = (context as? ComponentActivity)?.window
        if (window != null) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val lp = window.attributes
                lp.layoutInDisplayCutoutMode = if (displayUnderNotch) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER
                }
                window.attributes = lp
            }
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
                WindowCompat.setDecorFitsSystemWindows(window, true)
            }
        }
    }
}

@Composable
fun ResizeAspectDialog(
    displayUnderNotch: Boolean,
    onToggleNotch: (Boolean) -> Unit,
    selectedRatio: String,
    options: List<String>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1A1D24),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Notch", color = Color.LightGray, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleNotch(!displayUnderNotch) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = displayUnderNotch,
                        onCheckedChange = onToggleNotch,
                        colors = CheckboxDefaults.colors(checkedColor = Color(0xFFFF8C00))
                    )
                    Text("Display video under notch", color = Color.White, fontSize = 14.sp)
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text("Aspect ratio", color = Color.LightGray, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(6.dp))
                options.forEach { opt ->
                    val isSelected = opt == selectedRatio
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelect(opt) }
                            .padding(vertical = 9.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                            if (isSelected) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                        Text(
                            text = opt,
                            color = if (isSelected) Color.White else Color.LightGray,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        },
        confirmButton = {}
    )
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

    var displayUnderNotch by remember { mutableStateOf(true) }
    var showResizeDialog by remember { mutableStateOf(false) }
    var selectedRatio by remember { mutableStateOf("Best fit") }
    val ratioOptions = listOf(
        "Best fit", "Fit screen", "Fill", "16:9", "4:3", "16:10",
        "2:1", "2.21:1", "2.35:1", "2.39:1", "5:4", "Centre"
    )
    var resizeMode by remember { mutableStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }

    HideSystemBarsForPlayer(displayUnderNotch = displayUnderNotch)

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
                        onClick = { showResizeDialog = true }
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

        if (showResizeDialog) {
            ResizeAspectDialog(
                displayUnderNotch = displayUnderNotch,
                onToggleNotch = { displayUnderNotch = it },
                selectedRatio = selectedRatio,
                options = ratioOptions,
                onSelect = { opt ->
                    selectedRatio = opt
                    resizeMode = when (opt) {
                        "Fill" -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        "Fit screen" -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        "Centre" -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT
                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                    showResizeDialog = false
                },
                onDismiss = { showResizeDialog = false }
            )
        }

        if (showSourcesDialog) {
            AlertDialog(
                onDismissRequest = { showSourcesDialog = false },
                containerColor = Color(0xFF0D0D11),
                title = { Text("Select Source", color = Color.White) },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        availableSources.filterNot { TorrentBridge.isTorrentSource(it.url) }.forEach { src ->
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

    var displayUnderNotch by remember { mutableStateOf(true) }
    var showResizeDialog by remember { mutableStateOf(false) }
    var selectedRatio by remember { mutableStateOf("Best fit") }
    val ratioOptions = listOf(
        "Best fit", "Fit screen", "Fill", "16:9", "4:3", "16:10",
        "2:1", "2.21:1", "2.35:1", "2.39:1", "5:4", "Centre"
    )
    var scaleMode by remember { mutableStateOf(VlcMediaPlayer.ScaleType.SURFACE_BEST_FIT) }

    HideSystemBarsForPlayer(displayUnderNotch = displayUnderNotch)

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
            try {
                currentTimeMs = vlcPlayer.time.coerceAtLeast(0L)
                durationMs = vlcPlayer.length.coerceAtLeast(0L)
            } catch (_: Exception) {}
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
            try { vlcPlayer.detachViews() } catch (_: Exception) {}
            Thread {
                try {
                    vlcPlayer.stop()
                    vlcPlayer.release()
                    libVlc.release()
                } catch (_: Exception) {}
            }.start()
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
                        onClick = { showResizeDialog = true }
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

        if (showResizeDialog) {
            ResizeAspectDialog(
                displayUnderNotch = displayUnderNotch,
                onToggleNotch = { displayUnderNotch = it },
                selectedRatio = selectedRatio,
                options = ratioOptions,
                onSelect = { opt ->
                    selectedRatio = opt
                    vlcPlayer.aspectRatio = when (opt) {
                        "Best fit", "Fit screen", "Fill", "Centre" -> null
                        else -> opt
                    }
                    scaleMode = when (opt) {
                        "Fit screen" -> VlcMediaPlayer.ScaleType.SURFACE_FIT_SCREEN
                        "Fill" -> VlcMediaPlayer.ScaleType.SURFACE_FILL
                        "Centre" -> VlcMediaPlayer.ScaleType.SURFACE_ORIGINAL
                        else -> VlcMediaPlayer.ScaleType.SURFACE_BEST_FIT
                    }
                    vlcPlayer.videoScale = scaleMode
                    showResizeDialog = false
                },
                onDismiss = { showResizeDialog = false }
            )
        }

        if (showSourcesDialog) {
            AlertDialog(
                onDismissRequest = { showSourcesDialog = false },
                containerColor = Color(0xFF0D0D11),
                title = { Text("Select Source", color = Color.White) },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        availableSources.filterNot { TorrentBridge.isTorrentSource(it.url) }.forEach { src ->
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
