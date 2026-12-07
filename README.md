![MeshCore Watch Relay Banner](./docs/banner.jpg)

# MeshCore Watch Relay

An open-source **Android Phone Relay** and **Wear OS Smartwatch Companion** for [MeshCore](https://github.com/meshcore-dev/MeshCore) LoRa mesh radios.

Built to solve a common MeshCore pain point: the stock companion app only stays connected while open in the foreground, meaning you miss messages and alerts the moment your screen locks or you close the app. **MeshCore Watch Relay** maintains a persistent background BLE connection on your Android phone and relays messages, replies, radio controls, repeater telemetry, and watch-face complications to your Wear OS watch using Google's **Wear OS Data Layer API**.

> [!IMPORTANT]
> **Read Before Using — Stock App Prerequisite**
> This app is **not** a full replacement for configuring your MeshCore hardware from scratch. You must **set up and configure your radio first in the official MeshCore app** (LoRa frequency/region presets, bandwidth, spreading factor, node name, private keys, and channels) before connecting it to **MeshCore Watch Relay**.
>
> MeshCore BLE radios allow **one active BLE connection at a time**, so disconnect or close the stock MeshCore app while using this relay (you can tap **Pause BLE** anytime to temporarily release the radio back to the stock app).

---

## Features

### Android Phone App (`:mobile`)
- **Persistent Background BLE Relay**: Runs an Android `connectedDevice` Foreground Service (`START_STICKY`) with task-removal recovery, `CompanionDeviceManager` device-presence wakeups (Android 12+), and `BOOT_COMPLETED` auto-start so your radio stays connected even if you swipe the app out of Recents.
- **Auto-Reconnect & Serialized Protocol Queue**: Exponential-backoff reconnection and a mutex-guarded BLE GATT command queue to avoid dropped packets.
- **Organized Inbox + Search**: Dedicated **DMs**, **Channels**, and **Rooms** tabs with unread counters, an **Unread** filter toggle, live search across contacts/channels/messages, and inline-reply notifications.
- **Repeater Manager**:
  - Repeater passwords stored encrypted on the phone via Android Keystore (`EncryptedSharedPreferences`).
  - Remote actions (**Status**, **Neighbors**, **Advert**, **CLI**, **Reboot**) remain hidden on unconfigured repeaters until you set a password / log in.
  - Live in-progress loading indicators and RF reply timeouts so you always see when a mesh request is running.
  - Search, **Favorites ★** pinning, and filter/sort options (**Favorites First**, **A–Z**, **Recent**, **Battery %**).
- **Per-Device Battery / Station Mode**: Toggle **Has Battery** per paired device in **Options**—ideal for mains/USB base stations so notifications and watch complications show station status instead of fake battery percentages.
- **Granular Notification Filtering**: Mute **All**, **DMs**, **@Mentions & Custom Keywords**, **Rooms**, **#Channels**, individual conversations, or enable **Watch-Only Mode** (silences the phone while alerting your wrist).

### Wear OS Watch App (`:wear`)
- **Universal Wear OS 3 / 4 / 5+ Support**: Built with **Wear Compose Material 3** for round smartwatches (Samsung Galaxy Watch, Google Pixel Watch, OnePlus Watch, TicWatch, etc.).
- **Inbox & Replies on Your Wrist**:
  - Bezel-safe **DMs / #Ch / Rooms** category pills, **Unread** filter, and voice/keyboard **Find** search.
  - Conversations sort unread-first by latest message, with an emerald outline and unread count badge.
  - Reply using **Voice / Keyboard (`RemoteInput`)** or an expandable **Quick Replies** dropdown with a **Send Confirmation** prompt to prevent accidental wrist taps.
- **Repeater Control & Radio Actions**: Send Zero-Hop/Flood adverts, view repeater telemetry (battery, SNR, noise floor, uptime, TX queue), inspect Neighbors sorted by SNR, run voice/typed CLI commands, and trigger guarded Reboots.
- **3 Watch Face Complications**:
  1. **Mesh Unread** — Live unread message count (tap opens Inbox).
  2. **MeshCore Battery** — Companion radio battery % or `PWR` station indicator + BLE link status.
  3. **Repeater Battery** — Pinned favorite repeater battery %.
- **Wear OS Quick Tile**: Swipe from your watch face to see radio status, unread count, pinned repeater battery, and 1-tap **Open App**, **Advert**, and **Mute/Unmute**.
- **Bidirectional Filter Sync**: Notification mute settings mirror automatically between phone and watch.

---

## How It Works & Tech Stack

```text
[MeshCore LoRa Radio]
        │
        │  BLE Nordic UART (6E400001-B5A3-F393-E0A9-E50E24DCCA9E)
        ▼
[Phone Relay (:mobile)]  ── ForegroundService + CompanionDeviceManager + DataStore + EncryptedPrefs
        │
        │  Wear OS Data Layer API (GZIP DataClient + MessageClient RPCs)
        ▼
[Wear OS App (:wear)]    ── Wear Compose M3 + Watch Face Complications + Quick Tile
```

- **Language & UI**: Kotlin 2.1, Jetpack Compose Material 3 (`:mobile`), Wear Compose Material 3 (`:wear`)
- **Shared Core (`:shared`)**: MeshCore binary companion protocol codec (`MeshCoreCodec`), data models (`kotlinx.serialization`), GZIP Data Layer compression, and notification filter policy
- **Persistence & Security**: AndroidX DataStore Preferences, `EncryptedSharedPreferences` (AES-256)
- **Watch Integration**: Google Play Services Wearable (`DataClient`, `MessageClient`, `CapabilityClient`), `androidx.wear.watchface` Complications, `androidx.wear.tiles` & ProtoLayout
- **Release Optimization**: R8 code shrinking, resource shrinking (`isMinifyEnabled = true`, `isShrinkResources = true`), and shared release signing

---

## Download & Install

> [!NOTE]
> Both APKs must share the same signing certificate for the Wear OS Data Layer to sync between phone and watch. Always install both APKs from the same release (and uninstall any older self-built/debug version first).

1. **Download the APKs** from the [**Releases**](https://github.com/mdimitrov98/meshcore-wearos/releases) tab:
   - `MeshCore-Phone-Relay.apk` (for your Android 10+ phone)
   - `MeshCore-Wear-OS.apk` (for your Wear OS 3+ smartwatch)

2. **Install on your Android Phone**:
   - Transfer or download `MeshCore-Phone-Relay.apk` directly on your phone and open it to install (allow **Install unknown apps** if prompted), or install via ADB:
     ```bash
     adb install -r MeshCore-Phone-Relay.apk
     ```
   - Open **MeshCore Relay**, grant Bluetooth & Notification permissions, tap **Allow** on **Background Persistence** (Unrestricted Battery), and tap **Scan BLE** or **OS Pair** to connect your radio.

3. **Install on your Wear OS Watch**:
   - On your watch, enable **Developer Options** (Settings → About watch → Software info → tap Build number 7 times), then enable **ADB debugging** and **Wireless debugging**.
   - From your computer (with [Android Platform Tools / `adb`](https://developer.android.com/tools/releases/platform-tools) installed):
     ```bash
     adb pair <WATCH_IP>:<PAIR_PORT>
     adb connect <WATCH_IP>:<CONNECT_PORT>
     adb -s <WATCH_IP>:<CONNECT_PORT> install -r MeshCore-Wear-OS.apk
     ```
   - Long-press your watch face → **Customize** → **Complications** to add **Mesh Unread**, **MeshCore Battery**, or **Repeater Battery**, and add the **MeshCore Status** Tile.

---

## Building From Source

1. Clone this repository and open the `app/` folder in Android Studio (or set `ANDROID_HOME` / `sdk.dir` in `local.properties` targeting **Android SDK 35** and **JDK 21**).
2. *(Optional)* Create `keystore.properties` in the project root to sign both APKs with your own release key:
   ```properties
   storeFile=/path/to/your-release.jks
   storePassword=your-store-password
   keyAlias=your-alias
   keyPassword=your-key-password
   ```
   *(If omitted, release builds fall back to your local Android debug keystore—just ensure both `:mobile` and `:wear` are built on the same machine so they share a signature.)*
3. Run unit tests and build both release APKs:
   ```bash
   ./gradlew :shared:test :mobile:assembleRelease :wear:assembleRelease
   ```
   *(Or `gradle :shared:test :mobile:assembleRelease :wear:assembleRelease` if using a system Gradle 8.13+ installation.)*

The compiled APKs will be generated at:
- `mobile/build/outputs/apk/release/mobile-release.apk`
- `wear/build/outputs/apk/release/wear-release.apk`

---

> *Disclaimer: Built with 100% enthusiasm and approximately 10,000 volts of AI poking my brain until the Kotlin compiled.*
