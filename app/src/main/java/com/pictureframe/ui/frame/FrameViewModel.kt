package com.pictureframe.ui.frame

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pictureframe.data.dropbox.CursorResetException
import com.pictureframe.container
import com.pictureframe.data.dropbox.MediaKind
import com.pictureframe.data.dropbox.RemoteFile
import com.pictureframe.data.media.LibraryBuilder
import com.pictureframe.data.media.MediaItem
import com.pictureframe.data.media.PhotoInfo
import com.pictureframe.data.media.Playlist
import com.pictureframe.data.settings.FrameSettings
import com.pictureframe.data.settings.HiddenPhoto
import com.pictureframe.image.LoadedImage
import com.pictureframe.schedule.Schedule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/** What is on screen. [serial] is unique per showing so stale video callbacks are ignored. */
data class Slide(
    val serial: Long,
    val item: MediaItem,
    val image: LoadedImage?,
    val videoUri: String?,
)

data class FrameUiState(
    val slide: Slide? = null,
    val info: PhotoInfo? = null,
    val paused: Boolean = false,
    val controlsVisible: Boolean = false,
    val offline: Boolean = false,
    val loading: Boolean = true,
    val empty: Boolean = false,
    val error: String? = null,
    /** Why the last photo or video failed to load, shown when nothing can be displayed. */
    val loadError: String? = null,
    val sleeping: Boolean = false,
    val wakeAt: LocalDateTime? = null,
    val itemCount: Int = 0,
)

class FrameViewModel(app: Application) : AndroidViewModel(app) {
    private val c = app.container

    private val _state = MutableStateFlow(FrameUiState())
    val state: StateFlow<FrameUiState> = _state.asStateFlow()

    private var settings = FrameSettings()
    private var source: Pair<String, Boolean>? = null
    private val files = LinkedHashMap<String, RemoteFile>()
    private var items: List<MediaItem> = emptyList()
    private val playlist = Playlist()
    private var cursor: String? = null
    private var active = false
    private var serial = 0L
    private var failures = 0
    private var wakeOverrideUntil: LocalDateTime? = null
    /** Serial of a video the user scrubbed; it then plays to its end, ignoring the length cap. */
    private var scrubbedSerial = -1L
    private val links = HashMap<String, Pair<String, Long>>()

    private var libraryJob: Job? = null
    private var showJob: Job? = null
    private var advanceJob: Job? = null
    private var controlsJob: Job? = null
    private var infoJob: Job? = null
    private var prefetchJob: Job? = null

    private val sourceKey get() = source?.let { "${it.first}|${it.second}" }

    init {
        viewModelScope.launch { c.settings.flow.collect { onSettings(it) } }
        // A different cloud drive: drop links and listings from the old one.
        viewModelScope.launch { c.accounts.provider.drop(1).collect { reload() } }
        viewModelScope.launch {
            while (isActive) {
                updateSleeping()
                delay(30_000)
            }
        }
    }

    // ---- Public actions -------------------------------------------------------------------

    fun setActive(value: Boolean) {
        if (active == value) return
        active = value
        if (!value) {
            advanceJob?.cancel()
        } else {
            val slide = _state.value.slide
            if (slide != null) scheduleAdvance(slide) else if (playlist.size > 0) next()
        }
    }

    fun next() = advance(forward = true)
    fun previous() = advance(forward = false)

    fun onTap() {
        togglePause()
        showControls()
    }

    fun togglePause() {
        val paused = !_state.value.paused
        _state.update { it.copy(paused = paused) }
        if (paused) advanceJob?.cancel() else _state.value.slide?.let { scheduleAdvance(it) }
    }

    fun showControls() {
        _state.update { it.copy(controlsVisible = true) }
        controlsJob?.cancel()
        controlsJob = viewModelScope.launch {
            delay(CONTROLS_MS)
            _state.update { it.copy(controlsVisible = false) }
        }
    }

    fun hideCurrent() {
        val item = _state.value.slide?.item ?: return
        viewModelScope.launch {
            c.settings.update { it.copy(hidden = it.hidden + HiddenPhoto(item.id, item.displayPath)) }
        }
        showControls()
    }

    /** User dragged the seek bar: keep controls up and let the video run to its end. */
    fun onVideoScrubbed(serial: Long) {
        if (_state.value.slide?.serial != serial) return
        scrubbedSerial = serial
        showControls()
        _state.value.slide?.let { scheduleAdvance(it) }
    }

    fun onVideoEnded(serial: Long) {
        if (_state.value.slide?.serial == serial && isRunning()) next()
    }

    fun onVideoError(serial: Long) {
        if (_state.value.slide?.serial == serial) {
            links.remove(_state.value.slide?.item?.path)
            if (isRunning()) next()
        }
    }

    /** Manual wake during off-hours; lasts until the next scheduled "off". */
    fun wakeNow() {
        val now = LocalDateTime.now()
        wakeOverrideUntil = Schedule.nextSleep(settings, now) ?: now.plusHours(12)
        updateSleeping()
    }

    fun onScheduledWake() {
        wakeOverrideUntil = null
        updateSleeping()
    }

    /** Full re-list from Dropbox without blanking the screen. */
    fun refreshNow() {
        val src = source ?: return
        viewModelScope.launch {
            runCatching { fullList(src) }.onFailure { e ->
                if (e is CancellationException) throw e
                _state.update { it.copy(offline = isNetworkError(e)) }
            }
        }
    }

    // ---- Settings / library ---------------------------------------------------------------

    private fun onSettings(new: FrameSettings) {
        val old = settings
        settings = new
        val newSource = new.folderPath?.let { it to new.includeSubfolders }
        if (newSource != source) {
            source = newSource
            reload()
        } else {
            if (old.order != new.order || old.hidden != new.hidden || old.playVideos != new.playVideos) {
                rebuildPlaylist()
            }
            if (!old.offlineMode && new.offlineMode) startOfflineSync()
            if (old.intervalSeconds != new.intervalSeconds || old.maxVideoSeconds != new.maxVideoSeconds) {
                _state.value.slide?.let { scheduleAdvance(it) }
            }
            if (old.overlayEnabled != new.overlayEnabled || old.showPhotoDate != new.showPhotoDate ||
                old.showLocation != new.showLocation
            ) {
                _state.value.slide?.let { loadInfo(it) }
            }
            if (old.pollMinutes != new.pollMinutes) startLibrary(initial = false)
        }
        updateSleeping()
    }

    private fun reload() {
        showJob?.cancel(); advanceJob?.cancel(); infoJob?.cancel(); prefetchJob?.cancel()
        files.clear(); items = emptyList(); cursor = null; links.clear()
        if (source == null) {
            libraryJob?.cancel()
            _state.update { FrameUiState(loading = false, sleeping = it.sleeping) }
            return
        }
        _state.update { FrameUiState(loading = true, sleeping = it.sleeping, paused = it.paused) }
        startLibrary(initial = true)
    }

    /** Initial listing (with retry and Offline Mode fallback), then polling for changes. */
    private fun startLibrary(initial: Boolean) {
        val src = source ?: return
        libraryJob?.cancel()
        libraryJob = viewModelScope.launch {
            if (initial) {
                var backoff = 5_000L
                var usedManifest = false
                while (isActive) {
                    try {
                        fullList(src)
                        break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (!usedManifest && settings.offlineMode) {
                            usedManifest = true
                            sourceKey?.let { key -> c.offline.manifest(key) }?.let { setItems(it) }
                        }
                        _state.update { it.copy(offline = isNetworkError(e), loading = false, error = e.message) }
                        delay(backoff)
                        backoff = (backoff * 2).coerceAtMost(5 * 60_000L)
                    }
                }
                if (settings.offlineMode) startOfflineSync()
            }
            while (isActive) {
                delay(settings.pollMinutes * 60_000L)
                poll(src)
            }
        }
    }

    private suspend fun fullList(src: Pair<String, Boolean>) {
        val snap = c.source.listMedia(src.first, src.second)
        files.clear()
        snap.files.forEach { files[it.path] = it }
        cursor = snap.cursor
        _state.update { it.copy(offline = false, error = null) }
        setItems(LibraryBuilder.build(files.values))
    }

    private suspend fun poll(src: Pair<String, Boolean>) {
        val cur = cursor ?: return fullListQuietly(src)
        try {
            val ch = c.source.changes(cur)
            cursor = ch.cursor
            _state.update { it.copy(offline = false, error = null) }
            if (ch.upserts.isEmpty() && ch.deletedPaths.isEmpty()) return
            ch.deletedPaths.forEach { dead ->
                files.keys.removeAll { it == dead || it.startsWith("$dead/") }
            }
            ch.upserts.forEach { files[it.path] = it }
            setItems(LibraryBuilder.build(files.values))
            if (settings.offlineMode) startOfflineSync()
        } catch (e: CursorResetException) {
            fullListQuietly(src)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(offline = isNetworkError(e)) }
        }
    }

    private suspend fun fullListQuietly(src: Pair<String, Boolean>) {
        try {
            fullList(src)
            if (settings.offlineMode) startOfflineSync()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(offline = isNetworkError(e)) }
        }
    }

    private fun setItems(newItems: List<MediaItem>) {
        items = newItems
        rebuildPlaylist()
    }

    private fun visibleItems(): List<MediaItem> {
        val hidden = settings.hiddenIds
        return items.filter { it.id !in hidden && (settings.playVideos || it.kind != MediaKind.VIDEO) }
    }

    private fun rebuildPlaylist() {
        val visible = visibleItems()
        val current = _state.value.slide?.item
        playlist.rebuild(visible, settings.order, current)
        _state.update { it.copy(itemCount = visible.size, empty = visible.isEmpty(), loading = false) }
        if (visible.isEmpty()) {
            showJob?.cancel(); advanceJob?.cancel()
            _state.update { it.copy(slide = null, info = null) }
        } else if (current == null || visible.none { it.id == current.id }) {
            next()
        }
    }

    private fun startOfflineSync() {
        val key = sourceKey ?: return
        val visible = visibleItems()
        if (visible.isNotEmpty()) c.offline.startSync(visible, key)
    }

    // ---- Showing slides -------------------------------------------------------------------

    private fun advance(forward: Boolean) {
        val item = (if (forward) playlist.next() else playlist.previous()) ?: return
        show(item)
    }

    private fun show(item: MediaItem) {
        showJob?.cancel()
        advanceJob?.cancel()
        showJob = viewModelScope.launch {
            var failure: Exception? = null
            val image = try {
                c.images.load(item)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = e
                null
            }
            if (image == null && item.kind == MediaKind.IMAGE) return@launch onFailure(item, failure)

            val videoPath = if (item.kind == MediaKind.VIDEO) item.path else item.motionPath
            val uri = videoPath?.let { path ->
                try {
                    videoUri(path)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failure = e
                    null
                }
            }
            if (item.kind == MediaKind.VIDEO && uri == null) return@launch onFailure(item, failure)

            failures = 0
            val slide = Slide(++serial, item, image, uri)
            _state.update { it.copy(slide = slide, info = null, loading = false, loadError = null, offline = false) }
            scheduleAdvance(slide)
            loadInfo(slide)
            prefetch()
        }
    }

    private fun onFailure(item: MediaItem, error: Exception?) {
        failures++
        val message = "${item.name}: ${describe(error)}"
        android.util.Log.w("PictureFrame", "Load failed: $message", error)
        _state.update { it.copy(offline = isNetworkError(error), loading = false, loadError = message) }
        advanceJob?.cancel()
        advanceJob = viewModelScope.launch {
            delay(if (failures >= playlist.size.coerceAtLeast(1)) 30_000 else 1_500)
            if (isRunning()) next()
        }
    }

    private fun scheduleAdvance(slide: Slide) {
        advanceJob?.cancel()
        if (!isRunning()) return
        // Videos advance when playback ends (or at the length cap); the timeout is a safety net.
        val ms = when {
            slide.item.kind != MediaKind.VIDEO -> settings.intervalSeconds * 1000L
            settings.maxVideoSeconds > 0 && slide.serial != scrubbedSerial -> settings.maxVideoSeconds * 1000L
            else -> VIDEO_TIMEOUT_MS
        }
        advanceJob = viewModelScope.launch {
            delay(ms)
            next()
        }
    }

    private fun loadInfo(slide: Slide) {
        infoJob?.cancel()
        val s = settings
        if (!s.overlayEnabled || !(s.showPhotoDate || s.showLocation)) {
            _state.update { it.copy(info = null) }
            return
        }
        infoJob = viewModelScope.launch {
            val info = runCatching {
                c.metadata.resolve(slide.item, slide.image?.meta, wantPlace = s.showLocation)
            }.getOrNull()
            if (_state.value.slide?.serial == slide.serial) _state.update { it.copy(info = info) }
        }
    }

    private fun prefetch() {
        prefetchJob?.cancel()
        prefetchJob = viewModelScope.launch {
            for (item in playlist.peek(PREFETCH)) {
                try {
                    c.images.load(item)
                    val videoPath = if (item.kind == MediaKind.VIDEO) item.path else item.motionPath
                    if (videoPath != null) videoUri(videoPath)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Retried when the slide is actually shown.
                }
            }
        }
    }

    /** Offline file if saved, else a temporary link (streamed, never cached to disk). */
    private suspend fun videoUri(path: String): String {
        val saved = c.offline.videoFile(path)
        if (saved.exists()) return Uri.fromFile(saved).toString()
        val now = SystemClock.elapsedRealtime()
        links[path]?.let { (link, at) -> if (now - at < c.source.linkTtlMs) return link }
        return c.source.temporaryLink(path).also { links[path] = it to now }
    }

    // ---- Schedule -------------------------------------------------------------------------

    private fun updateSleeping() {
        val now = LocalDateTime.now()
        if (wakeOverrideUntil?.let { !now.isBefore(it) } == true) wakeOverrideUntil = null
        val sleeping = Schedule.isOff(settings, now) && wakeOverrideUntil == null
        val wakeAt = if (sleeping) Schedule.nextWake(settings, now) else null
        val was = _state.value.sleeping
        _state.update { it.copy(sleeping = sleeping, wakeAt = wakeAt) }
        if (sleeping && !was) {
            advanceJob?.cancel()
        } else if (!sleeping && was) {
            val slide = _state.value.slide
            if (slide != null) scheduleAdvance(slide) else if (playlist.size > 0) next()
        }
    }

    /** True only when the cloud drive couldn't be reached (no network, DNS, timeout), not for API errors. */
    private fun isNetworkError(e: Throwable?): Boolean =
        generateSequence(e) { it.cause }.take(5).any {
            it is java.net.UnknownHostException || it is java.net.SocketException ||
                it is java.net.SocketTimeoutException || it is javax.net.ssl.SSLException ||
                it is com.dropbox.core.NetworkIOException
        }

    private fun describe(e: Exception?): String = when (e) {
        null -> "unknown error"
        is com.dropbox.core.DbxException -> buildString {
            append(e.javaClass.simpleName)
            e.message?.takeIf { it.isNotBlank() }?.let { append(": ").append(it.take(300)) }
        }
        else -> "${e.javaClass.simpleName}: ${e.message.orEmpty().take(300)}"
    }

    private fun isRunning() = active && !_state.value.paused && !_state.value.sleeping

    private companion object {
        const val CONTROLS_MS = 5_000L
        const val PREFETCH = 2
        const val VIDEO_TIMEOUT_MS = 30 * 60_000L
    }
}
