# FinderX — macOS-Inspired File Manager for Android

FinderX is a privacy-first, open, full-featured Android file manager built with **Kotlin** and **Jetpack Compose (Material 3)**, styled after macOS Finder with original vector artwork, dual-pane browsing, archive management, built-in media/code/PDF/hex viewers, and built-in FTP + WebFS/WebDAV servers.

- **Zero ads, zero analytics, zero trackers, zero in-app purchases.** Every feature is unlocked from first launch.
- **minSdk 26 (Android 8.0)** • **targetSdk 34 (Android 14)** • **compileSdk 34**.

## Build on GitHub Actions

1. Push this repository to GitHub (or trigger **Actions → Build FinderX Android APK → Run workflow**).
2. Download the compiled `FinderX-debug.apk` and `FinderX-release.apk` from the workflow run's **Artifacts** section.
3. Push a version tag (`git tag v1.0.0 && git push origin v1.0.0`) to automatically create a GitHub Release with both APKs attached.

## Optional Release Signing Secrets

Go to **Repository Settings → Secrets and variables → Actions → New repository secret** and add:

| Secret Name | Description |
|---|---|
| `KEYSTORE_BASE64` | Base64-encoded `.keystore` file (`base64 -w 0 release.keystore`) |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Signing key alias |
| `KEY_PASSWORD` | Key password |

If omitted, the workflow automatically falls back to debug signing so CI builds always succeed.
