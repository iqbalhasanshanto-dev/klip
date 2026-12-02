# Klip

A lightweight, zero-cloud, open-source (MIT) local clipboard sync application for **macOS (Apple Silicon, macOS 14+)** and **Android (Samsung Galaxy S24 Ultra, Min SDK 33 / Target SDK 35)**.

---

## Features & Architecture

- **Zero Cloud & Zero Telemetry:** All discovery and clipboard sync happen directly between your devices over your local Wi-Fi, mobile hotspot, or Tailscale mesh—built exclusively with native platform APIs (`Network.framework`, `CryptoKit`, `URLSession`, `java.net`, `HttpURLConnection`, `MessageDigest`).
- **Real-Time Bidirectional Sync:**
  - **Discovery:** UDP broadcast on port `5051` every `5s` using `HMAC-SHA256(sharedToken, "<deviceId>:<timestampMs>")` (never broadcasting the raw secret), with a `15s` offline timeout.
  - **Transport:** Local HTTP + Server-Sent Events (SSE) on port `5050` (`/v1/health`, `/v1/events`, `/v1/clips`), with `?mode=poll` long-polling fallback and `X-Klip-Token` authentication (`401` on mismatch).
- **Plain Text & URLs Only:** Images, screenshots, and binary blobs are ignored so they never overwrite your text clipboard history.
- **Loop Prevention & Deduplication:** Tracks `lastReceivedRemoteHash` (`SHA-256`) to prevent echo loops, and deduplicates identical entries by bumping `createdAt` to the top.
- **8-Hour Rolling History:** Stores `{ id, text, hash, sourceDevice, createdAt }` locally and automatically purges entries older than `8 hours` (`28,800,000 ms`) on every copy event, sync event, and UI open. Tap/click any entry to copy and sync it immediately.

See [docs/protocol.md](docs/protocol.md) for the full wire protocol and architecture specification.

---

## Repository Structure

```text
Klip/
├── mac/                  # Native Swift/SwiftUI macOS menu bar app (LSUIElement = true)
│   └── scripts/
│       └── build-app.sh  # Builds release binary & packages mac/build/Klip.app
├── android/              # Native Kotlin/Jetpack Compose Android app
├── docs/
│   └── protocol.md       # Shared sync protocol & architecture spec (v1)
├── design/               # UI reference exports (macOS & S24 Ultra)
├── LICENSE               # MIT License
└── README.md
```

---

## Building & Running on macOS (Apple Silicon, macOS 14+)

1. Package the menu bar app (`Klip.app` with `LSUIElement = true`, no Dock icon):
   ```bash
   cd mac
   ./scripts/build-app.sh
   ```
2. Launch `mac/build/Klip.app` (or copy it to `/Applications`):
   ```bash
   open mac/build/Klip.app
   ```
3. Run unit tests:
   ```bash
   cd mac
   swift test
   ```
   *(If `xcode-select` points to CommandLineTools, prefix with `DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer swift test`.)*

---

## Building & Installing on Android (Min SDK 33 / Target SDK 35)

1. Build the debug APK and run unit tests (requires JDK 17/21 and Android SDK 35):
   ```bash
   cd android
   ./gradlew testDebugUnitTest assembleDebug
   ```
2. Install onto your connected phone via ADB:
   ```bash
   adb install -r android/app/build/outputs/apk/debug/app-debug.apk
   ```

### Pairing with `X-Klip-Token`

1. Open **Klip** on your Mac (menu bar icon → **Settings** / **Sync & privacy**) and on your Android device (**Settings**).
2. Set the same **Shared Auth Token (`X-Klip-Token`)** on both devices (default is `klip-local-sync`; change this to your own secret).
3. Both devices will automatically discover each other on the same Wi-Fi LAN and show **Connected** under **Devices**.

### Phone → Mac Background Sync Options

Android 13+ restricts background `ClipboardManager` reads by default. Klip supports both zero-ADB fallbacks and an optional one-line ADB permission:

- **Zero-ADB Fallbacks (Works Out of the Box):**
  - **Quick Settings Tile (`Push to Mac`):** Swipe down One UI Quick Settings and tap **Push to Mac** to sync your current clipboard immediately.
  - **Share Sheet (`Send to Klip`):** Select any text or link in any app → **Share** → **Send to Klip**.
  - **In-App Tap / `+` Manual Clip:** Opening Klip automatically captures your current clipboard, or tap `+` to paste & sync.
- **Optional Automatic Background Capture (One-Line ADB):**
  Grant `READ_LOGS` once from your Mac (no root required):
  ```bash
  adb shell pm grant dev.klip.android android.permission.READ_LOGS
  ```
  Klip will detect clipboard write events in the background and push them to your Mac automatically.

---

## Static / Tailscale IP Override (Hotspots & Isolated Networks)

Some networks (such as mobile hotspots with AP isolation, corporate Wi-Fi, or Tailscale mesh VPNs) block UDP broadcast on port `5051`.

1. Find your peer's Tailscale IP (e.g., `100.64.0.12`) or LAN IP.
2. Open **Devices** in Klip (or **Settings** on macOS) and enter the peer IP in **Static / Tailscale IP override** (port defaults to `5050`, or specify `ip:port`).
3. Klip will connect directly to `http://<ip>:5050` for SSE streaming and clip pushes without needing UDP discovery.

---

## v1.0.0 Quick-Start & Troubleshooting

### Quick-Start
1. **macOS:** Run `cd mac && ./scripts/build-app.sh`, move `mac/build/Klip.app` to `/Applications`, launch it (it runs in the menu bar with no Dock icon), and optionally enable **Launch at login** in **Settings**.
2. **Android:** Run `cd android && ./gradlew assembleDebug`, install `app-debug.apk` on your Galaxy S24 Ultra, and allow notifications so the foreground sync service stays active.
3. **Pair:** Set the same **Shared Auth Token (`X-Klip-Token`)** on both devices.

### Troubleshooting
- **macOS Local Network Permission:** On first launch on macOS Sequoia/Sonoma, allow Klip when prompted for *"find and connect to devices on your local network"* (or enable it under **System Settings → Privacy & Security → Local Network**).
- **Galaxy S24 Ultra Background Sync:** To prevent One UI from sleeping `KlipSyncService`, set Klip's battery usage to **Unrestricted** (**Settings → Apps → Klip → Battery → Unrestricted**).
- **Devices Not Discovering Each Other:** Verify both devices use the same `X-Klip-Token` and are on the same Wi-Fi/hotspot without client isolation—or enter the Mac/Phone IP in **Static / Tailscale IP override**.

---

## GitHub Releases & In-App Auto-Update

Both apps check `https://api.github.com/repos/iqbalhasanshanto-dev/klip/releases/latest` at most once every 12 hours (plus a manual **Check for updates** button in **Settings**) and let you **Update** or **Skip this version**.

### Triggering a Release
Push a semver tag to trigger [.github/workflows/release.yml](.github/workflows/release.yml), which builds `Klip-android.apk` and `Klip-macOS.zip` and attaches both to the GitHub Release:
```bash
git tag v1.0.1 && git push --tags
```

### Optional Android Release Signing Secrets
For seamless in-place APK updates on Android (matching signatures across releases), configure these repository secrets under **GitHub → Settings → Secrets and variables → Actions**:
- `KEYSTORE_BASE64`: Base64-encoded `.jks` / `.keystore` file (`base64 -i release.keystore | pbcopy`)
- `KEYSTORE_PASSWORD`: Keystore password
- `KEY_ALIAS`: Signing key alias
- `KEY_PASSWORD`: Signing key password

If these secrets are omitted, the workflow automatically falls back to building a debug-signed `Klip-android.apk`.

---

## License

MIT — see [LICENSE](LICENSE).
