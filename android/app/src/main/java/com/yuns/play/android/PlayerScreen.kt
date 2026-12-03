package com.yuns.play.android

import android.app.Activity
import android.content.Context
import android.view.View
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView

@Composable
fun FullscreenEffect(context: Context, fullscreen: Boolean) {
    val window = (context as? Activity)?.window ?: return
    DisposableEffect(window, fullscreen) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) {
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { if (fullscreen) bars.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(
    player: Player, fullscreen: Boolean, inPip: Boolean, pipAvailable: Boolean, television: Boolean,
    close: () -> Unit, toggleFullscreen: () -> Unit, enterPip: () -> Unit,
) {
    var quality by remember { mutableStateOf(false) }
    var heights by remember { mutableStateOf(emptyList<Int>()) }
    var failed by remember { mutableStateOf(player.playerError != null) }
    var title by remember { mutableStateOf(player.mediaMetadata.title?.toString()) }
    var buffering by remember { mutableStateOf(player.playbackState == Player.STATE_BUFFERING) }
    DisposableEffect(player) {
        fun refreshHeights() {
            heights = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.flatMap { group ->
                (0 until group.length).filter(group::isTrackSupported).map { group.getTrackFormat(it).height }
            }.filter { it > 0 }.distinct().sortedDescending()
        }
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.contains(Player.EVENT_TRACKS_CHANGED)) refreshHeights()
                failed = player.playerError != null
                title = player.mediaMetadata.title?.toString()
                buffering = player.playbackState == Player.STATE_BUFFERING
            }
            override fun onPlayerError(error: PlaybackException) { failed = true }
        }
        player.addListener(listener)
        refreshHeights()
        onDispose { player.removeListener(listener) }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().then(if (inPip || fullscreen) Modifier else Modifier.safeDrawingPadding())) {
            if (!inPip && !fullscreen) {
                title?.let { Text(it, Modifier.padding(12.dp), style = MaterialTheme.typography.titleLarge) }
                if (buffering) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            AndroidView(
                factory = { context -> PlayerView(context).apply {
                    useController = !inPip
                    setShowSubtitleButton(true)
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    if (television) post { requestFocus() }
                } },
                modifier = Modifier.fillMaxWidth().weight(1f),
                onRelease = { it.player = null },
                update = { it.player = player; it.useController = !inPip },
            )
            if (!inPip && !fullscreen) {
                if (failed) {
                    Text(stringResource(R.string.playback_error), Modifier.padding(horizontal = 16.dp))
                    FocusButton(stringResource(R.string.retry)) { player.prepare(); player.play() }
                }
                FlowRow(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FocusButton(stringResource(R.string.back), onClick = close)
                    FocusButton(stringResource(R.string.fullscreen), onClick = toggleFullscreen)
                    if (heights.isNotEmpty()) FocusButton(stringResource(R.string.quality)) { quality = true }
                    if (pipAvailable) FocusButton(stringResource(R.string.pip), onClick = enterPip)
                }
            }
        }
    }

    if (quality) AlertDialog(
        onDismissRequest = { quality = false },
        title = { Text(stringResource(R.string.quality)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(listOf(Int.MAX_VALUE) + heights) { height ->
                    FocusButton(
                        if (height == Int.MAX_VALUE) stringResource(R.string.automatic)
                        else stringResource(R.string.quality_cap, height),
                        selected = player.trackSelectionParameters.maxVideoHeight == height
                    ) {
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                            .setMaxVideoSize(Int.MAX_VALUE, height).build()
                        quality = false
                    }
                }
            }
        },
        confirmButton = { FocusButton(stringResource(R.string.cancel)) { quality = false } },
    )
}
