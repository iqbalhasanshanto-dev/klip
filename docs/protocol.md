# Klip Sync Protocol & Architecture Specification (v1)

Klip is a lightweight, zero-cloud, open-source local clipboard sync application for **macOS (Apple Silicon)** and **Android (Samsung Galaxy S24 Ultra)**.

This document defines the shared transport, discovery, data model, sync/loop-prevention rules, and 8-hour rolling history behavior implemented by both clients (`mac/` and `android/`).

---

## 1. Design Principles

- **Zero Cloud:** All discovery and clipboard transfer occur directly between paired devices over the local network (Wi-Fi LAN, mobile hotspot) or a user-configured peer IP (e.g., Tailscale).
- **Zero Telemetry:** No analytics, crash reporters, or third-party tracking SDKs.
- **Minimal Dependencies:** Built on native platform networking and crypto APIs (`Network.framework` / `URLSession` / `CryptoKit` on macOS; `java.net` / `HttpURLConnection` / `MessageDigest` / Jetpack on Android) with zero heavy external libraries.
- **Plain Text, URLs & Optional Images/Screenshots:** Supports plain text, URLs, and (when **Sync screenshots & images** is enabled) compressed PNG/JPEG images up to ~5 MB (`contentType: "image"`, `imageBase64`). Non-text binary files remain ignored.

---

## 2. Transport & Discovery

### 2.1 Ports

| Service | Protocol | Port | Purpose |
| :--- | :--- | :--- | :--- |
| Peer Discovery | UDP Broadcast | `5051` | Announce presence and discover peers on the same LAN/hotspot |
| Clipboard Sync | HTTP + SSE (or long-poll) | `5050` | Real-time bidirectional clip push/stream and history catch-up |

### 2.2 Authentication (Shared Auth Token)

- Devices authenticate using a configurable **Shared Auth Token** (entered during pairing or in Settings, e.g., derived from or set via a 6-digit pairing code or user-defined secret).
- **UDP Discovery Auth:** Raw tokens are never broadcast in cleartext. Announcers include an HMAC proof:
  - `tokenProof = hex(HMAC-SHA256(sharedToken, "<deviceId>:<timestampMs>"))`
  - Receiving peers with the matching `sharedToken` verify `tokenProof` and discard announcements from unauthenticated or mismatched devices (also rejecting stale timestamps > ±60 seconds).
- **HTTP Sync Auth:** Every HTTP request/SSE connection on port `5050` MUST include the configurable shared header:
  - `X-Klip-Token: <sharedToken>`
  - Requests missing or failing token verification MUST receive `401 Unauthorized`.

### 2.3 UDP Discovery (Port `5051`)

- Active devices broadcast a UDP datagram to `255.255.255.255:5051` (and subnet broadcast address where available) every **5 seconds** while foregrounded/active, and on network interface change.
- **Payload (UTF-8 JSON):**

```json
{
  "v": 1,
  "type": "announce",
  "deviceId": "550e8400-e29b-41d4-a716-446655440000",
  "deviceName": "MacBook Pro",
  "platform": "macos",
  "httpPort": 5050,
  "timestampMs": 1764695283000,
  "tokenProof": "a3f9c1..."
}
```

- A peer is marked **Connected** when its announcement or HTTP heartbeat is valid and **Offline** if no heartbeat/SSE activity is seen within **15 seconds**.

### 2.4 Optional Static / Tailscale IP Override

- On networks that block UDP broadcast (e.g., mobile hotspot AP isolation, corporate Wi-Fi, or Tailscale mesh), users can configure an optional **Static / Tailscale Peer IP** (e.g., `100.64.0.12` or `192.168.1.42`, default port `5050`).
- When set, the client connects directly to `http://<overrideIp>:<port>` for SSE/polling and `POST /v1/clips` without waiting for UDP discovery.

### 2.5 HTTP + SSE Real-Time Sync (Port `5050`)

Both macOS and Android run a lightweight local HTTP server on port `5050` (bound to `0.0.0.0:5050` or active LAN/Tailscale interfaces).

#### Endpoints

1. **`GET /v1/health`**
   - Returns device identity and sync status (`200 OK`):
     ```json
     {
       "v": 1,
       "deviceId": "550e8400-e29b-41d4-a716-446655440000",
       "deviceName": "MacBook Pro",
       "platform": "macos",
       "status": "ok"
     }
     ```

2. **`GET /v1/events`**
   - **Primary mode (SSE):** `Accept: text/event-stream`
     - Keeps a persistent HTTP connection open and pushes events:
       - `event: clip` with `data: <ClipEntry JSON>` whenever a new/bumped local clip is captured.
       - `event: ping` every `10s` (`data: {}`) to keep the socket alive and detect disconnects.
   - **Fallback mode (Long-Polling):** `GET /v1/events?mode=poll&since=<epochMs>`
     - Blocks up to `25s` until a new clip with `createdAt > since` is available, returning `{ "clips": [...] }` (`200 OK`) or empty list on timeout.

3. **`POST /v1/clips`**
   - Pushes a single clip entry to a peer immediately on local copy:
     - Request body: `<ClipEntry JSON>`
     - Response: `200 OK` `{ "accepted": true, "deduplicated": false }`

4. **`GET /v1/clips?since=<epochMs>`**
   - Returns all non-expired clips in the peer's 8-hour history with `createdAt > since` (sorted newest first):
     - Response: `{ "clips": [ <ClipEntry>, ... ] }`
   - Used on initial connection or reconnect after being offline to reconcile queued clips.

---

## 3. Data Model & 8-Hour Rolling History

### 3.1 Clip Entry Schema

Both macOS and Android store and exchange clipboard entries using this exact structure:

```json
{
  "id": "b7b1f3c2-6c4d-4d6f-9c12-1f3b2e4a5c6d",
  "text": "https://developer.apple.com/design/human-interface-guidelines",
  "hash": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
  "sourceDevice": "S24 Ultra",
  "createdAt": 1764695283123
}
```

| Field | Type | Description |
| :--- | :--- | :--- |
| `id` | `string` (UUID v4) | Unique identifier for the entry |
| `text` | `string` (UTF-8) | Plain text, URL content, or label (`"Image"`) when `contentType == "image"` |
| `hash` | `string` (64-char hex) | Lowercase hex `SHA-256` digest of `text` (or `imageBase64` when `contentType == "image"`) |
| `sourceDevice` | `string` | Human-readable name of the originating device |
| `createdAt` | `integer` (int64) | Unix epoch timestamp in **milliseconds** |
| `contentType` | `string` (optional) | `"text"` (default if omitted) or `"image"` |
| `imageBase64` | `string` (optional) | Base64-encoded compressed PNG/JPEG payload (up to ~5 MB) when `contentType == "image"` |

*(Optional local-only UI/queue flags such as `pendingSync: boolean` may be stored locally on disk, but are not required on the wire.)*

### 3.2 8-Hour Rolling Retention Policy

- **Retention Window:** `8 hours` = `28,800 seconds` = `28,800,000 ms`.
- **Automatic Purge:** Every entry where `(nowMs - entry.createdAt) > 28_800_000` MUST be deleted from local storage.
- **Purge Triggers:**
  1. On every new local clipboard copy event.
  2. On every incoming or outgoing sync event.
  3. Whenever the app UI opens or returns to the foreground.

### 3.3 Click / Tap to Copy

- Clicking (macOS) or tapping (Android) any entry in the 8-hour history list:
  1. Immediately writes `entry.text` to the local OS clipboard.
  2. Updates `entry.createdAt` to `nowMs` (bumping it to the top of the list).
  3. Broadcasts/pushes the entry to connected peers (unless suppressed by user settings).

---

## 4. Sync & Loop Prevention Rules

### 4.1 Content Filtering (Plain Text & URLs Only)

- **macOS (`NSPasteboard`):** Read only string/URL pasteboard types (`public.utf8-plain-text`, `public.url`). If the pasteboard contains only image/file/binary types (e.g., `public.png`, `public.tiff`, `public.file-url` without plain text intent), ignore it completely.
- **Android (`ClipboardManager`):** Inspect `ClipDescription` MIME types (`text/plain`, `text/uri-list`, `text/html` coerced to plain text if appropriate). Ignore `image/*` and binary URI blobs so screenshots do not overwrite text history.
- Ignore empty or whitespace-only strings.

### 4.2 SHA-256 Loop Prevention

To prevent infinite echo loops between Device A and Device B:

1. Maintain `lastReceivedRemoteHash: String?` in memory on each device.
2. When Device B receives a valid remote clip `C` from Device A:
   - Set `lastReceivedRemoteHash = C.hash`.
   - Write `C.text` to Device B's local OS clipboard.
   - Insert or bump `C` in Device B's 8-hour local history.
3. When Device B's local clipboard watcher detects a change:
   - Read `text` and compute `hash = SHA-256(text)`.
   - If `hash == lastReceivedRemoteHash`: **STOP.** Do NOT re-broadcast `C` back to peers.
   - Otherwise, clear `lastReceivedRemoteHash` (or leave it if unchanged), record the new local clip, and push/stream it to connected peers.

### 4.3 Deduplication

- Before inserting a new clip (from either a local copy or a remote sync) into the 8-hour history:
  - Check if an entry with the same `hash` already exists in the current 8-hour store.
  - **If it exists:** Update the existing entry's `createdAt` to the newer timestamp (and update `sourceDevice` to the latest copying device), bumping it to the top of the list instead of inserting a duplicate row.
  - **If it does not exist:** Insert the new entry at the top of the list.

### 4.4 Offline Queueing

- If no peer is currently reachable, locally copied clips are still saved to the 8-hour history and marked for sync.
- Once a peer reconnects, both devices reconcile missed entries via `GET /v1/clips?since=<lastSyncedAt>` and `POST /v1/clips`, applying the same 8-hour purge, deduplication, and loop-prevention rules.

---

## 5. UI & MVP Scope Alignment (v1)

The Figma reference screens in `design/mac/` and `design/android/` define the visual language (deep charcoal dark surfaces, `#A9E9CC` mint accent, card hierarchy, and typography). Where v1 protocol constraints differ from exploratory UI labels in the mockups, v1 clients follow these canonical rules:

1. **History Retention Label:** Settings UI displays **8 hours (rolling)** rather than `30 days`, matching the `28,800s` automatic purge rule.
2. **Content Filters:** v1 supports **All**, **Text**, and **Links** (plus optional **Colors** when a plain-text hex code such as `#A9E9CC` is copied). Binary file/image transfer (`Files` tab) is deferred beyond v1.
3. **Android Clipboard Capture:** Background sync uses a lightweight `ForegroundService` (`dataSync` type) + `OnPrimaryClipChangedListener`, with optional one-line ADB `READ_LOGS` permission for automatic background capture, plus a One UI Quick Settings Tile and `ACTION_SEND` Share Sheet as zero-ADB one-tap fallbacks (rather than a custom IME keyboard).
4. **macOS Entry Point:** Runs as a native `MenuBarExtra` (`LSUIElement = true`, no Dock icon) that can open the full 3-column browser window on demand (or via global shortcut).
5. **Local UI Metadata:** `Pinned` state and `Collections` (`Work`, `Personal`, `Inspiration`) are optional local-only UI enhancements and are not required in the `{ id, text, hash, sourceDevice, createdAt }` wire payload.
