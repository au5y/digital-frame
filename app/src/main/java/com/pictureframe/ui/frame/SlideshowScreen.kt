package com.pictureframe.ui.frame

import android.os.Build
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Slider
import androidx.compose.runtime.mutableLongStateOf
import androidx.media3.common.Player
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pictureframe.container
import com.pictureframe.data.dropbox.MediaKind
import com.pictureframe.data.settings.FrameSettings
import com.pictureframe.data.settings.PhotoDisplay
import com.pictureframe.schedule.Schedule
import com.pictureframe.ui.theme.FrameIcons
import kotlinx.coroutines.delay

private const val SWIPE_PX = 120f

@Composable
fun SlideshowScreen(
    state: FrameUiState,
    settings: FrameSettings,
    vm: FrameViewModel,
    onOpenSettings: () -> Unit,
    onChangeFolder: () -> Unit,
    onHome: () -> Unit = {},
) {
    if (state.sleeping) {
        SleepScreen(state, settings, onWake = vm::wakeNow)
        return
    }
    val currentVm by rememberUpdatedState(vm)
    // Player of the video currently on screen, for the seek bar.
    var videoPlayer by remember { mutableStateOf<Player?>(null) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures(onTap = { currentVm.onTap() }) }
            .pointerInput(Unit) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        if (total < -SWIPE_PX) currentVm.next() else if (total > SWIPE_PX) currentVm.previous()
                    },
                    onHorizontalDrag = { _, dx -> total += dx },
                )
            },
    ) {
        Crossfade(targetState = state.slide, animationSpec = tween(1000), label = "slide") { slide ->
            if (slide != null) {
                val isCurrent = slide.serial == state.slide?.serial
                SlideView(
                    slide = slide,
                    settings = settings,
                    playing = !state.paused,
                    muted = settings.muteVideos,
                    onEnded = vm::onVideoEnded,
                    onError = vm::onVideoError,
                    onPlayer = { p -> if (isCurrent || p == null) videoPlayer = p },
                )
            }
        }

        when {
            state.slide == null && state.empty -> CenterMessage(
                "No photos or videos in this folder",
                action = "Change folder" to onChangeFolder,
            )
            state.slide == null && state.loadError != null -> CenterMessage(
                "Can't load photos",
                detail = state.loadError,
                action = "Settings" to onOpenSettings,
            )
            state.slide == null && state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            state.slide == null && state.error != null -> CenterMessage(
                "Can't reach ${LocalContext.current.container.source.serviceName}. Retrying…",
                action = "Settings" to onOpenSettings,
            )
        }

        if (settings.overlayEnabled && state.slide != null) InfoOverlay(settings, state.info)

        Row(
            Modifier.align(Alignment.TopStart).padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(visible = state.controlsVisible, enter = fadeIn(), exit = fadeOut()) {
                RoundButton(Icons.Filled.Home, "Home", Modifier.padding(end = 16.dp), onHome)
            }
            if (state.offline) {
                Icon(
                    FrameIcons.CloudOff, contentDescription = "Offline",
                    tint = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        AnimatedVisibility(
            visible = state.controlsVisible,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopEnd),
        ) {
            RoundButton(Icons.Filled.Settings, "Settings", Modifier.padding(20.dp), onOpenSettings)
        }

        AnimatedVisibility(
            visible = state.controlsVisible,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val player = videoPlayer
                val slide = state.slide
                if (player != null && slide?.item?.kind == MediaKind.VIDEO) {
                    SeekBar(player, onScrub = { vm.onVideoScrubbed(slide.serial) })
                }
                ControlsBar(state, vm)
            }
        }
    }
}

@Composable
private fun SlideView(
    slide: Slide,
    settings: FrameSettings,
    playing: Boolean,
    muted: Boolean,
    onEnded: (Long) -> Unit,
    onError: (Long) -> Unit,
    onPlayer: (Player?) -> Unit = {},
) {
    Box(Modifier.fillMaxSize()) {
        val img = slide.image
        // A photo that fills the screen needs no backdrop.
        val fills = slide.item.kind == MediaKind.IMAGE && settings.photoDisplay != PhotoDisplay.FIT
        if (img != null && settings.blurBackground && !fills) {
            Image(
                bitmap = img.backdrop,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(16.dp) else Modifier),
            )
        }
        when (slide.item.kind) {
            MediaKind.IMAGE -> {
                if (img != null) {
                    PhotoView(
                        bitmap = img.bitmap,
                        description = slide.item.name,
                        mode = settings.photoDisplay,
                        focus = img.focus,
                        // Keep moving through the crossfade into the next slide.
                        durationMs = settings.intervalSeconds * 1000L + 1000L,
                        playing = playing,
                        key = slide.serial,
                    )
                }
                // Live Photo: play the motion clip once over the still, then fade back.
                slide.videoUri?.let { uri ->
                    var showMotion by remember(slide.serial) { mutableStateOf(true) }
                    AnimatedVisibility(showMotion, enter = fadeIn(), exit = fadeOut(tween(600))) {
                        VideoSurface(
                            uri = uri, playing = playing, muted = true,
                            onEnded = { showMotion = false },
                            onError = { showMotion = false },
                        )
                    }
                }
            }
            MediaKind.VIDEO -> slide.videoUri?.let { uri ->
                VideoSurface(
                    uri = uri, playing = playing, muted = muted,
                    onEnded = { onEnded(slide.serial) },
                    onError = { onError(slide.serial) },
                    onPlayer = onPlayer,
                )
            }
        }
    }
}

@Composable
private fun ControlsBar(state: FrameUiState, vm: FrameViewModel) {
    fun act(block: () -> Unit) = { block(); vm.showControls() }
    Row(
        Modifier
            .padding(bottom = 32.dp)
            .clip(RoundedCornerShape(40.dp))
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ControlButton(FrameIcons.SkipPrevious, "Previous", act(vm::previous))
        ControlButton(
            if (state.paused) Icons.Filled.PlayArrow else FrameIcons.Pause,
            if (state.paused) "Play" else "Pause",
            act(vm::togglePause),
        )
        ControlButton(FrameIcons.SkipNext, "Skip", act(vm::next))
        ControlButton(FrameIcons.VisibilityOff, "Hide photo", act(vm::hideCurrent))
    }
}

@Composable
private fun ControlButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(64.dp)) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(36.dp))
    }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(30.dp))
    }
}

@Composable
private fun CenterMessage(text: String, action: Pair<String, () -> Unit>, detail: String? = null) {
    Column(
        Modifier.fillMaxSize().padding(48.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, color = Color.White, style = MaterialTheme.typography.titleLarge)
        detail?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                it, color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = action.second) { Text(action.first) }
    }
}

/** Black screen during off-hours. Tap shows when it wakes and a "Wake now" button. */
@Composable
private fun SleepScreen(state: FrameUiState, settings: FrameSettings, onWake: () -> Unit) {
    var hint by remember { mutableStateOf(false) }
    LaunchedEffect(hint) {
        if (hint) {
            delay(6_000)
            hint = false
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures(onTap = { hint = true }) },
        contentAlignment = Alignment.Center,
    ) {
        if (hint) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val wake = state.wakeAt?.let {
                    Schedule.formatMinutes(it.hour * 60 + it.minute, settings.use24h)
                }
                Text(
                    if (wake != null) "Sleeping until $wake" else "Sleeping",
                    color = Color.White.copy(alpha = 0.6f),
                )
                TextButton(onClick = onWake) { Text("Wake now") }
            }
        }
    }
}

/** Scrubber for the video on screen: elapsed / total time and a draggable slider. */
@Composable
internal fun SeekBar(player: Player, onScrub: () -> Unit) {
    var position by remember(player) { mutableLongStateOf(player.currentPosition) }
    var duration by remember(player) { mutableLongStateOf(player.duration.coerceAtLeast(0L)) }
    var dragging by remember(player) { mutableStateOf<Float?>(null) }
    LaunchedEffect(player) {
        while (true) {
            if (dragging == null) position = player.currentPosition
            duration = player.duration.takeIf { it > 0 } ?: 0L
            delay(250)
        }
    }
    val fraction = dragging ?: if (duration > 0) position.toFloat() / duration else 0f
    Row(
        Modifier
            .padding(bottom = 12.dp)
            .widthIn(max = 720.dp)
            .fillMaxWidth(0.7f)
            .clip(RoundedCornerShape(28.dp))
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(formatTime((fraction * duration).toLong()), color = Color.White, style = MaterialTheme.typography.labelLarge)
        Slider(
            value = fraction.coerceIn(0f, 1f),
            onValueChange = { dragging = it; onScrub() },
            onValueChangeFinished = {
                dragging?.let { f -> player.seekTo((f * duration).toLong()); position = (f * duration).toLong() }
                dragging = null
                onScrub()
            },
            enabled = duration > 0,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp).semantics { contentDescription = "Video position" },
        )
        Text(formatTime(duration), color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

private fun formatTime(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
