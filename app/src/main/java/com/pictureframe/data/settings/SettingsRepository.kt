package com.pictureframe.data.settings

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    val flow: Flow<FrameSettings> = context.dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { it.toSettings() }

    suspend fun current(): FrameSettings = flow.first()

    suspend fun update(transform: (FrameSettings) -> FrameSettings) {
        context.dataStore.edit { prefs ->
            val next = transform(prefs.toSettings())
            prefs.clear()
            next.writeTo(prefs)
        }
    }

    suspend fun reset() {
        context.dataStore.edit { it.clear() }
    }

    private object K {
        val folderPath = stringPreferencesKey("folder_path")
        val folderDisplay = stringPreferencesKey("folder_display")
        val includeSubfolders = booleanPreferencesKey("include_subfolders")
        val order = stringPreferencesKey("order")
        val interval = intPreferencesKey("interval_seconds")
        val playVideos = booleanPreferencesKey("play_videos")
        val muteVideos = booleanPreferencesKey("mute_videos")
        val maxVideoSeconds = intPreferencesKey("max_video_seconds")
        val overlayEnabled = booleanPreferencesKey("overlay_enabled")
        val showClock = booleanPreferencesKey("show_clock")
        val showPhotoDate = booleanPreferencesKey("show_photo_date")
        val showLocation = booleanPreferencesKey("show_location")
        val overlayPosition = stringPreferencesKey("overlay_position")
        val overlaySize = stringPreferencesKey("overlay_size")
        val overlayOpacity = floatPreferencesKey("overlay_opacity")
        val use24h = booleanPreferencesKey("use_24h")
        val datePreset = stringPreferencesKey("date_preset")
        val photoDisplay = stringPreferencesKey("photo_display")
        val blurBackground = booleanPreferencesKey("blur_background")
        val brightness = floatPreferencesKey("brightness")
        val scheduleEnabled = booleanPreferencesKey("schedule_enabled")
        val onMinutes = intPreferencesKey("on_minutes")
        val offMinutes = intPreferencesKey("off_minutes")
        val weekendEnabled = booleanPreferencesKey("weekend_enabled")
        val weekendOn = intPreferencesKey("weekend_on_minutes")
        val weekendOff = intPreferencesKey("weekend_off_minutes")
        val autoStart = booleanPreferencesKey("auto_start")
        val offlineMode = booleanPreferencesKey("offline_mode")
        val pollMinutes = intPreferencesKey("poll_minutes")
        val hidden = stringSetPreferencesKey("hidden")
    }

    private inline fun <reified E : Enum<E>> Preferences.enum(key: Preferences.Key<String>, default: E): E =
        this[key]?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default

    private fun Preferences.toSettings(): FrameSettings {
        val d = FrameSettings()
        return FrameSettings(
            folderPath = this[K.folderPath],
            folderDisplay = this[K.folderDisplay],
            includeSubfolders = this[K.includeSubfolders] ?: d.includeSubfolders,
            order = enum(K.order, d.order),
            intervalSeconds = this[K.interval] ?: d.intervalSeconds,
            playVideos = this[K.playVideos] ?: d.playVideos,
            muteVideos = this[K.muteVideos] ?: d.muteVideos,
            maxVideoSeconds = this[K.maxVideoSeconds] ?: d.maxVideoSeconds,
            overlayEnabled = this[K.overlayEnabled] ?: d.overlayEnabled,
            showClock = this[K.showClock] ?: d.showClock,
            showPhotoDate = this[K.showPhotoDate] ?: d.showPhotoDate,
            showLocation = this[K.showLocation] ?: d.showLocation,
            overlayPosition = enum(K.overlayPosition, d.overlayPosition),
            overlaySize = enum(K.overlaySize, d.overlaySize),
            overlayOpacity = this[K.overlayOpacity] ?: d.overlayOpacity,
            use24h = this[K.use24h] ?: d.use24h,
            datePreset = enum(K.datePreset, d.datePreset),
            photoDisplay = enum(K.photoDisplay, d.photoDisplay),
            blurBackground = this[K.blurBackground] ?: d.blurBackground,
            brightness = this[K.brightness] ?: d.brightness,
            scheduleEnabled = this[K.scheduleEnabled] ?: d.scheduleEnabled,
            onMinutes = this[K.onMinutes] ?: d.onMinutes,
            offMinutes = this[K.offMinutes] ?: d.offMinutes,
            weekendScheduleEnabled = this[K.weekendEnabled] ?: d.weekendScheduleEnabled,
            weekendOnMinutes = this[K.weekendOn] ?: d.weekendOnMinutes,
            weekendOffMinutes = this[K.weekendOff] ?: d.weekendOffMinutes,
            autoStartOnBoot = this[K.autoStart] ?: d.autoStartOnBoot,
            offlineMode = this[K.offlineMode] ?: d.offlineMode,
            pollMinutes = this[K.pollMinutes] ?: d.pollMinutes,
            hidden = this[K.hidden]?.mapNotNullTo(HashSet()) { HiddenPhoto.decode(it) } ?: emptySet(),
        )
    }

    private fun FrameSettings.writeTo(p: MutablePreferences) {
        folderPath?.let { p[K.folderPath] = it }
        folderDisplay?.let { p[K.folderDisplay] = it }
        p[K.includeSubfolders] = includeSubfolders
        p[K.order] = order.name
        p[K.interval] = intervalSeconds
        p[K.playVideos] = playVideos
        p[K.muteVideos] = muteVideos
        p[K.maxVideoSeconds] = maxVideoSeconds
        p[K.overlayEnabled] = overlayEnabled
        p[K.showClock] = showClock
        p[K.showPhotoDate] = showPhotoDate
        p[K.showLocation] = showLocation
        p[K.overlayPosition] = overlayPosition.name
        p[K.overlaySize] = overlaySize.name
        p[K.overlayOpacity] = overlayOpacity
        p[K.use24h] = use24h
        p[K.datePreset] = datePreset.name
        p[K.photoDisplay] = photoDisplay.name
        p[K.blurBackground] = blurBackground
        p[K.brightness] = brightness
        p[K.scheduleEnabled] = scheduleEnabled
        p[K.onMinutes] = onMinutes
        p[K.offMinutes] = offMinutes
        p[K.weekendEnabled] = weekendScheduleEnabled
        p[K.weekendOn] = weekendOnMinutes
        p[K.weekendOff] = weekendOffMinutes
        p[K.autoStart] = autoStartOnBoot
        p[K.offlineMode] = offlineMode
        p[K.pollMinutes] = pollMinutes
        p[K.hidden] = hidden.mapTo(HashSet()) { it.encode() }
    }
}
