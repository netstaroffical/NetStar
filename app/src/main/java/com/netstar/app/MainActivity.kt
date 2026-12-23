package com.netstar.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF0B0F19)) {
                    NetStarPlayerScreen()
                }
            }
        }
    }
}

@Composable
fun NetStarPlayerScreen() {
    val context = LocalContext.current
    var showAudioDialog by remember { mutableStateOf(false) }
    var audioTracks by remember { mutableStateOf<List<Pair<String, TrackSelectionOverride>>>(emptyList()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val sampleUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"

    val exoPlayer = remember {
        try {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(sampleUrl))
                prepare()
                playWhenReady = true
            }
        } catch (e: Exception) {
            errorMessage = e.localizedMessage ?: "Player error"
            null
        }
    }

    DisposableEffect(Unit) {
        onDispose { exoPlayer?.release() }
    }

    Box(modifier = Modifier.fillMaxSize()) {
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
                .background(Color.Black.copy(alpha = 0.5f))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "NET STAR",
                color = Color(0xFF38BDF8),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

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
