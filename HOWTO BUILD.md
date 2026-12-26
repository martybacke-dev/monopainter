# How to Build, Install, and Maintain Monopainter

A self-contained reference for building, testing, installing, and maintaining **Monopainter** on Windows (Git Bash / PowerShell) and Linux/macOS, especially after time away from the project.

---

## Quick Reference (Cheat Sheet)

```bash
# 1. Run fast host-side Java unit checks (no tablet required)
bash scripts/test_document.sh

# 2. Build debug APK, test APK, and run Android Lint (run in Git Bash on Windows)
bash ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug

# 2b. Build a shareable debug Monopainter.apk (no release keystore needed)
bash ./gradlew :app:packageMonopainterApk
#     -> app/build/outputs/apk/dist/Monopainter.apk

# 2c. Build an official signed release Monopainter.apk (recommended for public distribution)
bash scripts/prepare_release.sh
#     -> dist/Monopainter.apk (+ dist/VERSION, dist/SHA256SUMS)

# 3. Verify connected Supernote tablet (Manta = 1920x2560, Nomad = 1404x1872)
adb devices -l
adb shell wm size

# 4. Install in-place (preserves drawings and settings) and relaunch
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n io.github.mpdairy.monopainter/io.github.mpdairy.monopaint.PaintActivity
```

> **Windows note:** This repository includes `gradlew` (a Unix shell script) and bash helper scripts under `scripts/`, with **no `gradlew.bat`**. Run Gradle and script commands via **Git Bash** (e.g., `bash ./gradlew ...` from PowerShell, or directly inside a Git Bash terminal).

---

## 1. Prerequisites & Machine Setup

### Required Toolchain Versions

| Component | Required Version | Notes |
| --- | --- | --- |
| **JDK** | **21** | Set `JAVA_HOME` (e.g., `C:\Program Files\Java\jdk-21`). |
| **Android SDK Platform** | **API 34** | `compileSdk 34`, `targetSdk 34`, `minSdk 27`. |
| **Android Build-Tools** | **34.0.0** | Used by Gradle and `scripts/prepare_release.sh`. |
| **Android NDK** | **27.0.12077973** | Compiles native C libraries (`monopaint_display`, `fasteink`) for `arm64-v8a` only. |
| **CMake** | **3.22.1** | Installed via Android Studio SDK Manager → SDK Tools. |
| **Android Platform-Tools** | Latest | Provides `adb` on `PATH`. |
| **Git + Bash** | Latest | On Windows, install **Git for Windows** (provides `bash.exe`). |
| **Gradle** | `9.7.1` (wrapper) | Bundled via `./gradlew`; Android Gradle Plugin is `8.7.3`. |

### Environment Variables

There is intentionally **no `local.properties`** checked into Git. Gradle relies on `ANDROID_HOME` (and `JAVA_HOME`):

- **Windows (PowerShell):**
  ```powershell
  $env:JAVA_HOME    = "C:\Program Files\Java\jdk-21"
  $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"   # e.g. C:\Users\marty\AppData\Local\Android\Sdk
  ```
- **Windows (Git Bash):**
  ```bash
  export JAVA_HOME="/c/Program Files/Java/jdk-21"
  export ANDROID_HOME="$LOCALAPPDATA/Android/Sdk"
  ```
- **Linux / macOS:**
  ```bash
  export ANDROID_HOME="$HOME/Android/Sdk"
  ```

Verify your toolchain before building:

```powershell
# PowerShell
java -version
adb version
echo "JAVA_HOME=$env:JAVA_HOME"
echo "ANDROID_HOME=$env:ANDROID_HOME"
```

---

## 2. Cloning & Submodule Management (`fasteink`)

Low-latency direct e-ink screen updates come from the [`fasteink`](https://github.com/mpdairy/fasteink) git submodule at `fasteink/`, wired into Gradle as `:fasteink` (`fasteink/android`) in `settings.gradle`.

### Fresh Clone

```bash
git clone --recurse-submodules <repo-url>
```

### Existing Clone (if `fasteink/` is empty)

```bash
git submodule update --init --recursive
```

### Updating `fasteink`

1. Make and commit changes in the `fasteink` repository (or inside `fasteink/`).
2. Run its C11 desktop test suite (requires `cc` with ASan/UBSan, e.g. on Linux/WSL/macOS):
   ```bash
   bash fasteink/scripts/test_core.sh
   ```
3. In the Monopainter repo root, stage and commit the updated submodule pointer (`git add fasteink`).

---

## 3. App Identity, Folders & Side-by-Side Installs

Understanding the IDs prevents accidentally overwriting the wrong app or looking in the wrong folder:

| Build Variant | Android `applicationId` | Shared Drawing Folder | Export Folder (Supernote) |
| --- | --- | --- | --- |
| **Monopainter (regular)** | `io.github.mpdairy.monopainter` | `Document/Monopainter` | `EXPORT/Monopainter` |
| **Isolated device checks** (`-PisolatedChecks`) | `io.github.mpdairy.monopainter.checks` | `Document/Monopainter checks` | `EXPORT/Monopainter checks` |
| **Upstream MonoPaint** (separate app) | `dev.tilesmile.supernote.paint` | `Document/MonoPaint` | `EXPORT/MonoPaint` |

- **Java package / Android namespace:** `io.github.mpdairy.monopaint` (shared across all builds).
- **Main launcher activity:** `io.github.mpdairy.monopaint.PaintActivity`.
- **Coexistence:** Because `applicationId` is `io.github.mpdairy.monopainter`, Monopainter installs cleanly **alongside** upstream MonoPaint (`dev.tilesmile.supernote.paint`) without touching its drawings or settings.
- **Version fields:** Set in `app/build.gradle` (`versionCode` and `versionName`). Always increment `versionCode` for every release.

---

## 4. Building the Application

### Standard Debug Build + Test APK + Lint

Run from the repository root (in Git Bash, or via `bash -c ...` from PowerShell):

```bash
bash ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

If `ANDROID_HOME` is not set in your shell environment, prefix it:

```bash
ANDROID_HOME="$HOME/Android/Sdk" bash ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
```

### Build Outputs

- **Debug App APK:** `app/build/outputs/apk/debug/app-debug.apk`
- **Shareable Debug `Monopainter.apk`:** `app/build/outputs/apk/dist/Monopainter.apk` (created by `bash ./gradlew :app:packageMonopainterApk`)
- **Signed Release `Monopainter.apk`:** `dist/Monopainter.apk` (created by `bash scripts/prepare_release.sh`; see Section 8)
- **Instrumentation Test APK:** `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`
- **Build Metadata:** `app/build/outputs/apk/debug/output-metadata.json`
- **Lint Report:** `app/build/reports/lint-results-debug.html`

### Building `Monopainter.apk` to Share

There are two ways to produce a `Monopainter.apk` file for other people:

1. **Quick share / beta testing (debug-signed, no keystore setup needed):**
   ```bash
   bash ./gradlew :app:packageMonopainterApk
   ```
   Outputs `app/build/outputs/apk/dist/Monopainter.apk`. Anyone can sideload this APK, but it is debuggable and signed with your machine's local debug key (`~/.android/debug.keystore`).
2. **Public distribution (recommended — release-signed):**
   ```bash
   bash scripts/prepare_release.sh
   ```
   Outputs `dist/Monopainter.apk`, non-debuggable, zipaligned, and signed with your own persistent release keystore so future updates install cleanly over older versions without forcing users to uninstall. See **Section 8** below.

### Isolated Test Build (Optional)

To build a completely separate `.checks` install with its own drawing library so automated tests cannot touch your personal drawings:

```bash
bash ./gradlew -PisolatedChecks :app:assembleDebug :app:assembleDebugAndroidTest
```

### Clean Build

If native C/CMake or Gradle caches get out of sync:

```bash
bash ./gradlew clean
```

---

## 5. Connecting & Identifying a Supernote Tablet

1. Connect the Supernote to your computer via USB.
2. Confirm ADB sees it:
   ```bash
   adb devices -l
   ```
3. **Tell Manta and Nomad apart by screen size — NOT model name:**
   > Over ADB, the **Supernote Manta** also reports its model as `Supernote_Nomad` (`Build.MODEL`). Never rely on `model:` in `adb devices -l`.

   Run:
   ```bash
   adb shell wm size
   ```
   - **Manta:** `Physical size: 1920x2560`
   - **Nomad:** `Physical size: 1404x1872`

4. If more than one device is connected, pass `-s <SERIAL>` to every `adb` command (using the serial shown by `adb devices`).

---

## 6. Installing & Updating Safely on the Tablet

### Safe Update Workflow (Preserves Drawings & Settings)

Always update **in place** with `adb install -r`. **Never** run `adb uninstall` or `adb shell pm clear` during a routine update—doing so deletes app-private recovery files, preferences, and any unexported private drawings.

1. **Before replacing the APK:** If Monopainter is open on the tablet, finish any active stroke so it saves the current page and settings.
2. **Install in place:**
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
3. **Immediately reopen the app:** Android stops the running process during package replacement, so relaunch it right away:
   ```bash
   adb shell am start -n io.github.mpdairy.monopainter/io.github.mpdairy.monopaint.PaintActivity
   ```
4. **Verify it is running and restored your session:**
   ```bash
   adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity"
   ```
   *(In PowerShell: `adb shell dumpsys activity activities | Select-String "mResumedActivity|topResumedActivity"`)*

   Confirm on the tablet that your previous drawing and page returned cleanly.

### Checking What Is Currently Installed

```bash
# List installed paint packages
adb shell pm list packages | grep -E "mono|paint"

# Check versionCode, versionName, and lastUpdateTime
adb shell dumpsys package io.github.mpdairy.monopainter | grep -E "versionCode|versionName|lastUpdateTime"
```

---

## 7. Testing & Verification

### A. Host-Side Java Unit Checks (Fast, No Tablet Needed)

Compiles and runs all pure-Java check suites (document, layers, masks, paper texture, tools, brush system, books, recovery codecs, wet watercolor, fills, shapes, selection, viewport, gestures, export sizing, tooltips, device rules):

```bash
bash scripts/test_document.sh
```

Run this after **every** code change. It takes only a few seconds and does not require the Android SDK.

### B. Native `fasteink` Core Checks

Compiles `fasteink` C11 core against a fake driver with AddressSanitizer and UndefinedBehaviorSanitizer:

```bash
bash fasteink/scripts/test_core.sh
```

### C. On-Device Instrumentation Suites

Keep the tablet awake and in the foreground while running instrumentation tests.

#### On the regular install:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e paintOnly true \
  io.github.mpdairy.monopainter.test/io.github.mpdairy.monopaint.WidthInstrumentation
```

#### On an isolated `.checks` install (recommended for heavy testing):

```bash
bash ./gradlew -PisolatedChecks :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e paintOnly true \
  io.github.mpdairy.monopainter.checks.test/io.github.mpdairy.monopaint.WidthInstrumentation
```

#### Available Instrumentation Suite Flags (`-e <flag> true`)

| Flag | What It Tests |
| --- | --- |
| `paintOnly` | Core painting, undo, direct e-ink display |
| `brushOnly` | Brush raster, tilt, heads/presets, wet watercolor |
| `brushPerfOnly` | Isolated brush CPU benchmark (no document changes) |
| `pickerOnly` | Tool picker, brush slots, settings panels, custom brushes |
| `layersOnly` | Layer stack, opacity, visibility, clear scopes, 8-layer autosave |
| `storageOnly` | File save/load, overwrite protection, backups, recovery |
| `nomadOnly` | Nomad Simulation Mode on Manta, compact UI, rotation prompt |
| `pagesOnly` | Multi-page navigation and thumbnail grid (including 100-page scroll) |
| `fullscreenOnly` | Full-screen layouts, multi-finger undo/redo, page expansion |
| `edgeBarsOnly` | Edge/corner swipe bar toggles |
| `zoomOnly` | Pinch/pan zoom, lock toggle, fractional-scale dithering |
| `gradientOnly` | Linear/circular gradient fills and live color previews |
| `eraseOnly` | Eraser color mode, standalone eraser, shape/fill erasing |
| `shapesOnly` | Shapes tool, live C previews, exact commit geometry |
| `shapesPerfOnly` | Large rectangle/circle preview benchmarks |
| `airbrushOnly` | Airbrush flow, softness, sweeps |
| `paletteOnly` | Palette sidebar and grid editor |
| `palettePerfOnly` | Palette color-handler timing |
| `colorBarOnly` | Color bar & wetness slider fast-path feedback |
| `pageFeedbackOnly` | Fast pen press feedback on Previous/Next/Add |
| `toolbarOnly` | Toolbar ordering, eyedropper sampling |
| `orientationOnly` | App-only 4-way rotation, raw tilt, menus |
| `settingsOnly` | Settings dialog, scroll rail, text sizes |

After instrumentation finishes, relaunch the app if needed:
```bash
adb shell am start -n io.github.mpdairy.monopainter/io.github.mpdairy.monopaint.PaintActivity
```

---

## 8. Building & Publishing a Signed Release

Release APKs are non-debuggable and signed locally (the private keystore is **never** committed or sent to CI).

### One-Time Signing Setup

If you don't already have a release keystore, generate one **outside** the repository (and back it up securely — Android requires the same signing key for all future in-place upgrades):

```bash
mkdir -p "$HOME/keys"
keytool -genkeypair -v -keystore "$HOME/keys/monopainter-release.jks" \
  -alias monopainter -keyalg RSA -keysize 2048 -validity 10000
```

Then create a gitignored `.env.release` file in the repository root:

```bash
export ANDROID_HOME="$HOME/Android/Sdk"        # Windows Git Bash: "/c/Users/<you>/AppData/Local/Android/Sdk"
export MONOPAINT_KEYSTORE="$HOME/keys/monopainter-release.jks"
export MONOPAINT_KEY_ALIAS="monopainter"
export MONOPAINT_STORE_PASSWORD="..."
export MONOPAINT_KEY_PASSWORD="..."
```

On Linux/macOS, lock down permissions: `chmod 600 .env.release`.

### Release Checklist

1. **Bump version** in `app/build.gradle`:
   - Increment `versionCode` (required by Android for every release).
   - Update `versionName` (e.g., `'0.8'`).
2. **Update `CHANGELOG.md`:** Move items from **Unreleased** under the new version heading (written in plain language for artists).
3. **Update `dist/RELEASE_NOTES.md`** from those changelog entries.
4. **Build, align, sign, and verify:**
   ```bash
   bash scripts/prepare_release.sh
   ```
   This runs `:app:assembleRelease :app:lintRelease`, runs `zipalign` + `apksigner` (automatically handling `apksigner.bat` on Windows), verifies the signature, and writes:
   - `dist/Monopainter.apk`
   - `dist/VERSION`
   - `dist/SHA256SUMS`
5. **Test the signed APK on a real Supernote** (`adb install -r dist/Monopainter.apk`).
6. **Commit and tag** (only push when ready to publish):
   ```bash
   git add -A
   git commit -m "Release v0.8"
   git push origin main
   git tag -a v0.8 -m "Monopainter 0.8"
   git push origin v0.8
   ```
   Pushing a `v*` tag triggers `.github/workflows/release.yml`, which verifies `dist/VERSION` and `dist/SHA256SUMS` and publishes `dist/Monopainter.apk` to GitHub Releases.

---

## 9. Day-to-Day Maintenance & Utilities

### Viewing App Logs

```bash
adb logcat -s MonoPaint:V AndroidRuntime:E
```

### Backing Up Drawings from the Tablet

Shared drawings and exports live on internal storage and are visible in Supernote's Files app:

```bash
adb pull /sdcard/Document/Monopainter ./backup_drawings
adb pull /sdcard/EXPORT/Monopainter ./backup_exports
```

### Converting a `.mpaint` File to PNG on Your Computer

```bash
# Syntax: bash scripts/export_png.sh <file.mpaint> <1-based-page-number> <output.png> [calibrated|raw|dots]
bash scripts/export_png.sh drawing.mpaint 1 page1.png calibrated
```

### Routine Maintenance Conventions

- **Changelog:** Record every user-facing change in `CHANGELOG.md` under **Unreleased** in plain artist-friendly language.
- **Git hygiene:** Keep local git current after verified changes (code, tests, and `CHANGELOG.md`). Never commit `.env.release`, keystores, `local.properties`, or personal drawings/logs.
- **Architecture & Deep Dives:**
  - `GEMINI.md` — concise architecture, e-ink bridge, and capability summary.
  - `docs/ARCHITECTURE.md` — class structure and how to add new tools.
  - `docs/BUILDING.md` — upstream build & detailed instrumentation notes.
  - `docs/DIRECT_GRAY.md` & `docs/TILT_INPUT.md` — Supernote `/dev/ebc` and stylus tilt internals.

---

## 10. Troubleshooting

| Problem | Cause & Fix |
| --- | --- |
| `SDK location not found` | `ANDROID_HOME` is not set in the current shell. Export `ANDROID_HOME` (see Section 1) and retry. |
| `./gradlew` fails in PowerShell | There is no `gradlew.bat`. Run `bash ./gradlew ...` using Git Bash. |
| NDK or CMake error during build | Open Android Studio → **SDK Manager → SDK Tools** and install **NDK (Side by side) `27.0.12077973`** and **CMake `3.22.1`**. |
| `:fasteink` missing sources / build fails | Submodule not initialized. Run `git submodule update --init --recursive`. |
| `adb: more than one device/emulator` | Run `adb devices -l` and pass `-s <SERIAL>` to `adb`. |
| `adb` shows `unauthorized` | Unlock the Supernote screen and accept the USB debugging prompt. |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | The installed APK was signed with a different key (e.g., release vs. local debug key). **Back up your drawings first** (`Document/Monopainter` + any unsaved work) before ever uninstalling to switch signing keys. |
| `git status` fails inside `fasteink` submodule on Windows | Run `git status --ignore-submodules=all` or check permissions on `.git/modules/fasteink`. |
