# Comprehensive Build & Run Guide — FFmpeg Interlace Encoder

This guide walks through setting up your environment, building debug and release APKs, running unit tests, signing releases, and running **FFmpeg Interlace Encoder** (`com.csj486.ffmpeginterlacer`) locally or in CI.

---

## 1. Prerequisites

| Tool | Minimum / Recommended Version |
| :--- | :--- |
| **Android Studio** | Ladybug / Meerkat / Narwhal (2024.3+) |
| **JDK** | JDK 21 (required for AGP 9.1.1 and Robolectric Android SDK 36 unit tests; Java 11 bytecode target) |
| **Android SDK** | Compile SDK 36, Build Tools 36.x, Platform Tools |
| **Git** | Any recent version |
| **Target Device / Emulator** | Android 7.0 (API 24) or higher (`arm64-v8a`, `armeabi-v7a`, `x86_64`, or `x86`) |

> **Note:** No NDK, CMake, or C/C++ toolchain is required. Native FFmpeg binaries are pulled automatically from Maven Central via `com.antonkarpenko:ffmpeg-kit-full-gpl:2.2.3`.

---

## 2. Clone & Open in Android Studio

```bash
git clone <your-repository-url>
cd ffmpeg-interlace-encoder
```

1. Launch **Android Studio** and select **Open**.
2. Choose the repository root directory (the folder containing `settings.gradle.kts`).
3. Wait for Gradle Sync to finish and download `com.antonkarpenko:ffmpeg-kit-full-gpl:2.2.3` from Maven Central.
4. Select an Android device (USB debugging enabled) or an Android Virtual Device (AVD).
5. Click **Run ▶** (`Shift+F10` / `Ctrl+R`).

---

## 3. Command-Line Build Instructions

### 3.1 Generate Local Debug Keystore (if not present)

`app/build.gradle.kts` uses `debug.keystore` at the repository root for consistent debug builds:

```bash
keytool -genkey -v \
  -keystore debug.keystore \
  -storepass android \
  -alias androiddebugkey \
  -keypass android \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
```

### 3.2 Run Pure Kotlin Unit Tests

All FFmpeg command generation logic lives in the pure Kotlin class `com.example.engine.FFmpegCommandBuilder` with exhaustive JUnit tests (`FFmpegCommandBuilderTest`):

```bash
./gradlew :app:testDebugUnitTest
```

### 3.3 Build Debug APK

```bash
./gradlew :app:assembleDebug
```

Output location:
```
app/build/outputs/apk/debug/app-debug.apk
```

### 3.4 Build Signed Release APK

1. Create a release upload keystore (keep it private and never commit it to Git):
   ```bash
   keytool -genkey -v \
     -keystore my-upload-key.jks \
     -alias upload \
     -keyalg RSA \
     -keysize 2048 \
     -validity 10000
   ```
2. Export signing environment variables:
   ```bash
   export KEYSTORE_PATH="$(pwd)/my-upload-key.jks"
   export STORE_PASSWORD="your_store_password"
   export KEY_PASSWORD="your_key_password"
   ```
3. Build the release APK:
   ```bash
   ./gradlew :app:assembleRelease
   ```

Output location:
```
app/build/outputs/apk/release/app-release.apk
```

---

## 4. Automated GitHub Actions CI & Releases

The workflow at `.github/workflows/build.yml` automatically:
1. Runs `./gradlew :app:testDebugUnitTest`.
2. Builds per-ABI (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`) and universal APKs using `-PsplitApks=true` for both **Debug** and **Release**:
   - Debug: `apk-debug-arm64-v8a.apk`, `apk-debug-armeabi-v7a.apk`, `apk-debug-x86.apk`, `apk-debug-86_64.apk`, `apk-debug-universial.apk`
   - Release: `apk-release-arm64-v8a.apk`, `apk-release-armeabi-v7a.apk`, `apk-release-x86.apk`, `apk-release-86_64.apk`, `apk-release-universial.apk`
3. Uploads both Debug and Release APK bundles as GitHub Actions build artifacts.
4. Publishes all 10 APKs to **GitHub Releases** on tag pushes (`v*`), `main`/`master` pushes, or manual workflow dispatch.

To build split APKs locally via CLI:
```bash
./gradlew :app:assembleDebug :app:assembleRelease -PsplitApks=true
```

### Configuring Production Release Signing Secrets in GitHub
By default, if secrets are absent, the CI workflow generates a temporary signing keystore so release builds still succeed out-of-the-box. For production releases with a consistent signing identity, add these **Repository Secrets** (`Settings → Secrets and variables → Actions`):

| Secret Name | Value |
| :--- | :--- |
| `KEYSTORE_BASE64` | Base64-encoded contents of `my-upload-key.jks` (`base64 -w 0 my-upload-key.jks`) |
| `STORE_PASSWORD` | Keystore password |
| `KEY_PASSWORD` | Key password for alias `upload` |

---

## 5. Project Structure

```
├── .github/workflows/build.yml                     # CI workflow building apk-debug.apk & apk-release.apk + GitHub Release
├── app/
│   ├── build.gradle.kts                            # App module config (applicationId = com.csj486.ffmpeginterlacer)
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml                 # SAF-first manifest + Android 15+ mediaProcessing FGS
│       │   └── java/com/example/
│       │       ├── MainActivity.kt                 # Single-activity Compose shell + SAF launchers
│       │       ├── engine/
│       │       │   ├── EncoderModels.kt            # Pure Kotlin models, presets, audio/video enums
│       │       │   └── FFmpegCommandBuilder.kt     # Pure Kotlin FFmpeg command generator
│       │       ├── ffmpeg/
│       │       │   └── FFmpegRuntimeBridge.kt      # Safe com.antonkarpenko.ffmpegkit bridge + Preview Mode fallback
│       │       ├── service/
│       │       │   └── EncodingForegroundService.kt# mediaProcessing foreground service + WakeLock
│       │       ├── data/
│       │       │   └── PresetRepository.kt         # DataStore persistence for custom presets & theme
│       │       ├── viewmodel/
│       │       │   └── EncoderViewModel.kt         # MVVM StateFlow state & batch queue coordinator
│       │       └── ui/
│       │           ├── theme/                      # Material 3 Broadcast dark/light theme & bundled fonts
│       │           ├── components/                 # Analyzer, DVD-5/9 fit bar, terminal, scanline badge
│       │           └── screens/                    # Studio, Queue, Preview/Fields, Presets/GPL screens
│       └── test/java/com/example/engine/
│           └── FFmpegCommandBuilderTest.kt         # Unit tests for all presets, field orders, and audio options
├── BUILD_GUIDE.md
└── README.md
```

---

## 6. Troubleshooting

- **"Preview Mode" Banner Appears:** The app deliberately catches native library load failures (for example on unsupported emulator ABIs) without crashing. Verify your device ABI matches those bundled in `ffmpeg-kit-full-gpl:2.2.3`.
- **Android 13+ Notification Not Shown During Encode:** Grant the `POST_NOTIFICATIONS` permission when prompted so the Foreground Service progress bar appears in the shade.
- **`.vob` / `.mpg` Extension Changed by File Manager:** The app always invokes `CreateDocument("application/octet-stream")` for MPEG-2 outputs so Android's Storage Access Framework preserves `.vob`, `.mpg`, and `.mpeg` extensions verbatim.
