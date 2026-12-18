# Dropbox Picture Frame — Android Tablet App Spec

## 1. Overview
Native Android tablet app that signs in to Dropbox, lets the user pick a folder, and plays it as a full-screen digital picture frame. Photos are not saved to the device unless the user turns on Offline Mode.

## 2. Platform
- Language/UI: Kotlin, Jetpack Compose
- Target device: C5Pro tablet, current Android
- minSdk 29 (Android 10), targetSdk latest
- Orientation: landscape primary, portrait supported
- Distribution: sideloaded APK, no Play Store

## 3. Dropbox Integration
- App registration: dropbox.com/developers, Scoped access, Full Dropbox, development mode
- Scopes: account_info.read, files.metadata.read, files.content.read
- Auth: OAuth 2 PKCE via the Dropbox Android SDK, so no app secret is shipped
- Token storage: refresh token encrypted with Android Keystore; short-lived access token kept in memory
- Account support (v1): a single personal account (Basic/Plus/Family)
- Sign out: revokes the token and clears all local data
- Future: Business/Team folders (Path-Root header), shared-link folders, multiple accounts

## 4. Folder Selection
- Folder browser starting at the Dropbox root
- Shows subfolders, plus a count of images and videos in the current folder
- Select a folder, then tap Start
- Include subfolders: toggle, default OFF
- Supported images: JPG, PNG, HEIC, WEBP, GIF (first frame)
- Supported videos: MP4, MOV, M4V

## 5. Storage and Privacy
- Default: RAM only
  - Images fetched with get_thumbnail_v2 at screen resolution (e.g. 2048x1536); this also converts HEIC to JPEG
  - Custom in-memory loader (LRU), no disk cache
  - Videos streamed with files/get_temporary_link through Media3/ExoPlayer, with no disk cache
  - Prefetch the next 2 items into memory
- Offline Mode (opt-in toggle)
  - Downloads the selected folder to app-private storage
  - Shows storage used and a "Delete offline copies" button
  - Turning it off deletes all downloaded files
- Persisted data (no photos): settings, folder path, Dropbox cursor, list of hidden file IDs
- Excluded from Android backup

## 6. Slideshow
- Order: Shuffle, Name, or Date (Dropbox file date, which is usually the capture date for camera uploads)
- Shuffle: no repeats until every item has been shown
- Transition: crossfade, duration about 1s
- Interval: configurable, 5s to 1hr
- Video: plays its full length, muted by default with a toggle; Live Photo motion played when a paired .mov exists
- Fit: whole photo shown, with a blurred, darkened copy of the same photo filling the empty area
- EXIF orientation respected

## 7. Overlay
- Master toggle in settings, default OFF
- Items, each toggleable:
  - Clock + date
  - Photo date taken
  - Location (place name)
- Customization:
  - Position: each corner or bottom center
  - Size: S / M / L
  - Opacity
  - Clock format: 12h or 24h
  - Date format: presets
- Data sources:
  - Date taken and GPS from the media info returned with each thumbnail, falling back to EXIF from the first 256 KB of the file (fetched into memory)
  - Place name from the on-device Android Geocoder, cached in memory
- Burn-in protection: overlay shifts a few pixels each hour

## 8. Controls
- Swipe left/right: next or previous item
- Tap: pause or resume, and show the controls bar for 5s
- Controls bar (visible only while shown):
  - Settings cog
  - Pause/Play
  - Skip
  - Hide photo (excludes it from rotation; nothing is deleted from Dropbox)
- Settings includes a "Manage hidden photos" list where photos can be un-hidden

## 9. Refresh
- Polls for changes every N minutes (configurable, default 15)
- Uses the files/list_folder/continue cursor
- New items join the rotation; deleted items are removed
- Manual "Refresh now" button in settings

## 10. Screen and Power
- Keep screen on while the slideshow runs (FLAG_KEEP_SCREEN_ON)
- Schedule:
  - Configurable on/off hours, with optional per-weekday settings
  - Off hours: release the keep-on flag and turn the screen off
  - On hours: an exact alarm wakes the screen and relaunches the slideshow
- Auto-start: launches the slideshow after the tablet reboots (BOOT_COMPLETED)
- Display: immersive full-screen with system bars hidden
- Brightness: optional slider in the app

## 11. Settings
- Account: signed-in user, Sign out
- Source: change folder, include subfolders
- Slideshow: order, interval, mute video
- Display: overlay options, brightness
- Schedule: on/off hours, auto-start on boot
- Storage: offline mode, storage used, clear
- Refresh: poll interval, refresh now
- Hidden photos

## 12. Error Handling
- No network: keep looping the photos already in memory and show a small offline indicator; retry with backoff
- Token expired or revoked: show the sign-in screen
- Empty folder or no supported files: show a message and a "Change folder" button
- Rate limited (429): honor the Retry-After header

## 13. Tech Stack
- Dropbox SDK 8.0.2 (core + android)
- AGP 9.5, Kotlin 2.5, Compose BOM 2026.12
- Media3 ExoPlayer for video
- DataStore for preferences
- Coroutine loop for polling (the app is always in the foreground)
- AlarmManager for the screen schedule
- Manual dependency injection (AppContainer)

## 14. Setup Steps (User)
1. Create a Dropbox app: Scoped access, Full Dropbox
2. Enable the scopes listed in section 3
3. Copy the App key into local.properties as `DROPBOX_APP_KEY`
4. Build the APK and sideload it via USB or adb
5. On the tablet: Settings > Apps > Picture Frame:
   - Allow "Display over other apps" (needed for auto wake/launch on Android 14+)
   - Exempt the app from battery optimization

## 15. Open Risks
- Auto wake on schedule: Android 14+ restricts launching apps from the background. Mitigations are the "Display over other apps" permission or a full-screen intent. Needs testing on the C5Pro.
- A true power-off and power-on schedule needs root or a vendor feature. This app only turns the screen off and on.
- Media info is not always present (for example on old uploads); the EXIF fallback costs an extra ranged download into memory.
- Release build is not minified (APK is about 40 MB); acceptable for sideloading.
- Live Photos only work when Dropbox stored the paired video file.
