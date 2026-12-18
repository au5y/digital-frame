package com.pictureframe.ui.frame

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pictureframe.data.media.PhotoInfo
import com.pictureframe.data.settings.FrameSettings
import com.pictureframe.data.settings.OverlayPosition
import com.pictureframe.data.settings.OverlaySize
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Hourly nudge (in dp) so static text doesn't burn in. */
private val BURN_IN = listOf(0 to 0, 6 to -4, -5 to 5, 4 to 6, -6 to -3, 2 to -6)

@Composable
fun InfoOverlay(settings: FrameSettings, info: PhotoInfo?) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(60_000L - (System.currentTimeMillis() % 60_000L))
        }
    }

    val (clockSp, textSp) = when (settings.overlaySize) {
        OverlaySize.S -> 40 to 16
        OverlaySize.M -> 64 to 22
        OverlaySize.L -> 96 to 30
    }
    val shadow = Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 2f), 10f)
    val clockStyle = TextStyle(color = Color.White, fontSize = clockSp.sp, fontWeight = FontWeight.Light, shadow = shadow)
    val textStyle = TextStyle(color = Color.White, fontSize = textSp.sp, shadow = shadow)

    val (alignment, horizontal) = when (settings.overlayPosition) {
        OverlayPosition.TOP_START -> Alignment.TopStart to Alignment.Start
        OverlayPosition.TOP_END -> Alignment.TopEnd to Alignment.End
        OverlayPosition.BOTTOM_START -> Alignment.BottomStart to Alignment.Start
        OverlayPosition.BOTTOM_CENTER -> Alignment.BottomCenter to Alignment.CenterHorizontally
        OverlayPosition.BOTTOM_END -> Alignment.BottomEnd to Alignment.End
    }
    val (dx, dy) = BURN_IN[now.hour % BURN_IN.size]

    val timeFmt = remember(settings.use24h) { DateTimeFormatter.ofPattern(if (settings.use24h) "HH:mm" else "h:mm a") }
    val dateFmt = remember(settings.datePreset) { DateTimeFormatter.ofPattern(settings.datePreset.clockPattern) }
    val photoFmt = remember(settings.datePreset) { DateTimeFormatter.ofPattern(settings.datePreset.photoPattern) }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .align(alignment)
                .padding(horizontal = 40.dp, vertical = 32.dp)
                .offset(dx.dp, dy.dp)
                .alpha(settings.overlayOpacity),
            horizontalAlignment = horizontal,
        ) {
            if (settings.showClock) {
                Text(now.format(timeFmt), style = clockStyle)
                Text(now.format(dateFmt), style = textStyle)
            }
            val photoDate = info?.takenDate?.takeIf { settings.showPhotoDate }
            val place = info?.place?.takeIf { settings.showLocation }
            if (photoDate != null || place != null) {
                val parts = listOfNotNull(photoDate?.format(photoFmt), place)
                Text(
                    parts.joinToString("  ·  "),
                    style = textStyle.copy(fontSize = (textSp * 0.8f).sp, color = Color.White.copy(alpha = 0.85f)),
                    modifier = Modifier.padding(top = if (settings.showClock) 8.dp else 0.dp),
                )
            }
        }
    }
}
