package com.pictureframe.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Colors = darkColorScheme(
    primary = Color(0xFF8AB4F8),
    onPrimary = Color(0xFF002E69),
    background = Color(0xFF101114),
    surface = Color(0xFF16181C),
    surfaceVariant = Color(0xFF23262B),
)

@Composable
fun PictureFrameTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}
