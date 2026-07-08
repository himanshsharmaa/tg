# TrafficGuard (UNCLE) iOS Application

This directory contains the native iOS implementation of the TrafficGuard (UNCLE) edge client. The application is built using **Swift 5.10**, **SwiftUI**, and **SwiftData** (requires iOS 17+).

---

## 📁 Codebase Directory Structure

```
ios/TrafficGuard/
├── TrafficGuardApp.swift        # Application Entry Point & SwiftData Setup
├── Models/
│   └── BufferedFrame.swift      # SwiftData entity model mapping the Room DB schema
├── Core/
│   ├── Camera/
│   │   └── FrameProcessor.swift # AVFoundation video grabber & GPU down-sampling
│   ├── Location/
│   │   └── LocationManager.swift# Continuous CoreLocation background tracking
│   └── Network/
│       ├── APIService.swift     # REST client for offline batch uploads
│       └── WebSocketManager.swift# Binary frame encoder & WebSocket client
└── UI/
    ├── Theme/
    │   └── Theme.swift          # Custom Colors and Neumorphic modifiers
    ├── Components/
    │   ├── PointyHexagon.swift  # Pointy-topped hexagon vector shape
    │   └── NeumorphicCard.swift # Custom buttons and input fields
    └── Views/
        ├── DashboardView.swift  # Console metrics, gauges, and settings panel
        └── LiveDetectionView.swift# Camera viewfinder and live ingestion toggles
```

---

## 🚀 Setup & Build Instructions

To build and run the iOS client, follow these steps on a macOS machine:

### 1. Create Xcode Project
1. Open **Xcode** (version 15.0+ is required for SwiftData).
2. Choose **File > New > Project...** and select **App** under iOS.
3. Configure the following options:
   *   **Product Name**: `TrafficGuard`
   *   **Organization Identifier**: `com.astr.uncle` (or your company domain)
   *   **Interface**: `SwiftUI`
   *   **Language**: `Swift`
4. Click Next and create the project on your disk.

### 2. Import Sources
1. Delete the default generated `ContentView.swift` and `TrafficGuardApp.swift` in the Xcode file manager.
2. Drag the `TrafficGuard` folder from this directory (`ios/TrafficGuard`) and drop it into your Xcode Project Navigator.
3. In the dialog box:
   *   Ensure **Copy items if needed** is checked.
   *   Select **Create groups** for folders.
   *   Ensure the `TrafficGuard` target is selected.

### 3. Configure Signing & Background Capabilities
Since this app uses continuous background location updates to remain active and process feeds when the screen is locked:
1. Select the top-level **TrafficGuard** node in the Xcode file manager.
2. Go to the **Signing & Capabilities** tab.
3. Click the **+ Capability** button in the top-left corner.
4. Search for and add **Background Modes**.
5. In the checklist under Background Modes, check **Location updates**.

### 4. Configure Privacy Permissions (Info.plist)
The app requests access to the device camera and GPS data. You must add usage explanations:
1. Click the **Info** tab in your target settings (or open `Info.plist`).
2. Add the following keys with descriptive text:
   *   `Privacy - Camera Usage Description`: `"TrafficGuard requires camera access to process video frames for traffic safety violations."`
   *   `Privacy - Location Always and When In Use Usage Description`: `"TrafficGuard requires continuous location access to map traffic speed telemetry."`
   *   `Privacy - Location When In Use Usage Description`: `"TrafficGuard requires location access to map speed telemetry."`

### 5. Build and Deploy
1. Connect a physical iOS device via USB (recommended for camera and CoreLocation testing).
2. Select your device as the active build scheme destination.
3. Click the **Play** (Run) button (or press `Cmd + R`) to compile and install.

---

## ⚡ Core Feature Parity Check

*   **No Third-Party Dependencies**: The entire project uses native framework APIs (URLSession, AVFoundation, SwiftData, CoreLocation, and CoreImage). You do not need to configure Cocoapods or Swift Package Manager dependencies.
*   **Encrypted Storage**: Buffered frames are cached in SwiftData with local system file-level data protection. User authorization tokens are encrypted inside the Apple Secure Enclave via Keychain Services.
*   **Dual Ingestion Channels**:
    - **WebSocket (Online)**: Streams frame packets (JSON metadata length + JSON text + raw JPEG bytes) to the server gateway, updating UI latency metrics.
    - **REST (Offline)**: Automatically caches frames to the SwiftData buffer during connection drops and posts batches to the `/api/v1/frames/upload` endpoint when GPS connectivity indicators show restoration.
