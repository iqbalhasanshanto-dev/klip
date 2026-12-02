# Klip

A lightweight, zero-cloud, open-source (MIT) local clipboard sync application for **macOS (Apple Silicon, macOS 14+)** and **Android (Samsung Galaxy S24 Ultra, Android 13+ / Target SDK 35)**.

## Core Features
- **Bidirectional Auto-Sync:** Copy text or a URL on your Mac and it appears on your Galaxy clipboard automatically (and vice versa).
- **Direct In-App Copy:** Click or tap any entry in the app to copy it straight to the local clipboard.
- **8-Hour Rolling History:** Local clipboard history retained for 8 hours (`28,800s`) and automatically purged on copy, sync, and UI open.
- **Zero Cloud & Minimal Footprint:** Direct LAN/hotspot discovery over UDP (`5051`) and real-time HTTP + SSE sync (`5050`) authenticated with `X-Klip-Token`, plus optional static/Tailscale IP override.

## Repository Structure
```text
klip/
├── design/
│   ├── mac/          # 2x PNG exports + SVGs for macOS UI
│   └── android/      # 2x PNG exports + SVGs for S24 Ultra UI
├── mac/              # Native Swift/SwiftUI macOS menu bar app
├── android/          # Native Kotlin/Jetpack Compose Android app
├── docs/             # Shared sync protocol & architecture docs
├── LICENSE           # MIT License
└── README.md
```

## Documentation
- [Sync Protocol & Architecture Specification (v1)](docs/protocol.md)

## License
MIT — see [LICENSE](LICENSE).
