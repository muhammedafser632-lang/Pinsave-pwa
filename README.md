# PinSave – Media Downloader

A modern native Android application built with **Kotlin**, **Jetpack Compose**, and **Material 3** that receives Pinterest links directly from the Android Share menu and saves legally accessible public images and videos to `Downloads/PinSave`.

## Key Features

- **Native Android Share Integration (`ACTION_SEND` & `ACTION_SEND_MULTIPLE`)**: Appears in the Android Share sheet for `text/plain` links. Supports `pin.it` short links, regional `pinterest.*` links, and multiple shared links queued safely without losing URLs on startup or rotation.
- **Legitimate Public Media Access**: Uses Pinterest's official public oEmbed endpoint (`oembed.json`), unauthenticated Open Graph metadata, and direct public media URLs (`pinimg.com` and HTTPS image/video files). Never bypasses login walls, private boards, or DRM.
- **Media Preview**: Shows verified thumbnail preview, media type badge (`IMAGE`/`VIDEO`), sanitized filename, quality & file size label, live download progress, and clear error actions (**Open in Pinterest**, **Copy Link**, **Retry**).
- **Scoped Storage Downloads (`MediaStore`)**: Saves verified image and video files directly to `Downloads/PinSave` on Android 10+ with zero broad storage permissions (`FileProvider` content URIs used on Android 7–9). Rejects HTML/non-media responses and prevents duplicate downloads.
- **Local Download History (Room)**: Filter by All, Images, or Videos; open files, share files via Android Share sheet, or delete history entries with confirmation dialogs.
- **Settings**: Light, Dark, and System theme selector (persisted via Jetpack DataStore), download folder info, Clear History control, Privacy & Security summary, and Authorized Media Access notice.
- **Free & Private**: No Firebase dependency, no paid APIs, no backend server, no account registration, no ads, and no tracking.

## Project Structure

- `app/src/main/AndroidManifest.xml` — Least-privilege permissions, `singleTop`, `ACTION_SEND` / `ACTION_SEND_MULTIPLE` intent filters, and scoped `FileProvider`.
- `app/src/main/java/com/example/MainActivity.kt` — Edge-to-edge host handling `onCreate` and `onNewIntent` share links safely.
- `app/src/main/java/com/example/data/network/`
  - `UrlValidator.kt` — Multi-URL extraction, allowlisted host validation, private/local IP blocking, MIME allowlisting, filename sanitization.
  - `SafeHttpClientFactory.kt` — OkHttp client with public-only DNS filtering and disabled automatic redirects.
  - `MediaResolutionService.kt` — `MediaResolutionService` interface + `PinterestMediaResolver`.
  - `MediaFileDownloader.kt` — `MediaFileDownloader` interface + `MediaStoreDownloader`.
- `app/src/main/java/com/example/data/local/` — Room database (`DownloadRecord`, `DownloadHistoryDao`, `PinSaveDatabase`, `DownloadHistoryRepository`) and DataStore (`ThemePreferencesRepository`).
- `app/src/main/java/com/example/ui/` — Material 3 White & Deep Navy theme (`Plus Jakarta Sans` + `JetBrains Mono`), `PinSaveViewModel`, reusable components, and `HomeScreen`, `HistoryScreen`, `SettingsScreen`.

## Building a Debug APK

1. Open this project folder in **Android Studio** (JDK 11+ / Gradle wrapper included).
2. Let Gradle sync project dependencies.
3. Build via terminal or menu (**Build → Build Bundle(s) / APK(s) → Build APK(s)**):

```bash
./gradlew :app:assembleDebug
```

The generated debug APK is located at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Running Tests

Run the local JVM unit tests and Robolectric integration tests (no emulator required):

```bash
./gradlew :app:testDebugUnitTest
```

## Testing Android Share Integration on a Device

Install the debug APK and send a test share intent using `adb` (or share directly from the Pinterest app):

```bash
adb shell am start -a android.intent.action.SEND -t text/plain \
  --es android.intent.extra.TEXT "https://pin.it/YOUR_PUBLIC_PIN" \
  com.aistudio.pinsave.xkrqvn/com.example.MainActivity
```

## External Provider Note

Accessing private pins, login-protected boards, or authenticated high-bitrate video streams from Pinterest requires an **external authorized Pinterest API v5 provider / OAuth application** with user consent. To keep PinSave free, account-free, and keyless, it accesses only publicly available media metadata and direct public media URLs.
