# FetchUp

A clean Android app for browsing and downloading files from GitHub Releases.

[**Download the latest APK**](https://github.com/Tombytee/FetchUp-Android/releases/latest)

## Features

- **Fetch releases** from any public repository using a URL or `owner/repository`, with one-tap paste
- **Release history** with notes, assets, file sizes and download counts
- **Smart APK detection** that recommends a build for your device's processor
- **Download manager** with progress, speed, pause, resume, retry and background downloads
- **Built-in updater** that verifies SHA-256 checksums before an update can be installed
- **Light, Dark and System themes** with a floating navigation bar

## Requirements

Android 8.0 or newer.

## Installation

1. Download the APK from the [Releases page](https://github.com/Tombytee/FetchUp-Android/releases/latest).
2. Open it and allow installation from your browser or file manager if Android asks.
3. Later updates can be installed from **Settings > Check for updates**.

## Building from source

Open the project in Android Studio (Ladybug or newer) with JDK 17 and Android SDK 35. The Gradle wrapper scripts are not included; to build from the command line, install Gradle 8.9 and run `gradle assembleDebug`.

## Releasing

Add these repository secrets under **Settings > Secrets and variables > Actions**:

| Secret | Value |
|---|---|
| `KEYSTORE_BASE64` | Base64-encoded keystore |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Key alias |
| `KEY_PASSWORD` | Key password |

Changes to the app or build files pushed to `main` are built, signed and published automatically. You can also run the **Release** workflow manually or push a tag such as `v1.2.0`.

Never commit the keystore or passwords. Keep a backup: updates must be signed with the same key.

## Known limitations

- Automatic update checks run when the app is opened, not in the background.
- GitHub limits anonymous API requests (about 60 per hour).
- The release history shows up to 30 recent releases.
