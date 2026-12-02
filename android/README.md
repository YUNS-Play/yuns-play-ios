# YUNS Play for Android and TV

This independent Kotlin project uses Jetpack Compose, Media3, and SQLite. A single APK includes phone/tablet and Android TV/Google TV launcher entries. The TV screen presents focusable navigation, catalog cards, and folder controls. The Media3 player handles playback with touch, keyboard, or a TV remote.

## Install a debug APK

Build with JDK 17, Gradle 8.11.1, Android SDK Platform 35, and Build Tools 35.0.0 from the repository root:

```sh
gradle -p android :app:lintDebug :app:assembleDebug
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```

The independent **Build Android APK** GitHub Actions workflow publishes the debug APK as `yuns-play-android-and-tv`. Device support begins at Android 6. Picture-in-picture is offered on compatible phones and tablets running Android 8 or later. These builds do not use the iOS signing or deployment workflow.

## Authorized content

Guest mode starts with an empty catalog. For YouTube, enter and save your own key under **Settings → YouTube connection**. Use a Google Cloud project with YouTube Data API v3 enabled and restrict the key to that API. Android Keystore encrypts the saved configuration on the device. The key can be removed in Settings and is not included in the repository or APK. Home loads popular videos automatically with a configured key, reuses fresh results for 15 minutes, and can display a cached feed for up to seven days when the service is unreachable. Use the toolbar search to query YouTube or filter the local catalog. Search and channel browsing are paginated and consume the project's YouTube API quota.

Android uses the public Data API for metadata and thumbnails. Its recommendations rank local candidates and recent online results on the device using watch history, channels, and categories. My List saves video references. Stored provider metadata is discarded after 29 days when the library is next opened; the video reference remains.

Phones and tablets use the official YouTube iframe player when the provider permits embedding. Watched position comes from the embedded player. YouTube playback stops when the activity leaves the foreground. Android TV and Google TV open the official YouTube app when installed, with a browser fallback. YUNS Play cannot observe watch progress from that external player. Account-specific feeds, subscriptions, and remote playlists require a separately authorized OAuth integration. The iOS internal API clients, signature handling, and stream resolvers were not ported. YouTube playback does not use Media3, custom track selection, background playback, or YUNS Play picture-in-picture.

For other providers, use **Library → Add media** or **Import catalog**. Add a direct HTTPS media URL you are authorized to play, or import a UTF-8 JSON file from the system file picker:

```json
[
  {
    "url": "https://media.example.org/my-authorized-video.m3u8",
    "title": "My video",
    "channel": "My channel",
    "category": "Tutorials"
  }
]
```

The URL is required. Title, channel, and category are optional. The example domain is a placeholder. Media3 supports compatible progressive media, HLS, and DASH streams. Prefer URLs with media extensions when the manifest format cannot be inferred. The quality menu caps resolution when video tracks are available. Recognized YouTube watch, Shorts, and live links use the provider player. Other site page links, provider logins, and DRM license servers have no integration in this build.

Direct Media3 streams can continue through the MediaSession when leaving the app. Use the Android media controls to pause them. Watch progress, the catalog, and folder references are local. My List does not download the media. Avoid storing private signed URLs in catalogs you intend to share.

The home layout follows the iOS section shelves and guest-history model. The same separation between feed metadata, playback, and local state is maintained in Android. The toolbar's notifications panel shows local app activity such as catalog imports; it does not subscribe to remote notifications. Profile describes guest mode and the provider connection without signing users in to YouTube.

## Arabic fonts and source attribution

English, German, and Arabic are available in Settings. Arabic follows RTL navigation while keeping the player timeline left to right. When the licensed Alexandria Light and ExtraLight files are available, bundle `Alexandria-Light.ttf` and `Alexandria-ExtraLight.ttf` under `app/src/main/assets/fonts/` along with their copyright and SIL OFL notice. The checkout uses Android's system font when both files are absent.

This project carries the repository's GPL-3.0 license in [LICENSE](LICENSE). The launcher icon and wordmark are reused from the iOS asset catalog and the TV banner derives from that wordmark. AndroidX, Media3, Kotlin, and the Android build tools retain their upstream licenses.

## Future synchronization

`LibrarySyncSource` exposes a consistent snapshot of catalog items, watch history, folders, and saved references independently of the SQLite implementation. No network sync or NAS discovery runs. Any future Synology adapter must add opt-in authorization, stable cross-device folder identifiers, conflict handling, and deletion tracking before exchanging snapshots.
