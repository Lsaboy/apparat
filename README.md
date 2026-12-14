# ⬛ APPARAT — Offline Precision Pocket Instruments

> *"Weniger, aber besser — Less, but better"*  
> — **Dieter Rams**

**Apparat** is an open-source, 100% offline Android toolbox of **31 PDF, video, audio, photo, and developer utilities** — with zero ads, zero accounts, zero tracking, and no `INTERNET` permission.

Engineered with a Braun / Dieter Rams-inspired interface (`Classic Ivory` and `Atelier Charcoal` themes, 6 accent colours, adaptive tablet & Chromebook layouts, and **10 UI languages**), Apparat runs everything directly on your device using **PDFBox-Android**, **AndroidX Media3 Transformer** (hardware-accelerated codecs), **zip4j**, and **Jetpack Compose**.

Looking for Linux or Windows? See the [**Apparat Desktop**](https://github.com/Lsaboy/apparat-desktop) companion repository.

---

## 📲 Download & Install

| Source | How to get it | Notes |
|---|---|---|
| **Google Play Store** | [**Get Apparat on Google Play**](https://play.google.com/store/apps/details?id=com.omniforge.apparat) | Official Play Store release (`com.omniforge.apparat`). *(If you are joining testing, use the [Play testing opt-in link](https://play.google.com/apps/testing/com.omniforge.apparat).)* |
| **Direct APK (GitHub Releases)** | [**Download `Apparat-v1.7.0-release.apk`**](https://github.com/Lsaboy/apparat/releases/latest) | Signed with the official release key (`v1.7.0`, Android 10 / API 29+). Download and tap to sideload on your device. |

**Desktop version (Linux & Windows):** [**Apparat Desktop Releases**](https://github.com/Lsaboy/apparat-desktop/releases)

---

## 🛠️ All 31 Instruments

Everything processes locally on your device. Original files stay untouched unless you explicitly choose *Modify Original* in Settings.

### 📄 PDF Tools (9)
- **Remove PDF Password**: Enter the password once (or strip printing/copying restrictions) to export a permanent, unlocked PDF.
- **Protect PDF with Password**: Encrypt any PDF with **AES-256** password protection and optionally restrict printing or copying text.
- **Page Numbers & Watermark**: Add page numbers (`1`, `1 / 10`, `Page 1 of 10` across 6 positions, `Small` / `Medium` / `Large` sizing, custom start number, skip first page) and/or diagonal or straight text watermarks.
- **Sign PDF**: Draw your signature with your finger or import a signature photo, optionally stamp today's date, and drag it onto any page (or every page).
- **Organize PDF Pages**: Visual thumbnail grid to rotate, reorder, or delete pages from a PDF.
- **Compress PDF**: Shrink PDFs by recompressing embedded colour scans/photos by quality preset or to a **target size in KB/MB**, leaving crisp 1-bit scans and text intact.
- **Split PDF**: Split into multiple PDFs by custom page ranges (e.g. `1-3, 4-6`), fixed page intervals, or single ranges.
- **Merge PDFs**: Combine multiple PDFs in any order — handles password-protected inputs seamlessly.
- **PDF to Images**: Export all pages or a page range as JPEG or PNG at 150 or 300 DPI.

### 🎬 Video & Audio (6)
- **Video Shrinker**: Compress videos for Discord, WhatsApp, Email, custom resolution, or a **target size in MB**, with hardware-accelerated H.264, HEVC, or AV1 output (shown on capable devices).
- **Trim & Mute**: Visual frame-strip preview and range slider to trim clips, plus fast stream-copy audio removal without re-encoding.
- **Burn Subtitles & Captions**: Hardcode `.srt` or `.vtt` subtitle tracks into a video with adjustable text size.
- **Video to GIF**: Convert short clips into animated GIFs with configurable FPS, width, start offset, and duration.
- **Convert to MP4**: Transcode MKV, WEBM, MOV, and 3GP videos into universal MP4 (H.264, HEVC, or AV1 + AAC).
- **Extract Audio from Video**: Extract soundtracks to M4A (stream-copied when AAC) or uncompressed PCM WAV.

### 🖼️ Photo & Image (10)
- **Photos to PDF**: Combine multiple photos into an A4 PDF in your chosen order with automatic orientation handling.
- **Shrink Photo**: *Target size (KB)* mode hits portal limits (`20 / 50 / 100 / 200 / 500 KB` or custom) while preserving full resolution whenever quality alone suffices; *Manual* mode adjusts quality, max resolution, and format (JPEG, PNG, WEBP, or HEIC where supported).
- **Batch Photo Shrink**: Shrink multiple photos at once, each under the same KB limit.
- **Portal Photo Maker**: Crop and size photos or signatures to exact pixel dimensions and KB ranges for exam, passport, and KYC forms (built-in presets + custom specs).
- **Document Scanner**: Snap or pick a page/receipt, adjust auto-detected corners, perspective-straighten, and remove shadows in B&W, Grey, or Colour mode.
- **Palette & Color Extractor**: Extract dominant colours and copyable HEX swatches directly from photos.
- **Convert Image**: Batch-convert photos between JPEG, PNG, WEBP, and HEIC (where supported), with optional EXIF preservation. Opens AVIF and HEIC photos too.
- **EXIF Metadata Stripper**: Inspect hidden camera, timestamp, and GPS coordinates and strip all metadata losslessly.
- **Stitch Images**: Combine screenshots or photos vertically, side-by-side, or in a 2×2 grid with configurable spacing and background — zero watermarks.
- **Signature Cleaner**: Turn a photo of your handwritten signature on paper into a crisp **transparent PNG** (for signing PDFs) or **white JPEG** (optionally under 20/50/100 KB for portals), with auto-crop and ink colour selection.

### ⚡ Quick Utilities (6)
- **QR Code Studio**: Generate high-resolution QR codes for Wi-Fi, URLs, UPI payments, and plain text.
- **Checksum & Hash Verifier**: Compute MD5, SHA-1, SHA-256, and SHA-512 for any file or text and verify against an expected checksum.
- **JSON Formatter & Validator**: Prettify, minify, and validate JSON locally with syntax diagnostics.
- **Base64 Studio**: Encode or decode standard and URL-safe Base64; decoded PDFs and images can be saved directly as files.
- **Redact & Censor**: Permanently blackout, mosaic, or whiteout sensitive details on images and PDFs offline (redacted PDF pages are flattened into images so hidden text cannot be copied, and PDF metadata is stripped).
- **ZIP Archive Studio**: Create `.zip` archives (with optional **AES-256** password encryption) or inspect and extract existing `.zip` archives offline.

---

## 🌐 Languages, Tablets & Chromebooks

- **10 Languages:** English, Hindi (हिन्दी), Tamil (தமிழ்), Bengali (বাংলা), Telugu (తెలుగు), Marathi (मराठी), Gujarati (ગુજરાતી), Kannada (ಕನ್ನಡ), Malayalam (മലയാളം), and Punjabi (ਪੰਜਾਬੀ). Follows your phone's language or can be switched in Settings.
- **Adaptive Layouts:** Scales cleanly from phones (2-column grid) to tablets (3-column) and Chromebooks/foldables (4-column grid, max-width centred tool screens, optional touchscreen/camera manifest declarations).

---

## 🎨 Braun Industrial Design System

- **Dual-Mode Theming:** *Classic Ivory* (`#F5F3EC` warm matte ivory) and *Atelier Charcoal* (`#161618` studio dark), plus System Default.
- **6 Precision Accents & Dynamic Icons:** Braun Orange, Technical Slate, Cobalt Blue, Instrument Green, Amber Indicator, and Signal Red — plus Classic Ivory, Atelier Charcoal, and Android 13+ Monochrome Bento Caliper launcher icons.
- **Share Sheet & Chaining:** Share a file from any app into Apparat, share multiple photos to make a PDF or multiple PDFs to merge, chain outputs directly into the next tool, and track recent outputs on Home.
- **Reliable Background Jobs:** Long video/PDF operations run in an Android Foreground Service (`ToolJobService`) with progress notifications.

---

## 🔒 Privacy & Security by Architecture

- **100% Offline:** `android.permission.INTERNET` is completely omitted — zero network requests, zero telemetry, zero ads.
- **Scoped Storage:** Uses Android Storage Access Framework (SAF) and MediaStore with no broad storage permissions.
- **Settings-Only Backups:** Android backup rules (`data_extraction_rules.xml` / `full_backup_content.xml`) restrict cloud backup and device transfer solely to `apparat_settings.xml` — never your documents, photos, or crash logs.

---

## 🚀 Building from Source

**Developer docs:** [`docs/PROJECT_GUIDE.md`](docs/PROJECT_GUIDE.md) · [`docs/PLAY_STORE_GUIDE.md`](docs/PLAY_STORE_GUIDE.md) · [`docs/PRIVACY_POLICY.md`](docs/PRIVACY_POLICY.md)

### Requirements
- JDK 17 (`export JAVA_HOME=/path/to/jdk17`)
- Android SDK (`compileSdk 37`, `targetSdk 36`, `minSdk 29` / Android 10+)

### Build & Test Commands
```bash
./gradlew :app:testDebugUnitTest   # run all 263+ JVM unit tests
./gradlew assembleDebug            # -> app/build/outputs/apk/debug/Apparat-debug.apk
./gradlew assemblePreview          # R8-minified, debug-signed build for phone testing
./gradlew :app:assembleRelease     # R8-minified, release-signed APK
./build-release.sh                 # -> app/build/outputs/bundle/release/Apparat-release.aab (Play Console)
```

> Release builds require `keystore.properties` and `release.keystore` (generated once via `./scripts/generate-keystore.sh`). Never commit keys or upload `preview` builds to Google Play.
