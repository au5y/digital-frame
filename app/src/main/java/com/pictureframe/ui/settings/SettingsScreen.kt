package com.pictureframe.ui.settings

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pictureframe.data.settings.DatePreset
import com.pictureframe.data.settings.FrameSettings
import com.pictureframe.data.settings.OverlayPosition
import com.pictureframe.data.settings.OverlaySize
import com.pictureframe.data.settings.PhotoDisplay
import com.pictureframe.data.settings.SlideOrder
import com.pictureframe.schedule.Schedule
import com.pictureframe.ui.AppViewModel
import com.pictureframe.ui.Route
import com.pictureframe.ui.frame.FrameViewModel
import kotlin.math.roundToInt

private val INTERVALS = listOf(5, 10, 15, 20, 30, 45, 60, 120, 300, 600, 900, 1800, 3600)
private val POLLS = listOf(5, 10, 15, 30, 60, 120, 360)
private val VIDEO_LENGTHS = listOf(10, 30, 45, 60, 120, 300, 0) // 0 = whole video

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel, frameVm: FrameViewModel, s: FrameSettings) {
    val account by vm.accountName.collectAsStateWithLifecycle()
    val progress by vm.offlineProgress.collectAsStateWithLifecycle()
    val usedBytes by vm.offlineBytes.collectAsStateWithLifecycle()
    val frame by frameVm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmSignOut by remember { mutableStateOf(false) }
    var editTime by remember { mutableStateOf<TimeField?>(null) }
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeTick++ }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = { vm.navigate(Route.SLIDESHOW) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to frame")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 32.dp, vertical = 8.dp)
                .widthIn(max = 900.dp),
        ) {
            // Account
            Section("Account")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(vm.serviceName, style = MaterialTheme.typography.bodyLarge)
                    account?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                OutlinedButton(onClick = { confirmSignOut = true }) { Text("Sign out") }
            }

            // Source
            Section("Source")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.folderDisplay ?: "No folder", style = MaterialTheme.typography.bodyLarge)
                    Text("${frame.itemCount} items", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(onClick = { vm.navigate(Route.PICKER) }) { Text("Change folder") }
            }
            SwitchRow("Include subfolders", s.includeSubfolders) { v -> vm.update { it.copy(includeSubfolders = v) } }

            // Slideshow
            Section("Slideshow")
            Chips("Order", SlideOrder.entries, s.order, { it.label }) { v -> vm.update { it.copy(order = v) } }
            StepSlider(
                "Interval", INTERVALS, s.intervalSeconds, ::formatSeconds,
            ) { v -> vm.update { it.copy(intervalSeconds = v) } }
            SwitchRow("Play videos", s.playVideos) { v -> vm.update { it.copy(playVideos = v) } }
            SwitchRow("Mute videos", s.muteVideos) { v -> vm.update { it.copy(muteVideos = v) } }
            if (s.playVideos) {
                val videoLength = s.maxVideoSeconds.takeIf { it in VIDEO_LENGTHS } ?: 0
                Chips("Video length", VIDEO_LENGTHS, videoLength, { if (it == 0) "Whole video" else formatSeconds(it) }) { v ->
                    vm.update { it.copy(maxVideoSeconds = v) }
                }
            }

            // Overlay
            Section("Overlay")
            SwitchRow("Show overlay", s.overlayEnabled) { v -> vm.update { it.copy(overlayEnabled = v) } }
            if (s.overlayEnabled) {
                SwitchRow("Clock and date", s.showClock) { v -> vm.update { it.copy(showClock = v) } }
                SwitchRow("Photo date", s.showPhotoDate) { v -> vm.update { it.copy(showPhotoDate = v) } }
                SwitchRow("Location", s.showLocation) { v -> vm.update { it.copy(showLocation = v) } }
                Chips("Position", OverlayPosition.entries, s.overlayPosition, { it.label }) { v ->
                    vm.update { it.copy(overlayPosition = v) }
                }
                Chips("Size", OverlaySize.entries, s.overlaySize, { it.label }) { v -> vm.update { it.copy(overlaySize = v) } }
                ValueSlider("Opacity", s.overlayOpacity, 0.3f..1f, { "${(it * 100).roundToInt()}%" }) { v ->
                    vm.update { it.copy(overlayOpacity = v) }
                }
                SwitchRow("24-hour clock", s.use24h) { v -> vm.update { it.copy(use24h = v) } }
                Chips("Date format", DatePreset.entries, s.datePreset, { it.label }) { v ->
                    vm.update { it.copy(datePreset = v) }
                }
            }

            // Display
            Section("Display")
            Chips("Photo display", PhotoDisplay.entries, s.photoDisplay, { it.label }) { v ->
                vm.update { it.copy(photoDisplay = v) }
            }
            Text(
                s.photoDisplay.description,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            SwitchRow(
                "Blurred background",
                s.blurBackground,
                subtitle = "Fill empty space around photos and videos with a blurred copy",
            ) { v -> vm.update { it.copy(blurBackground = v) } }
            SwitchRow("Use system brightness", s.brightness < 0f) { v ->
                vm.update { it.copy(brightness = if (v) -1f else 0.7f) }
            }
            if (s.brightness >= 0f) {
                ValueSlider("Brightness", s.brightness, 0.05f..1f, { "${(it * 100).roundToInt()}%" }) { v ->
                    vm.update { it.copy(brightness = v) }
                }
            }

            // Schedule
            Section("Screen schedule")
            SwitchRow("Turn screen off at night", s.scheduleEnabled) { v -> vm.update { it.copy(scheduleEnabled = v) } }
            if (s.scheduleEnabled) {
                TimeRow("Screen on", s.onMinutes, s.use24h) { editTime = TimeField.ON }
                TimeRow("Screen off", s.offMinutes, s.use24h) { editTime = TimeField.OFF }
                SwitchRow("Different weekend hours", s.weekendScheduleEnabled) { v ->
                    vm.update { it.copy(weekendScheduleEnabled = v) }
                }
                if (s.weekendScheduleEnabled) {
                    TimeRow("Weekend screen on", s.weekendOnMinutes, s.use24h) { editTime = TimeField.WEEKEND_ON }
                    TimeRow("Weekend screen off", s.weekendOffMinutes, s.use24h) { editTime = TimeField.WEEKEND_OFF }
                }
            }
            SwitchRow("Start frame when tablet boots", s.autoStartOnBoot) { v -> vm.update { it.copy(autoStartOnBoot = v) } }

            // Permissions
            Section("Permissions")
            key(resumeTick) { PermissionRows(context) }

            // Storage
            Section("Storage")
            SwitchRow(
                "Offline Mode",
                s.offlineMode,
                subtitle = "Save this folder to the tablet so it plays without internet",
            ) { v -> vm.setOfflineMode(v) }
            if (s.offlineMode || usedBytes > 0) {
                if (progress.running) {
                    Text("Downloading ${progress.done} of ${progress.total}")
                    LinearProgressIndicator(
                        progress = { if (progress.total == 0) 0f else progress.done.toFloat() / progress.total },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Using ${Formatter.formatShortFileSize(context, usedBytes)}" +
                            if (progress.failed > 0) " · ${progress.failed} failed" else "",
                        Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = { vm.setOfflineMode(false) }) { Text("Delete offline copies") }
                }
            }

            // Refresh
            Section("Refresh")
            StepSlider("Check for new photos every", POLLS, s.pollMinutes, { "$it min" }) { v ->
                vm.update { it.copy(pollMinutes = v) }
            }
            OutlinedButton(onClick = frameVm::refreshNow) { Text("Refresh now") }

            // Hidden
            Section("Hidden photos")
            if (s.hidden.isEmpty()) {
                Text("None", style = MaterialTheme.typography.bodyMedium)
            } else {
                s.hidden.sortedBy { it.path.lowercase() }.forEach { photo ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(photo.path, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { vm.unhide(photo) }) { Text("Unhide") }
                    }
                }
            }
            Spacer(Modifier.height(48.dp))
        }
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Sign out?") },
            text = { Text("This disconnects ${vm.serviceName} and deletes all settings and offline copies on this tablet.") },
            confirmButton = {
                TextButton(onClick = { confirmSignOut = false; vm.signOut() }) { Text("Sign out") }
            },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("Cancel") } },
        )
    }

    editTime?.let { field ->
        TimeDialog(
            initialMinutes = field.get(s),
            is24h = s.use24h,
            onDismiss = { editTime = null },
            onConfirm = { minutes ->
                editTime = null
                vm.update { field.set(it, minutes) }
            },
        )
    }
}

private enum class TimeField(val get: (FrameSettings) -> Int, val set: (FrameSettings, Int) -> FrameSettings) {
    ON({ it.onMinutes }, { s, m -> s.copy(onMinutes = m) }),
    OFF({ it.offMinutes }, { s, m -> s.copy(offMinutes = m) }),
    WEEKEND_ON({ it.weekendOnMinutes }, { s, m -> s.copy(weekendOnMinutes = m) }),
    WEEKEND_OFF({ it.weekendOffMinutes }, { s, m -> s.copy(weekendOffMinutes = m) }),
}

@Composable
private fun PermissionRows(context: Context) {
    val pkg = context.packageName
    val overlay = Settings.canDrawOverlays(context)
    PermissionRow(
        "Display over other apps",
        "Lets the frame wake and open itself on schedule and after reboot",
        overlay,
    ) {
        context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$pkg")))
    }
    val battery = context.getSystemService<PowerManager>()?.isIgnoringBatteryOptimizations(pkg) == true
    PermissionRow("Unrestricted battery", "Keeps alarms and refresh reliable", battery) {
        context.startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg"))
        )
    }
    if (Build.VERSION.SDK_INT >= 31) {
        val exact = context.getSystemService<AlarmManager>()?.canScheduleExactAlarms() == true
        PermissionRow("Exact alarms", "Wakes the screen at exactly the scheduled time", exact) {
            context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$pkg")))
        }
    }
}

@Composable
private fun PermissionRow(title: String, subtitle: String, granted: Boolean, onGrant: () -> Unit) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        if (granted) Text("Allowed", color = MaterialTheme.colorScheme.primary)
        else Button(onClick = onGrant) { Text("Allow") }
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(20.dp))
    HorizontalDivider()
    Spacer(Modifier.height(12.dp))
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { o ->
                FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) })
            }
        }
    }
}

@Composable
private fun StepSlider(
    title: String,
    steps: List<Int>,
    value: Int,
    format: (Int) -> String,
    indexOf: (Int) -> Int = { v -> steps.indexOfFirst { it >= v }.let { if (it < 0) steps.lastIndex else it } },
    onChange: (Int) -> Unit,
) {
    val index = indexOf(value)
    var pos by remember(value) { mutableStateOf(index.toFloat()) }
    Column(Modifier.padding(vertical = 4.dp)) {
        Row {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(format(steps[pos.roundToInt()]))
        }
        Slider(
            value = pos,
            onValueChange = { pos = it },
            onValueChangeFinished = { onChange(steps[pos.roundToInt()]) },
            valueRange = 0f..steps.lastIndex.toFloat(),
            steps = (steps.size - 2).coerceAtLeast(0),
        )
    }
}

@Composable
private fun ValueSlider(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: (Float) -> String,
    onChange: (Float) -> Unit,
) {
    var v by remember(value) { mutableStateOf(value) }
    Column(Modifier.padding(vertical = 4.dp)) {
        Row {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(format(v))
        }
        Slider(value = v, onValueChange = { v = it }, onValueChangeFinished = { onChange(v) }, valueRange = range)
    }
}

@Composable
private fun TimeRow(title: String, minutes: Int, use24h: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        OutlinedButton(onClick = onClick) { Text(Schedule.formatMinutes(minutes, use24h)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(initialMinutes: Int, is24h: Boolean, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val state = rememberTimePickerState(initialMinutes / 60, initialMinutes % 60, is24h)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = { TimePicker(state = state) },
    )
}

private fun formatSeconds(s: Int): String = when {
    s < 60 -> "$s sec"
    s % 60 != 0 && s < 3600 -> "${s / 60} min ${s % 60} sec"
    s < 3600 -> "${s / 60} min"
    else -> "${s / 3600} hr"
}

