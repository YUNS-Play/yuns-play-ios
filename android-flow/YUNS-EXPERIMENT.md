# YUNS Play Android experiment

- Upstream: https://github.com/Flow-Tube/Flow
- Baseline: `v3.0.5`, commit `429cc09ee09b414208dccc4dc6c97b0519354487`
- Tag archive SHA-256: `0a652147fed22fdaa076812e2af3c31017849ce29419bf140ac6b38cee6f9216`
- Experimental package: `com.yuns.play.android.experimental`
- Modified for YUNS Play on 2026-12-03. See the upstream `License` and notices.

The experiment preserves the upstream phone/tablet and TV entry points, Media3 player,
Room library, and local profiles. The YUNS integration adds branding and navigation,
an external YouTube entry point, and an Android-only build workflow. It uses its own
Android sandbox. It does not import, update, or read the existing YUNS application database.
My List opens the Flow video playlists. Nested folders and transfer from YUNS SQLite v4
need a dedicated schema and migration.

## Network access

The manifest declares Android's INTERNET permission for the experimental build. CI verifies
that it survives manifest merging. This restores outbound HTTPS access for the existing
provider code. It does not change YouTube's supported interfaces or establish that a given
upstream provider is authorized. The Home button can open the official YouTube app or
delegate to a capable browser. No YUNS backend or NAS is configured.

Before any network-enabled build is distributed, audit provider entry points and
transitive dependencies, run a permission and endpoint review, and approve a provider
that uses supported, authorized interfaces. Do not copy upstream credentials. The
FOSS flavor omits the upstream in-app updater and Discord integration.
The experimental build also leaves Last.fm credential fields empty and removes the explicit
Google API key literals from the imported application source. Resolved dependency binaries
still need a separate distribution audit.

## Build

The APK stores its DEX files uncompressed so ART can map them directly. On the Pixel 8
emulator, the prior compressed Debug APK hit an Android startup ANR while ART was inflating DEX.

Use JDK 21, Android SDK Platforms 37.0 and 37.1, AGP's Build Tools 36.0.0,
Build Tools 37.0.0 for APK verification, and the checked-in Gradle 9.6.1
wrapper. The pinned source uses AGP 9.3.1, Kotlin 2.4.10, Media3 1.11.0, Room 2.8.4,
and NewPipeExtractor v0.26.5. From this directory on Windows:

```powershell
.\gradlew.bat :app:assembleFossDebug
.\gradlew.bat :app:lintFossDebug :app:testFossDebugUnitTest
```

The universal debug APK is under `app/build/outputs/apk/foss/debug/`. The GitHub Actions
workflow publishes it as `yuns-play-flow-experimental` after inspecting the package,
signature, TV launcher entry, ABI set and permissions. Debug signing is for installation
and testing. Another build's debug certificate may require a separate installation.

For permanent release signing, the upstream Gradle configuration expects an authorized
`release.keystore` supplied at build time and corresponding signing inputs. Provision this
only with explicit approval in a protected release job. Keep the signer and application ID
stable and increase versionCode for updates. Release builds should fail closed if the signer
is missing or its fingerprint differs. The current workflow uses no release signing secrets.

## Upstream integration and redistribution

Use the exact upstream tag as the comparison base when reviewing a new version. Keep
branding, navigation, provider restrictions and CI changes separately reviewable. The
bundled upstream CI examples under this directory are reference material. The repository
root workflow is the YUNS build entry point.

For redistribution, provide the GPLv3 Corresponding Source for the exact APK, retaining
upstream copyright, license and notices. Inventory resolved third-party libraries and
included assets per variant and keep their required notices with the distribution. Apply
the same review to assets added to a public source release. No Alexandria files are bundled
in this experiment.
