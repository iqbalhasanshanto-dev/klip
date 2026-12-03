<div align="center">

<img src="design/Klip.svg" width="72" alt="Klip Logo" />

# Klip

**A lightweight, zero-cloud, open-source local clipboard sync app for macOS and Android.**

[![Latest Release](https://img.shields.io/github/v/release/iqbalhasanshanto-dev/klip?color=A9E9CC&label=release&style=flat-square)](https://github.com/iqbalhasanshanto-dev/klip/releases/latest)
[![macOS](https://img.shields.io/badge/macOS-14%2B%20(Apple%20Silicon)-1A1F1B?style=flat-square&logo=apple&logoColor=white)](https://github.com/iqbalhasanshanto-dev/klip/releases/latest/download/Klip-macOS.zip)
[![Android](https://img.shields.io/badge/Android-13%2B%20(SDK%2033--35)-1A1F1B?style=flat-square&logo=android&logoColor=A9E9CC)](https://github.com/iqbalhasanshanto-dev/klip/releases/latest/download/Klip-android.apk)
[![License: MIT](https://img.shields.io/badge/License-MIT-A9E9CC?style=flat-square)](LICENSE)

</div>

---

## Downloads & Releases

| Version | macOS (Apple Silicon) | Android (APK) | Release Notes |
| :--- | :--- | :--- | :--- |
| **Latest** | [Klip-macOS.zip](https://github.com/iqbalhasanshanto-dev/klip/releases/latest/download/Klip-macOS.zip) | [Klip-android.apk](https://github.com/iqbalhasanshanto-dev/klip/releases/latest/download/Klip-android.apk) | Always points to the newest GitHub Release |
| **v1.0.6** | [Klip-macOS.zip](https://github.com/iqbalhasanshanto-dev/klip/releases/download/v1.0.6/Klip-macOS.zip) | [Klip-android.apk](https://github.com/iqbalhasanshanto-dev/klip/releases/download/v1.0.6/Klip-android.apk) | Fix macOS image card/sidebar layout, Android screenshot sync, One UI READ_LOGS & browser APK update |
| **v1.0.5** | [Klip-macOS.zip](https://github.com/iqbalhasanshanto-dev/klip/releases/download/v1.0.5/Klip-macOS.zip) | [Klip-android.apk](https://github.com/iqbalhasanshanto-dev/klip/releases/download/v1.0.5/Klip-android.apk) | Remove Accessibility service for Play Protect compatibility |
| **v1.0.4** | [Klip-macOS.zip](https://github.com/iqbalhasanshanto-dev/klip/releases/download/v1.0.4/Klip-macOS.zip) | [Klip-android.apk](https://github.com/iqbalhasanshanto-dev/klip/releases/download/v1.0.4/Klip-android.apk) | Image/screenshot sync, zero-ADB auto-capture, adaptive icon & UI polish |
| **v1.0.3** | [Klip-macOS.zip](https://github.com/iqbalhasanshanto-dev/klip/releases/download/v1.0.3/Klip-macOS.zip) | [Klip-android.apk](https://github.com/iqbalhasanshanto-dev/klip/releases/download/v1.0.3/Klip-android.apk) | Signed release APK, self-replacing macOS updater, version display & Clear all button |
| **v1.0.2** | [Klip-macOS.zip](https://github.com/iqbalhasanshanto-dev/klip/releases/download/v1.0.2/Klip-macOS.zip) | [Klip-android.apk](https://github.com/iqbalhasanshanto-dev/klip/releases/download/v1.0.2/Klip-android.apk) | Klip geometric brand icons, in-app logos & pairing token clarity |
| **v1.0.1** | [Klip-macOS.zip](https://github.com/iqbalhasanshanto-dev/klip/releases/download/v1.0.1/Klip-macOS.zip) | [Klip-android.apk](https://github.com/iqbalhasanshanto-dev/klip/releases/download/v1.0.1/Klip-android.apk) | GitHub Releases CI/CD + in-app Update / Skip auto-updater |

> [!NOTE]
> When tagging a new `v*.*.*` release, add a row above so direct download links stay up to date.

---

## Features

- **Bidirectional Auto-Sync:** Copy plain text or a URL on your Mac and it appears on your Android clipboard automatically (and vice versa).
- **Direct In-App Copy:** Click or tap any entry in the history list to copy it straight to the local clipboard and sync it across.
- **8-Hour Rolling History:** Local clipboard history is retained for `8 hours` (`28,800s`) and automatically purged on every copy event, sync event, and UI open.
- **Plain Text & URLs Only:** Images, screenshots, and binary blobs are ignored so they never overwrite your text clipboard history.
- **SHA-256 Loop Prevention & Deduplication:** Tracks `lastReceivedRemoteHash` to prevent echo loops and bumps duplicate hashes to the top instead of creating duplicate rows.
- **In-App Auto-Updater:** Checks GitHub Releases at most once every 12 hours (plus a manual **Check for updates** button in **Settings**) with **Update** and **Skip this version** choices.

---

## Architecture & Protocol

Klip is built exclusively with native platform APIs (`Network.framework`, `CryptoKit`, `URLSession`, `java.net`, `HttpURLConnection`, `MessageDigest`)—zero cloud servers, zero telemetry, and zero heavy third-party libraries.

| Component | Details |
| :--- | :--- |
| **Discovery** | UDP broadcast on port `5051` every `5s` with `HMAC-SHA256(sharedToken, "<deviceId>:<timestampMs>")` (±60s skew); `15s` offline timeout |
| **Real-Time Sync** | Local HTTP + Server-Sent Events (SSE) on port `5050` (`/v1/health`, `/v1/events`, `/v1/clips`) + `?mode=poll` long-polling fallback |
| **Authentication** | `X-Klip-Token` header enforced on all port `5050` endpoints (`401 Unauthorized` on mismatch) |
| **Network Override** | Optional **Static / Tailscale IP override** (`<ip>:5050`) when UDP broadcast is blocked (e.g., mobile hotspots or Tailscale) |
| **Wire Schema** | `{ "id": "uuid", "text": "...", "hash": "sha256-hex", "sourceDevice": "...", "createdAt": 1764695283123 }` |

See [docs/protocol.md](docs/protocol.md) for the complete protocol and architecture specification.

---

## Quick Start

### 1. macOS (Apple Silicon, macOS 14+)
1. Download and unzip [Klip-macOS.zip](https://github.com/iqbalhasanshanto-dev/klip/releases/latest/download/Klip-macOS.zip), then drag `Klip.app` to `/Applications`.
2. Launch **Klip** (it runs in the menu bar with `LSUIElement = true` and no Dock icon).
3. Allow **Local Network** access when macOS prompts (or under **System Settings → Privacy & Security → Local Network**).
4. *(Optional)* Enable **Launch at login** in **Settings**.

### 2. Android (Android 13+ / Galaxy S24 Ultra)
1. Download and install [Klip-android.apk](https://github.com/iqbalhasanshanto-dev/klip/releases/latest/download/Klip-android.apk) and allow notifications so the foreground sync service stays active.
2. Set battery usage to **Unrestricted** (**Settings → Apps → Klip → Battery → Unrestricted**) so One UI does not sleep background sync.
3. Open **Settings** on both Mac and Android and set the same **Shared Auth Token (`X-Klip-Token`)**.

### 3. Phone → Mac Capture Options (Zero-ADB vs. 1-Line ADB)
Android 13+ restricts background `ClipboardManager` reads by default. Choose either workflow:
- **Zero-ADB Fallbacks (Out of the Box):**
  - **Quick Settings Tile (`Push to Mac`):** Swipe down Quick Settings and tap **Push to Mac** to sync your current clipboard immediately.
  - **Share Sheet (`Send to Klip`):** Select text or a link in any app → **Share** → **Send to Klip**.
  - **In-App Capture:** Opening Klip automatically captures your current clipboard, or tap `+` to paste & sync.
- **Optional Automatic Background Capture (One-Line ADB):**
  ```bash
  adb shell pm grant dev.klip.android android.permission.READ_LOGS
  ```

### 4. Static / Tailscale IP Override
If your Wi-Fi or mobile hotspot blocks UDP broadcast (`5051`), open **Devices** in Klip and enter your peer's LAN or Tailscale IP (e.g. `100.64.0.12` or `192.168.1.42:5050`) in **Static / Tailscale IP override**.

---

## Building from Source & Publishing Releases

<details>
<summary><strong>macOS (Swift Package Manager + App Bundle)</strong></summary>

```bash
# Build release binary and package mac/.build/dist/Klip.app
cd mac
./scripts/build-app.sh

# Run unit tests
DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer swift test
```

</details>

<details>
<summary><strong>Android (Gradle Kotlin DSL + Jetpack Compose)</strong></summary>

Requires JDK 17/21 and Android SDK 35:

```bash
cd android
./gradlew testDebugUnitTest assembleDebug

# Install onto connected device
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

</details>

<details>
<summary><strong>Publishing a GitHub Release & Optional Android Signing Secrets</strong></summary>

Push a semver tag to trigger [.github/workflows/release.yml](.github/workflows/release.yml), which builds `Klip-android.apk` and `Klip-macOS.zip` and attaches both to the GitHub Release:

```bash
git tag v1.0.1 && git push --tags
```

For seamless in-place APK updates on Android (matching signatures across releases), add these repository secrets under **GitHub → Settings → Secrets and variables → Actions**:
- `KEYSTORE_BASE64`: Base64-encoded `.jks` / `.keystore` file (`base64 -i release.keystore | pbcopy`)
- `KEYSTORE_PASSWORD`: Keystore password
- `KEY_ALIAS`: Signing key alias
- `KEY_PASSWORD`: Signing key password

If these secrets are omitted, the workflow automatically falls back to building a debug-signed `Klip-android.apk`.

</details>

---

## Repository Structure

```text
klip/
├── .github/workflows/
│   └── release.yml       # CI/CD workflow for Klip-android.apk & Klip-macOS.zip
├── mac/                  # Native Swift/SwiftUI macOS menu bar app (LSUIElement = true)
│   └── scripts/
│       └── build-app.sh  # Builds release binary & packages mac/.build/dist/Klip.app
├── android/              # Native Kotlin/Jetpack Compose Android app (SDK 33–35)
├── docs/
│   └── protocol.md       # Shared sync protocol & architecture spec (v1)
├── design/               # UI reference exports (macOS & S24 Ultra) + Klip.svg
├── LICENSE               # MIT License
└── README.md
```

---

## License

MIT — see [LICENSE](LICENSE).
