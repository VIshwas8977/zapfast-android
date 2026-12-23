# ZapFast Android

A lightweight, native Rust WhatsApp companion client built for Android tablets — designed to run smoothly on older hardware with as little as **3 GB of RAM** and no browser engine or WebView.

> **Credit & Inspiration:** This project was inspired by **[crmne/zapfast](https://github.com/crmne/zapfast)**, the fast native desktop WhatsApp client for Linux, macOS, and Windows. It reuses ZapFast's core architecture (`whatsapp-rust` on a dedicated Tokio worker thread talking to the UI over a Command/Event bridge) with a thin UniFFI binding and a minimal Jetpack Compose tablet interface.

## Why it's fast on old tablets

- **Zero browser engine / WebView:** The WhatsApp protocol, Signal encryption, protobuf decoding, and local archive all run as compiled native ARM Rust code (`arm64-v8a` & `armeabi-v7a`).
- **Low-RAM SQLite archive:** Uses WAL mode with a capped ~8 MB page cache, `temp_store = MEMORY`, batched transactions during history sync, and 50-message time pagination.
- **Tight runtime budget:** 2 Tokio worker threads (`worker_threads(2)`, `max_blocking_threads(2)`), no bundled VoIP/video-encoder bloat, and no OpenSSL overhead (uses `rustls` + `ring`).
- **Zero-bloat UI:** Pure Jetpack Compose with a bounded 12 MB LRU bitmap cache (`RGB_565` subsampled decoding) instead of Coil/OkHttp, aggressively cleared under `onTrimMemory`.
- **Tablet-adaptive layout:** Split-pane view (chat list + conversation) on screens ≥ 600 dp wide; single-pane fallback on narrow screens.

## Features

- Link via **QR code** (pure-Java ZXing render) or **8-character phone number code**
- Encrypted companion messaging via [`whatsapp-rust`](https://github.com/oxidezap/whatsapp-rust) (same pinned revision as ZapFast v0.22.1)
- Instant local chat list, search, and paginated history
- Send & receive text, photos, and documents
- Reply quotes, reactions, edit message, delete for everyone
- Typing indicators and delivery / read ticks
- Lazy media downloads and cached profile pictures
- Dark & light palettes matched to ZapFast's desktop themes

## Build from source

### Prerequisites
- Rust stable with Android targets (`aarch64-linux-android`, `armv7-linux-androideabi`)
- `cargo-ndk`
- Android SDK & NDK (API 36 / NDK 29)
- JDK 17+

### 1. Build native Rust libraries
```sh
cargo ndk -t arm64-v8a -t armeabi-v7a -o android/app/src/main/jniLibs build --release -p zapfast-android-bindings
```

### 2. Generate UniFFI Kotlin bindings
```sh
cargo build -p zapfast-android-bindings
cargo run -p zapfast-android-bindings --features bindgen-cli --bin uniffi-bindgen -- \
  generate --library target/debug/libzapfast_android_bindings.so \
  --language kotlin --out-dir android/app/src/main/java
```
*(On Windows use `target/debug/zapfast_android_bindings.dll`.)*

### 3. Build APK
```sh
cd android
./gradlew assembleDebug
```

## Disclaimer

ZapFast Android is an unofficial client inspired by [crmne/zapfast](https://github.com/crmne/zapfast) and is not affiliated with WhatsApp or Meta. Using an unofficial client may violate WhatsApp's terms of service and could result in account suspension. Use at your own risk.

## License

MIT — see [LICENSE](LICENSE).
