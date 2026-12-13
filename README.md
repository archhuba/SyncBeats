# SyncBeats

An experimental Android project built just for fun with **Gemini**, exploring synchronized group audio playback, queue management, and peer-to-peer/local device connectivity over local networks and Wi-Fi Direct.

> **Disclaimer:** This project was created purely as a personal, fun experiment using **Gemini**. I haven't thoroughly reviewed or mastered every line of the codebase, so some features, edge cases, or implementation details may still be incomplete or experimental.

---

## Overview

**SyncBeats** is a Kotlin + Gradle Android application structured around hosting or joining a local listening session ("party"), discovering nearby devices, serving/streaming local audio files, managing shared playback queues, and coordinating playback state across peers.

---

## Project Structure

```text
SyncBeats-main/
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/
│       ├── androidTest/java/com/example/
│       │   └── ExampleInstrumentedTest.kt
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/example/
│       │   │   ├── MainActivity.kt
│       │   │   ├── audio/
│       │   │   │   ├── AudioMetadataHelper.kt
│       │   │   │   ├── PartyPlaybackService.kt
│       │   │   │   └── SyncAudioEngine.kt
│       │   │   ├── data/
│       │   │   │   ├── SavedTracksRepository.kt
│       │   │   │   └── UserPreferencesRepository.kt
│       │   │   ├── model/
│       │   │   │   └── PartyModels.kt
│       │   │   ├── network/
│       │   │   │   ├── LanDiscoveryManager.kt
│       │   │   │   ├── LocalMediaHttpServer.kt
│       │   │   │   ├── NetworkUtils.kt
│       │   │   │   ├── PartyCodeTranslator.kt
│       │   │   │   ├── PartyGuestClient.kt
│       │   │   │   ├── PartyHostServer.kt
│       │   │   │   ├── PartyProtocol.kt
│       │   │   │   ├── QrCodeHelper.kt
│       │   │   │   ├── SetupReadinessManager.kt
│       │   │   │   └── WifiDirectManager.kt
│       │   │   ├── ui/
│       │   │   │   ├── TrailSyncApp.kt
│       │   │   │   ├── components/
│       │   │   │   │   ├── FormatUtils.kt
│       │   │   │   │   ├── PartySheets.kt
│       │   │   │   │   ├── QrAndSetupSheets.kt
│       │   │   │   │   └── QrScannerSheet.kt
│       │   │   │   ├── screens/
│       │   │   │   │   ├── CrewScreen.kt
│       │   │   │   │   ├── PartyScreen.kt
│       │   │   │   │   ├── QueueScreen.kt
│       │   │   │   │   └── SavedScreen.kt
│       │   │   │   ├── theme/
│       │   │   │   │   ├── Color.kt
│       │   │   │   │   ├── Theme.kt
│       │   │   │   │   └── Type.kt
│       │   │   │   └── viewmodel/
│       │   │   │       └── TrailSyncViewModel.kt
│       │   │   └── res/
│       │   └── test/java/com/example/
│       │       ├── ExampleRobolectricTest.kt
│       │       ├── ExampleUnitTest.kt
│       │       └── PartyProtocolTest.kt
│       └── ...
├── build.gradle.kts
├── gradle.properties
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/gradle-wrapper.properties
├── metadata.json
└── settings.gradle.kts
```

---

## Key Modules

* **Audio (`audio/`):** `SyncAudioEngine`, `PartyPlaybackService`, and `AudioMetadataHelper` handle synchronized audio playback, foreground/background playback service lifecycle, and track metadata extraction.
* **Networking & Session Sync (`network/`):** `WifiDirectManager`, `LanDiscoveryManager`, `LocalMediaHttpServer`, `PartyHostServer`, `PartyGuestClient`, `PartyProtocol`, `PartyCodeTranslator`, `QrCodeHelper`, `SetupReadinessManager`, and `NetworkUtils` cover peer discovery, local HTTP media streaming, QR/party-code pairing, setup readiness checks, and host/guest synchronization.
* **Data & Models (`model/`, `data/`):** `PartyModels`, `SavedTracksRepository`, and `UserPreferencesRepository` define session/track models, saved tracks storage, and user preferences.
* **UI & State (`ui/`, `viewmodel/`):** `MainActivity`, `TrailSyncViewModel`, `TrailSyncApp`, screens (`PartyScreen`, `QueueScreen`, `SavedScreen`, `CrewScreen`), interactive bottom sheets (`PartySheets`, `QrAndSetupSheets`, `QrScannerSheet`), and custom theme/typography resources.
* **Tests (`test/`, `androidTest/`):** Includes `PartyProtocolTest`, standard unit tests, Robolectric tests, and instrumented Android tests.

---

## Getting Started

1. **Clone the repository:**
   ```bash
   git clone https://github.com/archhuba/SyncBeats.git
   ```
2. **Open in Android Studio:** Import the project into Android Studio and let Gradle sync dependencies via `gradle/libs.versions.toml`.
3. **Environment Configuration:** Check `.env.example` and `gradle.properties` if any local configuration values are required.
4. **Build & Run:** Deploy the `app` module to physical Android devices (recommended for testing Wi-Fi Direct and local network discovery).

---

## Notes

* Built purely for fun and experimentation with **Gemini**.
* Peer-to-peer and local network discovery features require physical devices on the same network or with Wi-Fi Direct enabled, along with the necessary runtime permissions.
