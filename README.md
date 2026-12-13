# FFmpeg Interlace Encoder

A broadcast-grade Android video mastering app built in **Kotlin** and **Jetpack Compose (Material 3)** for true **MPEG-2 Interlacing (DVD-Video / DVR)** and **Full-Motion H.264 De-interlacing**, powered by `com.antonkarpenko:ffmpeg-kit-full-gpl:2.2.3`.

- **Application ID:** `com.csj486.ffmpeginterlacer`
- **Minimum SDK:** Android 7.0 (API 24)
- **Target / Compile SDK:** Android 16 (API 36)
- **License:** GNU GPL-3.0

---

## Features

### Mode 1: Interlace Encoder (MPEG-2)
- **Broadcast Standards:** PAL 576i (`720x576`, 25 fps / 50 fields, GOP 15) and NTSC 480i (`720x480`, 30000/1001 fps / 59.94 fields, GOP 18).
- **Field Order:** Top Field First (`tinterlace=mode=interleave_top`, `setfield=tff`) and Bottom Field First (`tinterlace=mode=interleave_bottom`, `setfield=bff`). Never uses the deprecated `-top` option.
- **Presets:**
  - `DVD-Video` (`-f dvd`, Full D1 `720w`)
  - `DVR XP` (9 Mbps, `-f vob`, Full D1 `720w`)
  - `DVR SP` (5 Mbps, `-f vob`, Full D1 `720w`)
  - `DVR LP` (2.5 Mbps, `-f vob`, Half D1 `352w`)
  - `DVR EP` (1.5 Mbps, `-f vob`, Half D1 `352w`)
- **Aspect & Framing:** `4:3` or `16:9` with Letterbox, Pillarbox, or Crop.
- **Strict Filter Order:** `(yadif=mode=send_field if interlaced)` → optional denoise/sharpen → `scale`/`pad`/`crop` → `[low-fps interlacex2]` → `fps=50` or `60000/1001` → `tinterlace` → `setfield`.
- **Flicker Filter:** `off` / `vlpf` / `cvlpf`.
- **DVD Bitrate Compliance:** `mpeg2video`, `yuv420p`, `-flags +ildct+ilme -alternate_scan 1`, `-bufsize 1835008`, `-maxrate` up to `9800k`, automatically capped so `video + audio` stays strictly under `10.08 Mbps`.
- **Audio (48000 Hz only):**
  - `AC-3` (2.0 or 5.1, max `448k`)
  - `DVD LPCM` (`pcm_dvd`, 16-bit `s16`, 2.0 only)
  - `DTS` (`dca -strict -2`, 2.0 or 5.1, `768k` or `1536k`)
  - Stereo-to-5.1 uses `surround=chl_out=5.1` (preserves native 5.1 sources).
- **Output Formats:** `.VOB`, `.MPEG`, `.MPG` saved via Storage Access Framework as `application/octet-stream` so extensions stay intact, always forcing `-f dvd` or `-f vob` so `.mpg`/`.mpeg` never fall back to MPEG-1. Outputs are DVD-compliant MPEG-2 program streams (not an authored `VIDEO_TS` disc structure).

### Mode 2: De-interlace Encoder (H.264)
- **De-interlacing:** `yadif=mode=send_field` (default full motion), basic `yadif=1`, or `bwdif` with `auto` / `TFF` / `BFF` parity.
- **Frame Rate:** Full-motion PAL `50` fps or NTSC `59.94` fps (`60000/1001`) only.
- **Resolutions:** `720p`, `1080p`, `2K (2560x1440)`, `4K (3840x2160)` — converts anamorphic sources to square pixels (`setsar=1`) with Lanczos scaling and aspect-preserving padding.
- **Encoders:** `libx264` (CRF or Target Bitrate) or `h264_mediacodec` (hardware) in `.mp4` with `-movflags +faststart`.
- **AAC Audio:** 2.0 or 5.1 (`surround=chl_out=5.1` upmix), `48 kHz` or `96 kHz`, `640k` default. Automatically caps stereo at 48 kHz to `576k` with an inline explanation of the AAC-LC 6144-bit/frame specification limit.

### Low Frame Rate & Film Cadence Rules
- Sources below `50` / `59.94` fps (after any de-interlacing) automatically double via `tinterlace=mode=interlacex2` before `fps=`.
  - **Mode 1:** Applied before interleaving.
  - **Mode 2:** Followed by `yadif=mode=send_frame:deint=interlaced` to clean combed in-between frames.
- **Mode 1 Film Options:** `25p PsF` (PAL), `4% Speed-Up` (24p → PAL), and `3:2 Pulldown Telecine` (23.976p → NTSC).

### Studio Utilities
- **Source Analyzer:** FFprobe + `idet` field-order detection with one-tap Suggested Settings.
- **Batch Queue & Trim:** Queue multiple files with custom start/end trim timestamps.
- **10-Second Test Encode, Before/After Preview & Top/Bottom Field Viewer.**
- **Optional Filters:** Denoise (`hqdn3d`), Sharpen (`unsharp`), Loudness Normalization (`loudnorm`).
- **DVD-5 / DVD-9 Fit Bar** & Storage Free-Space Check.
- **Live Command Viewer, Copy & Custom Editor.**
- **Background Encoding:** Android 15+ `mediaProcessing` Foreground Service with wake lock, live progress, speed, ETA, cancel, and exportable logs.
- **Preview Mode Resilience:** If native FFmpeg binaries cannot load on a given ABI/emulator, the app displays a clear Preview Mode notice, keeps command generation active, and never fakes an encode.

---

## Installation

### Option 1: Install from GitHub Releases (Recommended)
1. Open the repository **Releases** page.
2. Download `apk-release.apk` (or `apk-debug.apk` for testing).
3. Transfer the APK to your Android device (Android 7.0+ / API 24+).
4. Enable **Install unknown apps** for your file manager/browser if prompted and install.

### Option 2: Build from Source
See [BUILD_GUIDE.md](BUILD_GUIDE.md) for full Android Studio and Gradle CLI instructions.

---

## Usage Instructions

1. **Select a Source Video:** In the **Studio** tab, tap **Pick Video** (uses Android Storage Access Framework — no broad storage permissions required). FFprobe + `idet` will automatically inspect resolution, frame rate, audio channels, and field order.
2. **Apply Recommendations (Optional):** Tap **Apply** on the Suggested Settings card to pre-configure PAL/NTSC, aspect ratio, and parity.
3. **Choose Mode & Settings:** Toggle between **MPEG-2 Interlace** and **H.264 De-interlace**, select preset, field order, audio codec, filters, and optional trim range.
4. **Verify Budget & Command:** Check the **DVD-5 / DVD-9 Fit Bar** and inspect/copy/edit the generated FFmpeg command.
5. **Inspect Before Encoding:** Open the **Preview** tab to render Before/After frames, inspect Top vs Bottom fields (`separatefields`), or run a **10s Test Clip**.
6. **Encode or Batch Queue:** Tap **Encode Now** or **Add to Queue**, choose the destination via SAF, and monitor live speed/ETA/logs in the **Queue** tab. Encoding continues in the foreground service even with the screen turned off.

---

## License (GNU GPL-3.0)

This application bundles `com.antonkarpenko:ffmpeg-kit-full-gpl:2.2.3` containing GPL-licensed components (FFmpeg, `libx264`, etc.) and is distributed under the **GNU General Public License v3.0 (GPL-3.0)**.
