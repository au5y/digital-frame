package com.pictureframe.ui

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pictureframe.ui.frame.FrameViewModel
import com.pictureframe.ui.frame.SlideshowScreen
import com.pictureframe.ui.login.HomeScreen
import com.pictureframe.ui.picker.FolderPickerScreen
import com.pictureframe.ui.settings.SettingsScreen

@Composable
fun AppRoot(appVm: AppViewModel, frameVm: FrameViewModel) {
    val signedIn by appVm.signedIn.collectAsStateWithLifecycle()
    val settings by appVm.settings.collectAsStateWithLifecycle()
    val route by appVm.route.collectAsStateWithLifecycle()
    val frame by frameVm.state.collectAsStateWithLifecycle()

    val s = settings
    val screen = when {
        s == null -> Screen.BLANK
        !signedIn || route == Route.HOME -> Screen.HOME
        s.folderPath == null || route == Route.PICKER -> Screen.PICKER
        route == Route.SETTINGS -> Screen.SETTINGS
        else -> Screen.SLIDESHOW
    }

    LaunchedEffect(screen) { frameVm.setActive(screen == Screen.SLIDESHOW) }

    val sleeping = screen == Screen.SLIDESHOW && frame.sleeping
    WindowEffects(keepScreenOn = signedIn && !sleeping, brightness = if (sleeping) 0f else s?.brightness ?: -1f)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when (screen) {
            Screen.BLANK -> Unit
            Screen.HOME -> HomeScreen(appVm, hasFolder = s?.folderPath != null)
            Screen.PICKER -> FolderPickerScreen(
                hasFolder = s?.folderPath != null,
                initialIncludeSubfolders = s?.includeSubfolders ?: false,
                onChoose = appVm::chooseFolder,
                onClose = { appVm.navigate(Route.SLIDESHOW) },
                onHome = { appVm.navigate(Route.HOME) },
            )
            Screen.SETTINGS -> {
                BackHandler { appVm.navigate(Route.SLIDESHOW) }
                SettingsScreen(appVm, frameVm, s!!)
            }
            Screen.SLIDESHOW -> SlideshowScreen(
                state = frame,
                settings = s!!,
                vm = frameVm,
                onOpenSettings = { appVm.navigate(Route.SETTINGS) },
                onHome = { appVm.navigate(Route.HOME) },
                onChangeFolder = { appVm.navigate(Route.PICKER) },
            )
        }
        CrashDialog()
    }
}

private enum class Screen { BLANK, HOME, PICKER, SETTINGS, SLIDESHOW }

/** Keep-screen-on flag and window brightness. While sleeping the flag is cleared so the screen times out. */
@Composable
private fun WindowEffects(keepScreenOn: Boolean, brightness: Float) {
    val window = (LocalContext.current as? Activity)?.window ?: return
    DisposableEffect(keepScreenOn) {
        if (keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { }
    }
    DisposableEffect(brightness) {
        window.attributes = window.attributes.apply {
            screenBrightness = if (brightness < 0f) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else brightness
        }
        onDispose { }
    }
}
