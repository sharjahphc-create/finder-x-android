# FinderX — macOS-Inspired File Manager for Android

FinderX is a privacy-first, open, full-featured Android file manager built with **Kotlin** and **Jetpack Compose (Material 3)**, styled after macOS Finder with original vector artwork, dual-pane browsing, Android TV support, Wi-Fi Share with paired TV APK safety checks, archive management, built-in media/code/PDF/hex viewers, Explicit FTPS + WebFS/WebDAV servers, and optional OAuth 2.0 PKCE cloud storage connectors.

- **Zero ads, zero analytics, zero trackers, zero in-app purchases.** Every feature is unlocked from first launch.
- **minSdk 26 (Android 8.0)** • **targetSdk 34 (Android 14)** • **compileSdk 34**.

## Build & Test on GitHub Actions

1. Push this repository to GitHub (or trigger **Actions → Build FinderX Android APK → Run workflow**).
2. CI automatically bootstraps the Gradle 8.7 wrapper if needed, runs the pure-JVM JUnit 4 test suite (`./gradlew testDebugUnitTest`), publishes a JUnit test summary table to the workflow Job Summary, and uploads `FinderX-Unit-Test-Reports` (JUnit XML + HTML reports).
3. Download the compiled `FinderX-debug.apk` and `FinderX-release.apk` from the workflow run's **Artifacts** section (`FinderX-APKs`).
4. Push a version tag (`git tag v1.0.0 && git push origin v1.0.0`) to automatically create a GitHub Release with both APKs attached.

## Local Development, Gradle Wrapper & Unit Tests

- **Prerequisites:** JDK 17 (Temurin) and Android SDK 34.
- **Gradle Wrapper:** `gradlew` and `gradlew.bat` automatically bootstrap `gradle/wrapper/gradle-wrapper.jar` (Gradle 8.7) if `gradle` is installed locally, or run `gradle wrapper --gradle-version 8.7` once before building (Android Studio also generates it on sync).
- **Run unit tests:**
  ```bash
  ./gradlew testDebugUnitTest
  ```
  HTML test reports are generated at `app/build/reports/tests/testDebugUnitTest/index.html`.

## Optional Release Signing Secrets

Go to **Repository Settings → Secrets and variables → Actions → New repository secret** and add:

| Secret Name | Description |
|---|---|
| `KEYSTORE_BASE64` | Base64-encoded `.keystore` file (`base64 -w 0 release.keystore`) |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Signing key alias |
| `KEY_PASSWORD` | Key password |

If omitted, the workflow automatically falls back to debug signing so CI builds always succeed.

## Optional Cloud Storage Providers (Google Drive, Dropbox, OneDrive)

FinderX includes built-in OAuth 2.0 **PKCE (`S256`)** connectors for **Google Drive (v3)**, **Dropbox (v2)**, and **OneDrive (Microsoft Graph)**. Access and refresh tokens are stored exclusively on-device inside AES-256 encrypted preferences (`EncryptedSharedPreferences`).

- **Clean by default:** Any provider without a configured OAuth client ID is automatically hidden from the UI (no dead login buttons or mock stubs).
- **No client secrets required:** All three providers use native-app PKCE (`S256`), so only public OAuth client IDs are injected into `BuildConfig`.
- **Nextcloud / ownCloud:** Supported out-of-the-box via the built-in **WebDAV** client in **Network Connections** (no OAuth app registration required).

### 1. Register OAuth Redirect URIs

Create a native/mobile OAuth 2.0 application in each provider's developer console that you wish to enable:

| Provider | Developer Console | App / Client Type | Required Redirect URI |
|---|---|---|---|
| **Google Drive** | [Google Cloud Console → APIs & Services → Credentials](https://console.cloud.google.com/apis/credentials) | **Android** (enable **Custom URI scheme** in Advanced Settings) & enable **Google Drive API** | `com.finderx.app:/oauth/google` |
| **Dropbox** | [Dropbox App Console](https://www.dropbox.com/developers/apps) | **Scoped access** → Full Dropbox (permissions: `account_info.read`, `files.metadata.read`, `files.metadata.write`, `files.content.read`, `files.content.write`) | `com.finderx.app://oauth/dropbox` |
| **OneDrive** | [Microsoft Entra Admin Center → App registrations](https://entra.microsoft.com/) | **Mobile and desktop applications** (delegated Microsoft Graph permissions: `offline_access`, `User.Read`, `Files.ReadWrite`) | `com.finderx.app://oauth/onedrive` |

> **Google Drive tip:** If building a debug APK (`com.finderx.app.debug`), register your debug SHA-1 fingerprint on the Google Android OAuth client (or add a second Android OAuth client for release SHA-1).

### 2. Provide Client IDs for Local Builds

Add any combination of client IDs to `FinderX/local.properties` (which is git-ignored) or pass them as Gradle `-P` properties:

```properties
GOOGLE_DRIVE_CLIENT_ID=1234567890-abcdefg.apps.googleusercontent.com
DROPBOX_CLIENT_ID=your_dropbox_app_key
ONEDRIVE_CLIENT_ID=00000000-0000-0000-0000-000000000000
```

Or via command line:

```bash
./gradlew assembleDebug -PDROPBOX_CLIENT_ID=your_dropbox_app_key
```

### 3. Provide Client IDs for GitHub Actions CI Builds

Go to **Repository Settings → Secrets and variables → Actions → New repository secret** and add whichever providers you want enabled in CI APKs:

| Secret Name | Provider |
|---|---|
| `GOOGLE_DRIVE_CLIENT_ID` | Google Drive v3 |
| `DROPBOX_CLIENT_ID` | Dropbox v2 |
| `ONEDRIVE_CLIENT_ID` | OneDrive (Microsoft Graph) |

Unset secrets default to `""`, keeping unconfigured providers cleanly hidden in the built APK.
