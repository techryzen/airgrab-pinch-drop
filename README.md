<div align="center">

<br />

# ✦ AirGrab — Cross-Platform Pinch & Drop

### **Grab a photo out of thin air on Android. Drop it straight onto your Mac.**

*Spatial, gesture-driven photo teleportation between Android and macOS over local Wi-Fi — powered by on-device computer vision, zero-config Bonjour/NSD discovery, and a 60 FPS holographic macOS drop portal.*

<br />

[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](./android_app)
[![macOS](https://img.shields.io/badge/macOS-13.0%2B%20Ventura-000000?style=for-the-badge&logo=apple&logoColor=white)](./mac_app)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](./android_app)
[![Swift](https://img.shields.io/badge/Swift-SwiftUI%20%2B%20Vision-F05138?style=for-the-badge&logo=swift&logoColor=white)](./mac_app)
[![MediaPipe](https://img.shields.io/badge/Vision-MediaPipe%20%2B%20Apple%20Vision-0097A7?style=for-the-badge&logo=google&logoColor=white)](#architecture)

<br />

[**Live Demo**](#-live-demonstration) · [**Features**](#-key-features) · [**Architecture**](#-architecture) · [**Setup Guide**](#-setup-guide) · [**Protocol**](#-wire-protocol) · [**Troubleshooting**](#-troubleshooting)

<br />

<img src="docs/assets/hero-banner.jpg" alt="AirGrab Cross-Platform Pinch & Drop — Live Spatial Transfer between Android and macOS" width="100%" />

</div>

---

## ✨ Overview

**AirGrab** bridges Android and macOS with an intuitive, spatial interaction inspired by sci-fi interfaces. Instead of AirDrop workarounds, cables, messaging apps, or cloud uploads, simply **pinch or close your hand** in front of your Android phone to grab the photo you're viewing, move your hand over to your Mac, and **open your palm** to materialize the photo through a spinning, glowing energy portal right on your macOS desktop.

Everything runs **100% locally on your Wi-Fi network** with **on-device hand tracking** — no accounts, no cloud servers, no pairing codes, and no lag.

---

## 🎬 Live Demonstration

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/assets/demo-grab-android.jpg" alt="Step 1: Pinch to Grab on Android" width="100%" />
      <br />
      <strong>Step 1 · Pinch / Fist to Grab (Android)</strong>
      <br />
      <sub>MediaPipe Hand Landmarker tracks your hand in real time via CameraX. Pinching or closing your fist locks the active photo, signals <code>GRAB_HELD</code>, and streams the image payload over WebSockets.</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/assets/demo-drop-mac.jpg" alt="Step 2: Open Palm to Drop on macOS" width="100%" />
      <br />
      <strong>Step 2 · Open Palm to Drop (macOS)</strong>
      <br />
      <sub>Your Mac's camera wakes automatically on grab. Apple Vision detects your open palm release and erupts a 60 FPS transparent spinning energy portal over your desktop as the photo materializes.</sub>
    </td>
  </tr>
</table>

### How It Feels in Action

1. **Zero-Config Connection** — Launch **AirGrab** on macOS (lives quietly in your Menu Bar) and open **AirGrab** on Android. Android NSD automatically discovers `_airgrab._tcp.` on your LAN and connects via WebSockets.
2. **Pinch to Grab** — Browse your photos in the dark-mode glassmorphic Android gallery. Make a **pinch or closed-fist gesture** in front of the front camera to grab the photo.
3. **Move & Open to Drop** — Bring your hand in front of your Mac's webcam and **open your palm**. A multi-ring holographic cyan-and-indigo vortex spins open on top of your desktop, materializing the transferred photo with a subtle macOS `Glass` chime.

---

## 🚀 Key Features

| Feature | Details |
| :--- | :--- |
| **Zero-Config LAN Discovery** | Uses native macOS **Bonjour** (`NWListener.Service`) and Android **NSD** (`_airgrab._tcp.`) — no manual IP entry, QR codes, or internet required. |
| **Dual On-Device Vision Engines** | **Android:** MediaPipe `HandLandmarker` (`hand_landmarker.task`) with monotonic hardware timestamps (`imageInfo.timestamp`) for rock-solid, crash-free CameraX inference.<br>**macOS:** Native Apple `Vision` (`VNDetectHumanHandPoseRequest`) analyzing pinch & fist curl ratios in real time. |
| **60 FPS Holographic Drop Portal** | Borderless, click-through transparent `NSWindow` floating overlay with GPU-friendly `RadialGradient` & `AngularGradient` counter-rotating rings (zero heavy real-time blur overhead). |
| **Non-Blocking Transfer Pipeline** | Binary image payloads are decoded off the main thread via Swift structured concurrency (`Task.detached(priority: .userInitiated)`), keeping the UI completely stutter-free. |
| **Privacy-First Camera Lifecycle** | All computer vision runs strictly on-device. The Mac webcam remains **off** at idle — it activates only when a phone grab is held and shuts off immediately upon drop. |
| **Refined Dark-Mode Android Gallery** | Built with Jetpack Compose & Material 3 featuring glassmorphic surfaces, floating connection status pills, and smooth spring micro-interactions. |

---

## 🧠 Architecture

```mermaid
sequenceDiagram
    autonumber
    participant Android as 📱 Android (Compose + MediaPipe)
    participant LAN as 📡 Local Wi-Fi (mDNS / WebSocket)
    participant Mac as 💻 macOS (SwiftUI + Apple Vision)

    Mac->>LAN: Advertise Bonjour service (_airgrab._tcp)
    Android->>LAN: Discover & resolve via NsdManager
    Android->>Mac: Open persistent WebSocket (Ktor CIO ↔ NWListener)

    Note over Android: User pinches / closes fist on photo
    Android->>Mac: Text Frame: "GRAB_HELD"
    Mac->>Mac: Wake webcam & start VNDetectHumanHandPoseRequest
    Android->>Mac: Text Frame: "FILE_METADATA:<name>:<bytes>"
    Android->>Mac: Binary Frame: Photo byte payload
    Mac->>Mac: Decode NSImage on background thread (Task.detached)

    Note over Mac: User opens palm in front of Mac camera
    Mac->>Mac: Trigger 60 FPS spinning portal overlay + Glass sound
    Mac->>Mac: Stop webcam immediately
    Mac->>Android: Text Frame: "DROP_SUCCESS"
```

---

## 🛠️ Tech Stack

| Layer | Android (`android_app/`) | macOS (`mac_app/`) |
| :--- | :--- | :--- |
| **Language** | Kotlin (JVM 11) | Swift 5.9+ (Swift Concurrency) |
| **UI Framework** | Jetpack Compose + Material 3 + Coil | SwiftUI + AppKit (`NSWindow` Overlay + `MenuBarExtra`) |
| **Camera & Vision** | CameraX `1.3.1` + MediaPipe `tasks-vision:0.10.9` | AVFoundation + Apple Vision (`VNDetectHumanHandPoseRequest`) |
| **Networking** | Android `NsdManager` + Ktor CIO WebSockets `2.3.8` | Apple `Network.framework` (`NWListener` + `NWProtocolWebSocket`) |
| **Build System** | Gradle Kotlin DSL (`compileSdk 36`, `minSdk 26`) | XcodeGen (`project.yml`) + Xcode / SwiftPM (`macOS 13.0+`) |

---

## 📂 Project Structure

```text
airgrab-pinch-drop/
├── docs/
│   └── assets/
│       ├── hero-banner.jpg                  # Hero demonstration visual
│       ├── demo-grab-android.jpg            # Step 1: Android pinch-to-grab demo
│       └── demo-drop-mac.jpg                # Step 2: macOS portal drop demo
├── android_app/
│   ├── app/
│   │   ├── build.gradle.kts                 # Dependencies (Compose, CameraX, MediaPipe, Ktor)
│   │   └── src/main/
│   │       ├── assets/hand_landmarker.task  # Bundled MediaPipe hand landmark model
│   │       └── java/com/projectalpha/airgrab/
│   │           ├── MainActivity.kt          # Dark-mode glassmorphic gallery & gesture UI
│   │           ├── GalleryViewModel.kt      # MediaStore photo loader & state
│   │           ├── HandTrackingHelper.kt    # CameraX + MediaPipe (hardware timestamp fix)
│   │           └── AirGrabNetworkClient.kt  # NSD discovery + Ktor WebSocket client
│   └── build.gradle.kts
└── mac_app/
    ├── project.yml                          # XcodeGen spec (Hardened Runtime + Camera entitlement)
    ├── AirGrab.entitlements                 # com.apple.security.device.camera
    ├── Info.plist                           # LSUIElement (Menu Bar app) + Camera usage string
    └── Sources/MacAirGrab/
        ├── MacAirGrab.swift                 # MenuBarExtra, OverlayAnimationView, AirGrabReceiver
        └── HandTracker.swift                # AVFoundation + Vision pinch/fist/open-palm tracker
```

---

## ⚙️ Setup Guide

### Prerequisites

- **Both devices on the same Wi-Fi network** (with local multicast/Bonjour traffic allowed — avoid guest/isolated Wi-Fi networks).
- **macOS:** macOS 13.0 (Ventura) or later, Xcode 15+, and [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`brew install xcodegen`).
- **Android:** Physical Android device running **Android 8.0+ (API 26+)** with a front camera, plus Android Studio (or Gradle + ADB).

---

### 1. Clone the Repository

```bash
git clone https://github.com/techryzen/airgrab-pinch-drop.git
cd airgrab-pinch-drop
```

---

### 2. Build & Run the macOS App

The macOS app uses `XcodeGen` to generate an `.app` bundle with the required `Hardened Runtime` and `com.apple.security.device.camera` entitlements.

```bash
cd mac_app

# Generate the Xcode project from project.yml
xcodegen

# Build a Release binary
xcodebuild -project AirGrab.xcodeproj -scheme AirGrab -configuration Release build
```

You can also open `AirGrab.xcodeproj` directly in Xcode and press **`⌘R`** to run:

```bash
open AirGrab.xcodeproj
```

> **First Launch Permissions (macOS):**
> - Look for the **hand icon** (`hand.draw.fill`) in your macOS **Menu Bar** — AirGrab runs as a lightweight Menu Bar app (`LSUIElement = YES`) with no Dock icon.
> - When prompted, allow **Local Network** access (so Bonjour can advertise `_airgrab._tcp`) and **Camera** access (for open-palm drop detection).

---

### 3. Build & Run the Android App

> The MediaPipe model (`hand_landmarker.task`) is already bundled in `android_app/app/src/main/assets/` — no extra downloads needed.

**Option A — Android Studio (Recommended)**
1. Open the `android_app/` directory in **Android Studio**.
2. Wait for Gradle Sync to finish.
3. Connect your Android phone via USB (with **USB Debugging** enabled) and click **Run ▶**.

**Option B — Command Line (Gradle + ADB)**
```bash
cd android_app
./gradlew installDebug
```

> **First Launch Permissions (Android):**
> - Grant **Camera** permission (for real-time pinch/fist detection) and **Photos / Media** permission (to load your gallery).
> - Verify the floating status pill in the Android app transitions from **Discovering** → **Connected** once your Mac app is running.

---

## 📡 Wire Protocol

AirGrab communicates over a single persistent WebSocket connection discovered via `_airgrab._tcp.`:

| Direction | Frame Type | Payload | Purpose |
| :--- | :--- | :--- | :--- |
| Android → Mac | `Text` | `GRAB_HELD` | Signals the user grabbed a photo; Mac wakes its camera to watch for a drop. |
| Android → Mac | `Text` | `FILE_METADATA:<filename>:<size>` | Sends file metadata ahead of the binary payload. |
| Android → Mac | `Binary` | `<JPEG bytes>` | Streams the grabbed photo bytes for background decoding into `NSImage`. |
| Android → Mac | `Text` | `RELEASE_DROP` | Optional fallback release signal if triggered from the phone side. |
| Mac → Android | `Text` | `DROP_SUCCESS` | Confirms portal drop completion so the Android UI resets cleanly. |

---

## 🔧 Troubleshooting

<details>
<summary><strong>Android shows "Connected", but the Mac camera green light doesn't turn on after grabbing</strong></summary>

- Ensure `AirGrab.app` was built from `project.yml` via `xcodegen` (not plain `swift run`) so that `com.apple.security.device.camera` and `NSCameraUsageDescription` are embedded in the app bundle.
- Check **System Settings → Privacy & Security → Camera** on macOS and confirm **AirGrab** is toggled **ON**.

</details>

<details>
<summary><strong>Android stays stuck on "Discovering" and won't connect to Mac</strong></summary>

- Confirm both devices are on the **exact same Wi-Fi SSID** (not a corporate/guest network with AP/client isolation).
- On macOS, check **System Settings → Privacy & Security → Local Network** and allow **AirGrab**.
- Temporarily check if macOS Firewall is blocking incoming connections to `AirGrab`.

</details>

<details>
<summary><strong>Hand gesture isn't triggering reliably</strong></summary>

- Ensure adequate front-facing lighting so both MediaPipe (Android) and Apple Vision (macOS) can clearly track fingertip landmarks.
- Hold the pinch or closed fist steady for ~0.2s, then open your palm wide in front of the Mac webcam to trigger the drop portal.

</details>

---

<div align="center">

**Built with Kotlin, Jetpack Compose, MediaPipe, SwiftUI, and Apple Vision.**

*If you found AirGrab cool, consider giving the repo a ⭐!*

</div>
