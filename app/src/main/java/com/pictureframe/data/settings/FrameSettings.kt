package com.pictureframe.data.settings

enum class SlideOrder(val label: String) { SHUFFLE("Shuffle"), NAME("Name"), DATE("Date") }

enum class OverlayPosition(val label: String) {
    TOP_START("Top left"), TOP_END("Top right"),
    BOTTOM_START("Bottom left"), BOTTOM_CENTER("Bottom center"), BOTTOM_END("Bottom right"),
}

enum class PhotoDisplay(val label: String, val description: String) {
    FIT("Fit", "Whole photo, centered"),
    CROP("Crop", "Fills the screen, centered"),
    PAN("Pan", "Fills the screen and drifts slowly across the photo"),
    ZOOM("Zoom", "Fills the screen with a slow zoom in"),
    FOCUS("Focus", "Fills the screen, centered on faces"),
}

enum class OverlaySize(val label: String) { S("S"), M("M"), L("L") }

enum class DatePreset(val label: String, val clockPattern: String, val photoPattern: String) {
    LONG("Friday, December 18", "EEEE, MMMM d", "MMMM d, yyyy"),
    MEDIUM("Fri, Dec 18", "EEE, MMM d", "MMM d, yyyy"),
    NUMERIC("12/18/2026", "M/d/yyyy", "M/d/yyyy"),
    ISO("2026-12-18", "yyyy-MM-dd", "yyyy-MM-dd"),
}

data class HiddenPhoto(val id: String, val path: String) {
    fun encode() = "$id|$path"

    companion object {
        fun decode(s: String): HiddenPhoto? {
            val i = s.indexOf('|')
            return if (i <= 0) null else HiddenPhoto(s.substring(0, i), s.substring(i + 1))
        }
    }
}

data class FrameSettings(
    // Source
    val folderPath: String? = null,
    val folderDisplay: String? = null,
    val includeSubfolders: Boolean = false,
    // Slideshow
    val order: SlideOrder = SlideOrder.SHUFFLE,
    val intervalSeconds: Int = 30,
    val playVideos: Boolean = true,
    val muteVideos: Boolean = true,
    /** Longest a video plays before the slideshow moves on; 0 = the whole video. */
    val maxVideoSeconds: Int = 0,
    // Overlay
    val overlayEnabled: Boolean = false,
    val showClock: Boolean = true,
    val showPhotoDate: Boolean = true,
    val showLocation: Boolean = true,
    val overlayPosition: OverlayPosition = OverlayPosition.BOTTOM_START,
    val overlaySize: OverlaySize = OverlaySize.M,
    val overlayOpacity: Float = 0.9f,
    val use24h: Boolean = false,
    val datePreset: DatePreset = DatePreset.LONG,
    // Display
    val photoDisplay: PhotoDisplay = PhotoDisplay.FIT,
    val blurBackground: Boolean = true,
    val brightness: Float = -1f, // -1 = system
    // Schedule (minutes from midnight)
    val scheduleEnabled: Boolean = false,
    val onMinutes: Int = 7 * 60,
    val offMinutes: Int = 23 * 60,
    val weekendScheduleEnabled: Boolean = false,
    val weekendOnMinutes: Int = 8 * 60,
    val weekendOffMinutes: Int = 23 * 60 + 30,
    val autoStartOnBoot: Boolean = true,
    // Storage / refresh
    val offlineMode: Boolean = false,
    val pollMinutes: Int = 15,
    val hidden: Set<HiddenPhoto> = emptySet(),
) {
    val hiddenIds: Set<String> get() = hidden.mapTo(HashSet()) { it.id }

    fun scheduleSignature() = listOf(
        scheduleEnabled, onMinutes, offMinutes,
        weekendScheduleEnabled, weekendOnMinutes, weekendOffMinutes,
    )
}
