# Picture Frame

Android tablet app that plays a Dropbox or OneDrive folder as a digital picture frame. Kotlin and Jetpack Compose, minSdk 29.

## 1. Create the Dropbox app (one time)
1. Go to dropbox.com/developers/apps and click **Create app**
2. Choose **Scoped access**, then **Full Dropbox**, then pick a name
3. On the **Permissions** tab, enable these scopes and click Submit:
   - `account_info.read`
   - `files.metadata.read`
   - `files.content.read`
4. On the **Settings** tab, copy the **App key**. You don't need the app secret.

## 1b. Register the OneDrive app (optional)
1. Go to portal.azure.com > **Microsoft Entra ID** > **App registrations** > **New registration**
2. Supported account types: **Accounts in any organizational directory and personal Microsoft accounts**
3. Redirect URI: platform **Public client/native (mobile & desktop)**, value `com.pictureframe://oauth2redirect`
4. Click **Register** and copy the **Application (client) ID**
5. **API permissions** > **Add a permission** > **Microsoft Graph** > **Delegated**: `Files.Read`, `User.Read`, `offline_access`
6. No client secret is needed

Without a client ID the OneDrive button is hidden.

## 2. Build
Prerequisites: Android Studio, or JDK 17+ and the Android SDK (platform 37.1).

Create `local.properties` in the project root:
```
sdk.dir=/path/to/Android/sdk
DROPBOX_APP_KEY=your_app_key
ONEDRIVE_CLIENT_ID=your_client_id
```

```bash
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`. It is signed with the debug key, which is fine for sideloading.

## 3. Install
```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```
You can also copy the APK to the tablet and open it there. This requires allowing installs from unknown sources.

## 4. Tablet setup
- **App permissions:** in the app, open Settings > Permissions and allow each of:
  - Display over other apps
  - Unrestricted battery
  - Exact alarms
- **Screen lock:** set to None or Swipe, so the frame can show itself after waking
- **Screen timeout:** 1 to 2 minutes. The frame keeps the screen on while it plays; at night it relies on this timeout to turn the screen off.
- **"Turn screen on":** on Android 14+, if Settings > Apps > Special app access lists this, allow it for Picture Frame

## Usage
- Tap: pause or resume, and show the controls for 5 seconds
- Controls:
  - Previous
  - Play/Pause
  - Skip
  - Hide photo
  - Settings (top right)
- Swipe left or right: next or previous slide
- Folder picker: the search icon finds folders by name inside the current folder (or all of Dropbox from the top level)
- If the app crashes, the next launch shows the error with a "Copy and close" button
- During off-hours, tap the black screen to see the wake time or wake it now

## Privacy and storage
- Photos are fetched as screen-sized JPEG thumbnails into RAM, with an LRU cache of about 5–10 images
- Videos stream from Dropbox temporary links with no disk cache
- Offline Mode (off by default) saves the folder to app-private storage. Turning it off deletes those files.
- The refresh token is encrypted with an Android Keystore key
- Backup and device transfer are disabled

## Layout
```
app/src/main/java/com/pictureframe/
  data/auth        OAuth PKCE sign-in, encrypted token storage
  data/dropbox     Dropbox API calls, models
  data/media       Library build (Live Photo pairing), playlist, EXIF/geocoding
  data/offline     Opt-in offline copies
  data/settings    DataStore-backed settings
  image            In-memory loader, blurred backdrop
  schedule         On/off hours, wake alarm, boot receiver
  ui/              Compose screens and view models
```

## Releases
Pushing a `v*` tag builds the APK on GitHub Actions and attaches it to a GitHub release.

One-time setup: add these repository secrets (Settings > Secrets and variables > Actions):
- `DROPBOX_APP_KEY`
- `ONEDRIVE_CLIENT_ID` (optional; enables OneDrive)
- `SIGNING_KEYSTORE_BASE64` (output of `base64 -w0 your.jks`)
- `SIGNING_KEYSTORE_PASSWORD`
- `SIGNING_KEY_ALIAS`
- `SIGNING_KEY_PASSWORD` (optional; defaults to the keystore password)

Release APKs are signed with this permanent key, so each release installs over the previous one (and works with Obtainium). Local builds without these values use the debug key and can't update a release install.

```bash
git tag v1.0.1
```

```bash
git push origin v1.0.1
```

## Tests
```bash
./gradlew testDebugUnitTest
```
Includes Robolectric tests that run the real `MainActivity`, screens and view models on the JVM against a fake Dropbox (`app/src/test/.../FakeSource.kt`): pick a folder, play, skip, settings, videos, and folder search. Robolectric downloads Android framework jars from Maven Central on first run.
