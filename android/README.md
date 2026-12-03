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

The home layout follows the iOS shelves and guest-history model. The Kotlin recommendation engine uses the iOS recency weights, channel and topic affinity, title words, watched-item exclusion and stable ordering. Related-video affinity applies only to actual related shelves supplied by a provider. The search suggestions come from local history and catalog titles. The toolbar's notifications panel shows local app activity such as catalog imports. Profile describes guest mode and the provider connection without signing users in to YouTube.

## Arabic fonts and source attribution

English, German, and Arabic are available in Settings. Arabic follows RTL navigation while keeping the player timeline left to right. When the licensed Alexandria Light and ExtraLight files are available, bundle `Alexandria-Light.ttf` and `Alexandria-ExtraLight.ttf` under `app/src/main/assets/fonts/` along with their copyright and SIL OFL notice. The checkout uses Android's system font when both files are absent.

This project carries the repository's GPL-3.0 license in [LICENSE](LICENSE). The launcher icon and wordmark are reused from the iOS asset catalog and the TV banner derives from that wordmark. AndroidX, Media3, Kotlin, and the Android build tools retain their upstream licenses.

## Architecture and provider decisions

- `ContentProvider` separates discovery, search and metadata; `PlaybackTarget` routes playback independently. The YouTube implementation uses the official Data API, OkHttp and typed JSON responses. Coil handles provider artwork. Direct Media3 streams use a separate OkHttp client with no provider credentials. Embedded and in-manifest subtitle tracks are exposed by the native Media3 controls where available.
- The SQLite v4 migration assigns durable UUIDs to folders and saved entries without changing numeric keys or foreign keys. A move retains the entry UUID when the destination does not already contain the video. Periodic maintenance prunes history and expires provider metadata independently of reads. Playback checkpoints update the history row directly; the library refreshes when the player closes or the user navigates back to it.
- **Room evaluation.** Room is a reasonable successor for schema validation, observable queries, and migration testing. The current schema uses SQLite defaults, indexes and cascades that Room would validate on open. Before switching, export the matching Room schema, map the exact columns, defaults and indexes, add explicit migrations for installed versions, and run Android instrumentation using real v1–v4 fixtures. Never use destructive fallback. The existing SQLite helper stays in use until the conversion can be tested on Android.
- **NewPipeExtractor evaluation.** It is a JVM-oriented extractor, so Java/Kotlin interoperability is plausible. That is separate from verifying a particular release's Android API level, transitive dependencies, and runtime behavior. Its GPLv3-family licensing and notices should be verified at the exact pinned release before distribution. It needs regular extractor maintenance and regression tests as provider responses change. Its unofficial YouTube extraction path would introduce policy and playback-protection concerns. It is not a dependency, and the app continues to use the Data API, official embedding, and official TV playback. No private iOS credentials or protection-handling code is reused.
- `LibrarySyncSource.portableSnapshot()` exposes stable folder/entry UUIDs and video identifiers without URL credentials or a network transport. A future adapter must map each device's root, negotiate authorization, and implement import conflicts and deletion tracking. No network sync, NAS discovery, or private backend runs today.

## Distribution checklist

The Android project retains this repository's GPL-3.0 license and original branding attribution. For distributed APKs, include the applicable license and copyright notices and provide the corresponding source for the distributed revision, including build scripts. Preserve the licenses and notices of the resolved third-party artifacts, including AndroidX, Media3, Coil, OkHttp and Kotlin libraries. Verify the resolved dependency notices before publishing a release. The offline source review did not resolve or audit binary artifacts, and does not establish compliance for a future external provider.
