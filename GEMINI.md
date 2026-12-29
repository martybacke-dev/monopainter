# GEMINI.md — MonoPaint Repository Guide

MonoPaint is a monochrome painting app for the **Supernote Manta** and **Nomad** e-ink tablets (with a standard Android fallback for other arm64 Android tablets). It delivers low-latency, pressure- and tilt-sensitive sketching, calibrated 65-shade dotted grayscale, multi-layer `.mpaint` books, and gravity-driven wet watercolor simulation.

---

## 1. Architecture

### Languages, Frameworks, and Modules
- **Java 8 + Raw Android Framework (`:app`)**: All app source lives in a single package, `io.github.mpdairy.monopaint` (`app/src/main/java/io/github/mpdairy/monopaint`). There are **no AndroidX, Material, Jetpack, or third-party UI dependencies**. All views, panels, popups, and dialogs are built programmatically with standard Android widgets (`Activity`, `View`, `ViewGroup`, `LinearLayout`, `PopupWindow`, `AlertDialog`, `AtomicFile`). Resources in `app/src/main/res/` are limited to vector drawables, the launcher PNG, `strings.xml`, and `styles.xml`.
- **Native C via JNI & NDK (`monopaint_display`)**: Located in `app/src/main/cpp/` (`CMakeLists.txt`, `layers.h`, `viewport_bitmap.c`, `shape_preview.c`, `selection_preview.c`). Compiled with CMake `3.22.1`, NDK `27.0.12077973`, ABI `arm64-v8a` only, `-Wall -Wextra -Werror`, and `-O2` (with `-ffp-contract=off` on `viewport_bitmap.c`). Linked only against `jnigraphics`. Handles high-speed layer composition, rotated/zoomed viewport sampling + dithering, and live shape/selection previews strictly on app-owned `Bitmap`s—never touches display devices.
- **Direct E-Ink Driver Submodule (`:fasteink`)**: Included via `settings.gradle` from git submodule `fasteink/` (`fasteink/android`, repo `https://github.com/mpdairy/fasteink.git`). Structured in three layers:
  1. `fasteink/core/` — plain C11 core (`fasteink.h`, `fasteink.c`, `ebc_driver.c`, `rotate.c`) with zero JNI/Android dependencies, owning `/dev/ebc` ioctl/mmap access, the `LAYOUTS` table, session diffing, and ARM NEON quarter-turn bitmap rotation (`fe_rotate`).
  2. `fasteink/android/src/main/cpp/fasteink_jni.c` — thin JNI shim (`libfasteink`, `-O2 -Wall -Wextra -Werror`, linked only against `jnigraphics`) that locks `RGBA_8888` `Bitmap`s and maps `fe_error` to `IllegalStateException`.
  3. `fasteink/android/src/main/java/io/github/mpdairy/fasteink/` — Java API (`FastEink`, `Session`, `Mode`, `PanelCoordinates`).
- **Legacy Diagnostic Activity**: `ProbeActivity` (`exported="false"`) retains the early pen/display experiments; `PaintActivity` is the main launcher (with compatibility alias `dev.tilesmile.supernote.PaintActivity`).

### Core Architectural Boundaries
- **Logical Document vs. Derived Display Raster**:
  - `ToneDocument` stores authoritative 8-bit logical grayscale tones and 8-bit alpha coverage per layer (plus an optional page-wide masking-fluid layer). Tools read and mutate only logical tones—never display dots.
  - Display output converts dirty logical regions into an 8×8 coordinate-anchored, Atelier-calibrated binary dot pattern (`DotPattern` / `ViewportBitmap.DOTS`). At 100% scale, `DrawingPad.display` holds dithered pixels; when zoomed or panned, `display` holds logical composite tones and `ViewportBitmap` scales + dithers into a screen-sized raster at native panel resolution.
- **App-Only Rotation**:
  - `AndroidManifest.xml` locks `PaintActivity` to `android:screenOrientation="portrait"` so Android and the Supernote e-ink driver stay in natural portrait.
  - `PaintActivity` rotates its own UI tree with `QuarterTurnLayout` (`orientationFrame`, `paletteFrame`, `wetControls`), maps popups between upright app coordinates and portrait window coordinates via `Popups`, and wraps `AlertDialog` content via `orientDialog`.
  - `DrawingPad` applies the inverse rotation (`pageToView`) so artwork remains fixed relative to the physical tablet across all four rotations.
- **Hardware Capability Abstraction**:
  - `Device.java` is the **only** app class permitted to identify tablet models (`MANTA`, `NOMAD`, `OTHER`), matching `Build.MANUFACTURER` ("Supernote") plus physical `Display.Mode` dimensions (never `Build.MODEL`, because the Manta reports `"Supernote Nomad"`).
  - All other code queries capability facts on `Device` (e.g., `landscapeTilt`, `compactControls`, `edgeSwipeSlopDp`) or `FastEink` (`supportsFastBinary()`).
  - `PaintActivity.device` governs hardware input and display quirks; `layoutDevice()` governs UI layout (switching to `device.simulates` when Nomad Simulation Mode is enabled inside `PanelPreviewLayout`).
- **Threading and Ownership**:
  - UI thread owns `ToneDocument`, `DrawingBook`, `DrawingPad`, and `WetWatercolor` state transitions. `WetWatercolor` fans out tile-local read/compute passes synchronously to a daemon pool of up to 3 helper threads (`WORKERS`) inside `advance()`, then commits changed pixels back on the owner thread.
  - `DocumentStore` serializes all file I/O (atomic recovery saves, named saves, opens, folder listing, private-to-shared relocation) on one process-wide single-thread `ExecutorService` using Android's `AtomicFile`.
  - `ImageImport` and `PngExport` each use a dedicated single-thread `ExecutorService` reading copy-on-write `ToneDocument.Snapshot`s.

### Build, Test, and Deployment
- **Toolchain**: JDK 21, AGP `8.7.3`, `compileSdk 34`, `minSdk 27`, `targetSdk 34`, NDK `27.0.12077973`, CMake `3.22.1`, `arm64-v8a`. Ensure the `fasteink` submodule is initialized (`git submodule update --init`).
- **Application Identity**: `applicationId` is `io.github.mpdairy.monopainter` (`versionCode 60`, `versionName '0.7'`). Passing `-PisolatedChecks` to Gradle adds `.checks` suffix and switches `BuildConfig.LIBRARY_FOLDER` to `"Monopainter checks"` for isolated device testing.
- **Host Unit Checks** (pure Java, no Android SDK required):
  - `bash scripts/test_document.sh` — compiles and executes 23 pure-Java check suites (document, layers, masks, tools, presets, book/recovery codecs, wet watercolor, fills, shapes, selection, viewport, gestures, and `DeviceChecks`).
  - `fasteink/scripts/test_core.sh` — compiles and runs fasteink's C11 core tests (`core/tests/core_test.c`) against a fake `fe_driver` with ASan + UBSan (`-fsanitize=address,undefined`).
- **Android Build & Lint** (set `ANDROID_HOME`, e.g. `~/Android/Sdk`, as there is no `local.properties`):
  - `ANDROID_HOME=$HOME/Android/Sdk ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug`
- **On-Device Deployment & Instrumentation**:
  - Always update in place with `adb install -r app/build/outputs/apk/debug/app-debug.apk` (preserving existing drawings and settings) and reopen `dev.tilesmile.supernote.paint/io.github.mpdairy.monopaint.PaintActivity`. Distinguish Manta vs. Nomad over ADB using `adb shell wm size` (`1920x2560` vs. `1404x1872`).
  - Run instrumentation suites via `WidthInstrumentation`, e.g.:
    `adb shell am instrument -w -e paintOnly true dev.tilesmile.supernote.paint.test/io.github.mpdairy.monopaint.WidthInstrumentation`
    Supported suite flags include `paintOnly`, `brushOnly`, `brushPerfOnly`, `pickerOnly`, `layersOnly`, `storageOnly`, `nomadOnly`, `pagesOnly`, `fullscreenOnly`, `edgeBarsOnly`, `zoomOnly`, `gradientOnly`, `eraseOnly`, `shapesOnly`, `shapesPerfOnly`, `airbrushOnly`, `paletteOnly`, `palettePerfOnly`, `colorBarOnly`, `pageFeedbackOnly`, `toolbarOnly`, `orientationOnly`, and `settingsOnly`.
- **Signed Releases & CI**:
  - `scripts/prepare_release.sh` (loading optional gitignored `.env.release`) runs `:app:assembleRelease :app:lintRelease`, `zipalign`, `apksigner`, verifies the APK, and writes `dist/monopaint.apk`, `dist/VERSION`, and `dist/SHA256SUMS`.
  - Pushing a `v*` tag triggers `.github/workflows/release.yml`, which verifies `dist/VERSION` and `dist/SHA256SUMS` and publishes the pre-signed APK to GitHub Releases.

---

## 2. Supernote E-Ink & Pen Bridge

### How Low-Latency Drawing Works on Supernote
MonoPaint achieves low-latency drawing without root, private vendor `.so` bundling, or global e-ink refresh mode changes by combining two mechanisms:

1. **Suppressing the Firmware Pen Overlay (`NativePen.prepareDocumentCanvas`)**
   - Uses reflection on `View.getPWInterFace()` (adapted from MIT-licensed AnimInk) to access Supernote's `PWCoreCtrl` controller.
   - Because MonoPaint renders every shade—including black—through its own logical `ToneDocument` and binary dot pipeline, it disables the firmware's own binary pen rendering (`setPWEnabled(false)`, `setPWBitmapInVisible(true)`, `setLockUIWhenWriting(false)`).
   - Registers a single empty writable rect (`addWritableRects([Rect(0, 0, 0, 0)])`) **once per controller** so the firmware excludes the canvas from raw PW writing while Android `MotionEvent` stylus streams (with full batched history) still reach `DrawingPad.onTouchEvent`.
   - Applies View-local `View.setEinkUpdateMode(3, 7)` (A16 / partial gray mode).

2. **Direct `/dev/ebc` Region Presentation (`fasteink`)**
   - **Kernel Driver ABI (`fasteink/core/src/ebc_driver.c`, `fasteink.c`)**:
     - Opens `/dev/ebc` (`O_RDWR | O_CLOEXEC`; mode `0666`, SELinux `rga_device`) under ordinary app permissions.
     - Queries 32 info words via `ioctl(fd, 0x48545201UL, info)` (`EBC_INFO`), where `info[1] = width | (height << 16)`, `info[2] = stride`, and `info[3] = plane_size`. Matches `(width, height, stride, size)` strictly against `LAYOUTS` in `fasteink/core/src/fasteink.c` (refusing unknown layouts with `-ENODEV`).
     - Maps three planes plus header: `mmap(..., ((size_t)info[3] * 3 + 95) & ~(size_t)63, PROT_READ | PROT_WRITE, MAP_SHARED, fd, 0)`.
     - Writes 4-bit gray (`src[0] >> 4`) into `pixels + offset`, executes `__sync_synchronize()`, and submits a 24-byte `fe_update` struct `{left, top, right, bottom, offset, mode, flags, reserved, padding}` via `ioctl(fd, 0x48545701UL, &update)` (`EBC_REGION_UPDATE`).
     - `fe_open` seeds a private 4-bit `previous` comparison buffer. `fe_present` skips wholly unchanged regions (`FE_UNCHANGED`, unless `force` via `Session.refresh()`), writes and submits the **entire** requested region without cropping to changed pixels, and updates `previous` **only after** a nonnegative ioctl return (so `-EAGAIN`/`-EINTR` → `Session.BUSY` never drops unsent pixels).
     - **Coordinate Mapping & Zero-Copy / NEON Rotation (`PanelCoordinates`, `Session`, `rotate.c`)**: `Session.forView()` composes `bitmapToView → PanelCoordinates.fromView() → FastEink.bufferFromPanel()` (rotating landscape driver buffers via `-90°` + translate). When `sourceToBuffer` is identity (e.g., portrait Manta or canceled rotation), `Session` submits directly from the source `Bitmap` with **zero copy**. Otherwise it maintains a rotated staging buffer and, for exact quarter turns on opaque bitmaps (`!source.hasAlpha()`), calls `fe_rotate()` using **ARM NEON 4×4 pixel transposes** (`vtrnq_u32` / `vrev64q_u32` / `vextq_u32`), falling back to `Canvas.drawBitmap()` only for transparent control captures.
     - **Firmware Plane Selection (`fe_firmware_stamp`)**: Extracts the first 10-digit `yyMMddHHmm` timestamp between dots in `Build.DISPLAY` and compares against `PEN_MAIN_PLANE_SINCE = 2610091001LL` to pick `older_binary_plane` vs. `newer_binary_plane` from `LAYOUTS`.
   - **Canvas Painting & Zoom (`Mode.GRAY` — driver mode 7 / flags 0, plane 0)**:
     - `DrawingPad.connectDisplay()` opens a `Session.forView(this, presented(), transform, Mode.GRAY)` once the canvas is visible, focused, uncovered, and laid out.
     - During a stroke, `ToneDocument` records dirty bounds -> `DrawingPad.renderDirty()` dithers only that rectangle into `display` (or updates `viewportBitmap` when zoomed) -> `DirtyRegions(32)` merges nearby patches without ballooning disjoint strips into a full-page box -> `flush()` submits patches directly via `direct.present(...)` with an **8 ms coalescing throttle** (scheduling a delayed flush at the end of the 8 ms window so stationary pressure-only events never stall).
     - `Session.BUSY` (EAGAIN/EINTR) retains pending patches and retries every 8 ms (up to 120 attempts) without blocking the UI thread.
     - On pen-up, `finishStroke()` flushes remaining dirty patches **without calling `invalidate()`**, eliminating pen-up flashes.
     - Why binary dots in mode 7? Sending solid intermediate grays via mode 7 leaves a transient dark leading tip (and driver mode 4 / GL fails physically). Converting logical tones into strictly black/white calibrated 8×8 dots (`DotPattern`) via mode 7 / flags 0 eliminates the dark tip and detached edge dashes while preserving 65 smooth-looking shades.
   - **Moving Previews (`Mode.FAST_BINARY` — driver mode 9 / flags 1)**:
     - Used for live `ShapePreview`, Lasso loops, `SelectionPreview` drags, `CanvasGuide` gradient lines, `BrushCursor`, and `BrushSizeOverlay` when `FastEink.supportsFastBinary()` is true.
     - `DrawingPad.beginFastPreview()` lazily opens a secondary `Mode.FAST_BINARY` session (`previewDirect`) and **reuses it** across previews for the lifetime of `direct` (closing it only in `disconnectDisplay()` or on error). **Never create and destroy full-screen `Session` instances per stroke or hover event**: on Nomad (portrait), the landscape `1872×1404` driver buffer (`hwrota=270`) forces every `new Session(...)` to allocate a ~10.5 MB staging `Bitmap`, rotate all 2.6M pixels, `mmap` `/dev/ebc`, and seed `previous`—causing severe UI-thread lag during rapid strokes (like cross-hatching) that does not appear on Manta's zero-copy portrait buffer.
     - Active fast-preview flushes use `previewDirect.refresh(...)` so reusing `previewDirect` after `direct` edits (strokes, undo, layer changes) never hits stale `previous` suppression. Because mode 9 pixels do not survive panel refreshes, `endFastPreview()` clears `previewActive` (keeping `previewDirect` open) and re-presents the accumulated `previewArea` through the `Mode.GRAY` session. Hover cursor presentation also waits briefly (`HOVER_AFTER_STROKE_MS`, 160 ms) after pen-up so rapid cross-hatching never thrashes hover/drawing previews.
   - **Fast UI Control Feedback (`SelectionFeedback` + `ControlRaster`)**:
     - Captures `before` and `after` bitmaps of a view (applying `scrollX`/`scrollY`), computes the minimal changed rect (+2 px clean border), and submits directly via a retained `Session`.
     - Uses `Mode.FAST_BINARY` when `FastEink.supportsFastBinary() && FastEink.opaqueBinary(after, dirty)`, otherwise `Mode.GRAY`.
     - `ControlRaster` renders `ToolButton` and `PageActionButton` into an offscreen bitmap and dithers antialiased gray edges to black/white dots so both Android redraws and direct captures qualify for mode 9.
     - Keeps Android's display lists synchronized lazily via a `ViewTreeObserver.OnPreDrawListener` (`retainForNextDraw`) without forcing frames mid-gesture. `ShadePicker` runs a 250 ms post-gesture `clean()` pass in `Mode.GRAY`; closing popups (`LayersPanel`, `pagePanel`) call `DrawingPad.eraseFastInk(...)` to blank their mode 9 footprint and force a `Mode.GRAY` refresh of the canvas beneath.
   - **Direct Page Turns (`PageTurnDisplay`)**: Same-size fitted page switches present directly through `Mode.GRAY`, splitting around any open `pagePanel` overlay into up to four disjoint rectangles.

### Standard Android Fallback
Used automatically when:
1. Running on a non-Supernote device or an unrecognized `/dev/ebc` buffer layout (`Device.OTHER` / `fasteink` refuses unknown layouts).
2. The user enables **Settings → Screen drawing → Standard Android** (`FastEink.setEnabled(false)`), which skips both `fasteink` and `NativePen.prepareDocumentCanvas()` so no firmware e-ink calls are made.
3. Direct display fails `DISPLAY_ATTEMPTS` (3) consecutive times (transient single failures reconnect after 1 s; sessions steady for >10 s reset the failure counter; after 3 failures `DrawingPad` notifies the user and stays on Android drawing).

In fallback mode, `direct` is `null`, so `DrawingPad.flush()` calls `invalidate()` and renders via `onDraw(Canvas)`, `SelectionFeedback` falls back to `owner.invalidate(area)`, `PageTurnDisplay` falls back to `invalidate()`, and `ControlRaster` draws directly to the target canvas.

### Hardware & Firmware Constraints
| Constraint | Manta | Nomad | Other / Fallback |
| --- | --- | --- | --- |
| Physical panel (portrait) | 1920 × 2560 | 1404 × 1872 | Device-defined |
| `/dev/ebc` driver buffer | 1920 × 2560 portrait (stride 1920, 4,915,200 B) | **1872 × 1404 landscape** (`hwrota=270`, stride 1872, 2,628,288 B; rotated by `fasteink`) | None |
| Mode 9 (`FAST_BINARY`) before build `2610091001` | Unavailable (uses mode 7) | Plane 1 (offset `info[3]` = 2,628,288 B) | None |
| Mode 9 (`FAST_BINARY`) from build `2610091001` (3.30.45)+ | Plane 0 (offset 0) | Plane 0 (offset 0; **plane 1 causes kernel `UIConfict` black boxes**) | None |
| Digitizer tilt frame (`landscapeTilt`) | Portrait (`false`) | Landscape (`true`, rotated `(-tiltY, tiltX)` in `DrawingPad`) | Portrait (`false`) |
| Controls & edge swipe slop | Expanded header (`compactControls=false`), 24 dp slop | Compact `Pages` button (`compactControls=true`), 6 dp slop | Expanded, 24 dp |
| Tested firmware builds | `Chauvet.E103.2606141001.2389_release`, `Chauvet.E103.2610091001.2545_release` (3.30.45) | Same two builds | — |

- **Rotated Driver Buffer Cost (`Session` reuse on Nomad)**: Because the Nomad's `/dev/ebc` buffer is landscape (`1872×1404`, `hwrota=270`), opening a full-screen `Session` in portrait is **not cheap** (~10.5 MB staging bitmap allocation + full-screen NEON rotation + `previous` buffer copy), whereas Manta portrait is zero-copy. Always reuse long-lived canvas sessions (`direct`, `previewDirect`) across gestures rather than opening/closing them per stroke or hover event.
- **Supernote Tilt Wire Format (`docs/TILT_INPUT.md`)**: Supernote's `libinputreader.so` supplies **signed degrees**, not stock Android radians/azimuth: `ABS_TILT_X / 100` in `MotionEvent.AXIS_ORIENTATION (8)` and `ABS_TILT_Y / 100` in `MotionEvent.AXIS_TILT (25)`. Because Android's view-matrix event transform rotates `AXIS_ORIENTATION` as azimuth, `PaintActivity.dispatchTouchEvent()` stashes the raw `physicalPenEvent` so `DrawingPad.sampleEvent()` reads untransformed tilt (including historical samples).
- **Sensors**: Hardware exposes only `Sensor.TYPE_ACCELEROMETER` (no gyroscope, magnetometer, or rotation vector). Used by `CanvasGravity` and `RotationPrompt`.
- **Supernote Storage & Cloud Sync**: Supernote's Files app displays `Document/` and `EXPORT/` rather than Android's `Documents/` and `Pictures/`. Supernote Cloud syncs `Document/`, so rewriting `_recovery.mpaint` there produced conflict files and autosave failures; `_recovery.mpaint` therefore **always** remains in app-private storage, and named `.mpaint` files in `Document/MonoPaint` autosave at most every 60 seconds (`AUTOSAVE_MS`) plus on pause/switch.

---

## 3. Current Capabilities

### Slot-Based Brush System (`BrushCatalog`, `BrushSlots`, `BrushSystemCodec`)
- **Configurable Brush Slots** (`Toolbar.BRUSHES`): Replaced the 4 fixed brush buttons and the unbounded "Add to Toolbar" favorites strip with configurable brush slots (default **4** on Nomad, **6** on Manta, **5** on other tablets via `Device.defaultBrushSlots`; adjustable `2–8` in **Settings → Toolbar**). All utility tools (`FILL`, `SHAPES`, `ERASER`, `SOFTEN`, `LASSO`, `LAYERS`, `ZOOM`, `PALETTE`) remain unchanged.
- **2-Zone Slot Button (`ToolButton`)**: Main tap activates the slot; tapping an already-active slot opens **Brush Attributes** (`ToolSettingsPanel`). Tapping the edge chevron (`▸` portrait / `▾` landscape) opens `BrushSlotPopover` showing that slot's quick-access sub-brushes, **`+ Add Brush to Slot`**, and **`Browse All Brushes…`**.
- **Shared Brush Catalog (`BrushCatalog`, `NotePenProfile`)**: Editing a brush updates it globally across every slot referencing it; built-in brushes retain `defaultSettings` for **Reset**, and **Copy** forks a custom brush into `Custom`. All 8 original MonoPaint brushes live in the **`Legacy`** category, and 4 Supernote Note pens (**Needle-point Pen**, **Ink Pen**, **Calligraphy Pen**, **Marker**) live in the **`Supernote Note`** category with matching icons (`ToolIcons.of(BrushEntry)`), toolbar mm captions, and a dedicated Note-style attribute panel (`ToolSettingsPanel.renderNotePenPanel`) supporting per-preset widths, `(−)/(+)` stroke-preview steppers, and 4 preset shade swatches. Legacy `ToolLibrary` custom brush favorites migrate automatically on first launch.
- **Selection Dialog & Previews (`BrushSelectionDialog`, `BrushPreview`)**: Scrollable catalog with **Favorites (`★`)** pinned at the top and cached, calibrated dithered stroke sample previews (`ToneDocument` + `ToolStrokes` + `DotPattern`).

### Drawing Tools (`Toolbar.TOOLS` & `ToolSettings.Tool`)
- **Brush** (`BRUSH`; legacy `WATERCOLOR`, `WET_WATERCOLOR`, `FLAT_WASH` variants fold into `BRUSH` in the UI):
  - **Heads**: Round (up to 128 px), Flat (up to 256 px width, adjustable height: `0` = fixed 1 px or `1–20%` of width), Filbert (55% rounded oval; becomes a directional crescent when Oil paint mode is active). Flat and Filbert rotate with pen tilt (direction-only; pressure controls size via configurable linear-to-quartic `pressureResponse` over the measured `.05–.45` pressure range).
  - **Modes**: Opaque, **Oil paint mode when opaque** (`PaintLoad` runs out over stroke length then smudges; reload by rubbing the color bar/palette via `PaintRub`), **Transparent** glaze (`transparentMask`: half-strength multiply applied once per pixel per gesture), **Smooth brush edges** (anti-aliased `Path` union sweep), **Wet canvas** blending, and **Watercolor mode** (transparent + droplet on: glazes immediately while pen is down, queues dabs to `WetWatercolor` on pen-up, keeps `BrushInk` between strokes, lifts/bleeds/runs downhill with gravity). Note: `BristleTexture` is currently disabled in rendering (setting retained for preset compatibility).
- **Brush pen** (`BRUSH_PEN` Dry / `WET_BRUSH_PEN` Wet, sharing one toolbar slot):
  - Dry brush pen pushes and blends existing paint with clear water (`carry`, `strength`, `pressureResponse`; tilt sizes and orients).
  - Wet brush pen lays flowing water that carries ink through wet areas; pressure sizes and tilt points. Holds `BrushInk` between strokes (sliding the color bar marker to remaining ink on pen-up), optional clear-water-only toggle, and opaque `coverage` (0–100%).
- **Pencil** (`PENCIL`): Deterministic paper-tooth graphite texture (`ToneDabs.pencil`), min/max diameter (up to 128 px), upright tip size, hardness (0–100%), and tilt broadening + orientation.
- **Airbrush** (`AIRBRUSH`): Soft round spray (`ToneDabs.soft`), min/max diameter, softness (0–100%), flow (0–100%), distance-spaced sampling, progressive buildup on repeated passes.
- **Fill** (`FILL`): 4-connected scanline `FloodFill` operating strictly on logical tones in 5 ms UI slices. Variants: **Flat fill** (supports watercolor wash via `WatercolorWash.pixels`), **Linear gradient**, and **Circular gradient** (drag direction/radius with `CanvasGuide`, then select second color from color bar, palette, eyedropper, or eraser color for transparent fade; tolerance 0–100%).
- **Shapes** (`SHAPES`): Line, Rectangle, Square, Oval, Circle (center-to-radius). Outline (1–128 px) or Filled. Native C display-only live preview (`ShapePreview`), exact `ShapeGeometry` commit on pen-up; supports erasing and watercolor wash (`WatercolorWash.spans`). First-use opens the shape chooser directly.
- **Eraser** (`ERASER`): Min/max diameter, softness (0% uses fast `PressureStroke` with optional smooth edges; >0% uses gradual rubbing `ToneDabs.erase`). Stylus eraser tip (`TOOL_TYPE_ERASER`) and primary side button (`BUTTON_STYLUS_PRIMARY`) always engage the Eraser tool.
- **Blending stump** (`SOFTEN`): Summed-area-table directional smudging (`ToneDabs.soften`: 80% carried from behind stroke direction + 20% local mean), min/max diameter, strength (0–100%).
- **Lasso** (`LASSO`): Freehand closed loop lifting active-layer pixels into a `FloatingSelection` (drag to move, corner dots to scale proportionally, auto-placed knob to rotate with 4° quarter-turn snapping); native C live preview (`SelectionPreview`), bilinear resampling on commit as one undo step; Undo drops the floating piece cleanly.

### Brush & Simulation Engines
- **`PressureStroke`**: Bitmap stamp rasterizer (`BrushStamp`) with flat-head run batching, smooth anti-aliased `Path` union sweeping (`sweep`), oil paint (`PaintLoad`), and wet/watercolor handoff.
- **`ToolStroke` + `ToneDabs`**: Analytic per-pixel dabs for Pencil, Airbrush, Soft Eraser, and Blending Stump.
- **`WetWatercolor`**: Sparse 16×16-pixel tile simulation tracking pigment, target, dissolving reserve, stuck/soaked layers, and flowing water freshness/mobility. Combines pixel-scale diffusion, multi-step tile-scale ink spreading, `CanvasGravity` downhill pooling, dynamic UI-thread time budgeting (`WetWorkBudget`), up to 3 parallel helper threads per batch, and continuation-merged single-step undo (`ToneDocument.finishContinuation()`). Stopped immediately by tapping the rippling droplet (`WetDroplet` / `BlowDryer`).

### Color, Paint Modes & Layers
- **Color & Mode Controls**: 65-density Atelier-calibrated `ShadePicker`, **Palette** (up to 16 saved swatches in sidebar + non-focusable `PaletteEditor` popup with drag reorder & trash delete), **Eyedropper** (continuous logical composite sampling), **Eraser color** (makes any erasable tool erase with its own footprint), **Masking fluid** (page-wide overlay rendered as 12 px diagonal black/white hatching; shields all layers from paint, erasing, and wet seepage; long-press reveals **Peel**), **Watercolor droplet** + **WetnessBar** (0–100% wet canvas), and **Opaque / Transparent** toggles.
- **Layers (`ToneDocument`, `LayersPanel`)**: Up to **8 layers** per page, each storing 8-bit `tones` + 8-bit `alpha`, name (1–40 chars), visibility, and opacity (0–100%). Supports add, delete, reorder, rename, clear current layer, clear all layers, and copy-on-write snapshots (`Layer.shared`).
- **Undo/Redo**: 64×64-pixel tile diffing with 32 MiB budget per active page (trimmed to 8 MiB when leaving a page) plus `StackState` snapshots for structural/layer/resize edits. Two-finger tap undoes; three-finger tap redoes (`MultiFingerTap`). History is in-memory only (not persisted across restart).

### File Formats (`.mpaint`), Storage, Import & Export
- **`.mpaint` Book Archive (`BookCodec`, `DrawingBook`)**:
  - Uncompressed (`STORED`) ZIP containing `manifest` (`TSB1` / `TSB2`: book width, height, page count ≤100, active page index, and per-page fullscreen canvas choice `0`/`1`/`2`) plus `pages/1.tsm` … `pages/N.tsm` (max 16 MiB total packed). Also opens legacy single-page `TSM1–TSM3` files.
  - `DrawingBook` keeps at most **2 recently used pages** decoded in an LRU cache (bounded by 32 MiB pixel memory).
  - Legacy `.tsm` files are renamed in place to `.mpaint` on launch (`DrawingFiles.upgradeLegacyNames()`).
- **Per-Page Binary Format (`DocumentCodec`)**:
  - Deflate-compressed, CRC32-verified logical buffers (max 4096×4096, `MAX_PIXELS = 1920 × 2560`):
    - `TSM1`: single flat tone array.
    - `TSM2`: multi-layer names, visibility, tones, alpha.
    - `TSM3`: adds 0–100 opacity byte per layer (default written when no masking fluid is present).
    - `TSM4`: `TSM3` + masking fluid tone and alpha arrays.
- **Recovery File (`RecoveryCodec`)**: `_recovery.mpaint` in private app storage (`TSR1` / `TSR2` header carrying target `drawingName` path + `unsaved` flag + embedded `BookCodec` ZIP), written atomically via `AtomicFile`.
- **Library Storage (`DrawingStorage`, `DocumentStore`)**: Shared `Document/MonoPaint` on Supernote (`Documents/MonoPaint` on other Android tablets) once file access is granted; app-private `files/drawings` until then, automatically relocated & byte-verified on launch when access is granted.
- **Tool Presets & Preferences (`ToolLibrary`, `PaintPreferences`)**: SharedPreferences `"painting"`; `ToolLibrary` stores built-ins, per-head brush memories, current state, and up to 100 custom presets in a versioned binary format (`TSP1` `0x54535031` through `0x5453504a`, Base64-encoded).
- **Import & Export**:
  - `ImageImport`: Imports PNG/JPEG via built-in browser (with shared storage) or SAF picker; converts grays via `DotPattern.importGray()` so exported paintings round-trip accurately; lands as a `FloatingSelection` on the current or a new layer.
  - `PngExport`: Exports current or all pages (oriented upright) as calibrated smooth grays or 1:1 dithered PNGs (page, Manta, Nomad, or custom size) to `EXPORT/MonoPaint` on Supernote, `Pictures/MonoPaint` via MediaStore, or a user-chosen SAF folder. Desktop conversion script: `scripts/export_png.sh` (`calibrated`, `raw`, or `dots`).

### UI Structure
- **View Hierarchy (`PaintActivity`)**:
  `PanelPreviewLayout` (optional centered 1404×1872 Nomad simulation + floating `RotationPrompt` button + fast `pagePanel` overlay) → `QuarterTurnLayout` (`orientationFrame`) → `root` (`LinearLayout`), containing:
  1. `paletteFrame` (`QuarterTurnLayout` wrapping `palette` header: File menu, Undo/Redo, Masking fluid, upright `wetControls` [droplet + `WetnessBar`], Eyedropper, `ShadePicker`, Eraser color, Transparent/Opaque, and Page row / compact `Pages` button + `PageOverview` thumbnail grid).
  2. `body` containing `Toolbar` (scrollable rail with customizable tool visibility/order, `Layers`, `Zoom` padlock/percentage with double-tap 100% home reset, `Palette` strip, divider, and drag-reorderable custom favorites) and `DrawingPad`.
- **Fullscreen & Gestures**: 4 bar visibility modes (`FullscreenController`: all, colors only, tools only, canvas only) toggled via one-finger canvas-to-bezel swipes (`EdgeBars`/`EdgeSwipe`), Menu, or Back; first hide per page offers **Keep canvas size** vs. **Expand canvas** (undoable blank margins). Two-finger pinch/pan zoom up to 800% when unlocked (locked by default; pen contact/hover guards against palm input for 250 ms).
- **Hold-to-View Tooltips (`app/src/main/assets/tooltips.properties`, `TooltipCatalog`, `Tooltips`, `TooltipController`)**: Holding any tagged control, menu item, panel row, or dialog control for `hold_delay_ms` (default 1000 ms) displays a crisp, app-rotated, multi-line tooltip popup without activating the underlying control on release. After lifting the pen or finger, the tooltip stays visible for the duration configured in **Settings → Tooltip display** (1–15 s; default 5 s from `dismiss_delay_ms`). All tooltip texts live in `app/src/main/assets/tooltips.properties` so copy can be edited without changing Java code.

---

## 4. Technical Guardrails

Modifying any of the following carelessly will break low-latency e-ink rendering, Supernote compatibility, or user data:

### Hardware & Firmware Safety
1. **Never name tablet models outside `Device.java`**: `DeviceChecks` (run by `scripts/test_document.sh`) fails the build if any `.java` or `.c` file under `app/src/main` outside `Device.java` references `manta` or `nomad` in code. Never rely on `Build.MODEL` (Manta reports `"Supernote Nomad"`). Always use `device` for hardware/input/driver facts and `layoutDevice()` for UI layout.
2. **Never unlock Android orientation or read rotated tilt**: Keep `PaintActivity` locked to portrait and always read stylus tilt (including historical samples) from `PaintActivity.physicalPenEvent`. Android transforms `AXIS_ORIENTATION` assuming radians/azimuth, which destroys Supernote's signed-degree tilt (`X` in `ORIENTATION`, `Y` in `AXIS_TILT`). Preserve Nomad's `landscapeTilt` swap `(-tiltY, tiltX)`.
3. **Never change `NativePen.prepareDocumentCanvas()` suppression semantics**:
   - `setPWEnabled(false)` alone does not stop raw firmware input.
   - `rmAllWritableRects()` restores the firmware's whole-view default writable region—do not call it in document mode.
   - Register the empty `Rect(0, 0, 0, 0)` writable rect **at most once per controller** (`documentInputBlocked`); repeated calls accumulate records.
   - Never invoke firmware PW or e-ink methods when `!FastEink.enabled()`.
4. **Respect `/dev/ebc` modes, planes, and binary constraints**:
   - Canvas rendering must use `Mode.GRAY` (driver mode 7 / flags 0). **Do not** reintroduce driver mode 4 (GL—broken output) or flags 1 (causes detached edge artifacts).
   - **Never send non-binary/antialiased pixels to `Mode.FAST_BINARY` (mode 9)**: `fe_present()` validates every pixel in the submitted rectangle (`alpha == 255` and `R == G == B ∈ {0, 255}`) before writing shared memory and throws `IllegalStateException` on rejection. Keep `ControlRaster` binary dithering on `ToolButton`/`PageActionButton`, keep `CanvasGuide` non-antialiased, and keep the `FastEink.opaqueBinary(...)` gate in `SelectionFeedback`.
   - **Never hardcode plane 1 for mode 9**: Firmware 3.30.45+ (`PEN_MAIN_PLANE_SINCE = 2610091001`) moved mode 9 to plane 0; using plane 1 on Nomad 3.30.45 triggers kernel `UIConfict` and leaves permanent black boxes. Leave buffer layout and plane selection in `fasteink/core/src/fasteink.c`.
   - **Never crop submitted regions to exact changed pixels or trust shared-plane readbacks**: `fe_present()` intentionally copies the full requested region (including clean borders) because tight cropping caused edge artifacts; never read mmapped `/dev/ebc` planes as an authoritative record of screen state because the system compositor also writes them.
   - **Always clean up mode 9 overlays**: `previewDirect` must be closed and its `previewArea` re-presented through `Mode.GRAY` (`endFastPreview()`). Any popup using `SelectionFeedback` in mode 9 (e.g., `LayersPanel`) must erase its mode 9 footprint on close (`DrawingPad.eraseFastInk` via `Session.forPanel` with a white bitmap) and force a `Mode.GRAY` refresh of the canvas beneath.

### Fast E-Ink Rendering Pipeline
5. **Do not call `invalidate()` on `DrawingPad` during direct strokes or navigation**: Calling `invalidate()` during strokes, on pen-up, or during live pinch/pan triggers Android compositor redraws and e-ink flashes. Use `SelectionFeedback.retainForNextDraw()` when Android's cached drawing commands must stay current without scheduling a frame.
6. **Preserve the 8 ms flush throttle and its deferred flush timer**: `DrawingPad.flush(false)` must schedule `retry` for `8 - elapsed` ms so stationary pressure-only samples still reach the panel before pen-up. Never sleep on `Session.BUSY` and never drop dirty patches on `BUSY`.
7. **Keep `setHasAlpha(false)` on canvas/viewport bitmaps and rectangular transforms for `Session`**: `Session.copyToBuffer()` uses the fast ARM NEON `fe_rotate()` path only for exact quarter turns when `!source.hasAlpha()`; dropping `setHasAlpha(false)` on `DrawingPad.display` or `ViewportBitmap.bitmap` silently degrades rotated/Nomad presentation to slow Android `Canvas` rotation. `Session` also rejects non-rectangular transforms (`!rectStaysRect()`) and out-of-bounds patches.
8. **Disconnect direct sessions before any layout change or covering UI**: Always call `pad.disconnectDisplay()` (or `pad.suspend()`) before opening popups, dialogs, rotation prompts, orientation turns, pause, or focus loss, and never connect while `isLayoutRequested()` is true on `pad`, `root`, `orientationFrame`, or `previewFrame`.
9. **Keep logical tones and display dots strictly separated**:
   - Tools (`FloodFill`, `ToneDabs`, `WetWatercolor`, `PaintLoad`), `DocumentCodec`, and zoomed `display` bitmaps must always read/write logical 8-bit tones—never infer tones from dithered dots.
   - `DotPattern` must stay coordinate-anchored so overlapping updates do not shift or darken patterns.
10. **Native JNI invariants (`app/src/main/cpp/` and `fasteink/`)**:
   - Keep `-ffp-contract=off` on `viewport_bitmap.c`; fused multiply-add can pick an adjacent source pixel after rotation and break exact agreement with Android `Matrix`.
   - Always validate arguments and call `AndroidBitmap_lockPixels` **before** `GetPrimitiveArrayCritical`; never allocate, block, or invoke JNI calls while critical arrays are pinned, and always pair `layers_pin` with `layers_release` on every exit path.
   - Make `fasteink` changes in its own submodule repository (keep `core/` free of JNI/Android dependencies and verify with `fasteink/scripts/test_core.sh`), then commit the updated submodule pointer here.

### Compatibility, Storage, and Code Hygiene
11. **Preserve persisted identifiers and format compatibility**:
    - Do not change `applicationId` (`dev.tilesmile.supernote.paint`) or remove the `dev.tilesmile.supernote.PaintActivity` alias outside the planned bridge migration—changing the ID orphans private drawings.
    - Never move `_recovery.mpaint` into shared `Document/MonoPaint` (Supernote Cloud sync breaks frequently rewritten recovery files) and keep named-file background autosaving throttled (`AUTOSAVE_MS = 60_000`).
    - Never reorder `ToolSettings.Tool` enum constants or rename `PaintPreferences` keys. Adding a tool or field requires bumping `ToolLibrary.FORMAT` (and updating `toolCount` + backward-compatible `read()`).
    - Keep `DocumentCodec` (`TSM1–TSM4`), `BookCodec` (`TSB1–TSB2`), `RecoveryCodec` (`TSR1–TSR2`), and `.tsm` → `.mpaint` in-place upgrades backward-compatible.
12. **Follow repo workflow rules (`AGENTS.md`, `CLAUDE.md`)**:
    - Prefer extending existing abstractions (`ToolSettings`, `ToolControls`, `ToolStrokes`, `Device`, `SelectionFeedback`) over parallel code paths.
    - When updating a connected tablet, always use `adb install -r` (never uninstall/clear data), reopen `PaintActivity`, and verify session restoration.
    - Record every user-facing change in `CHANGELOG.md` under **Unreleased** in plain artist-friendly language.
    - Store each new feasibility study as a separate numbered file in `docs/feasibility/` (e.g., `002-short-topic.md`), keeping related studies grouped by name. Never overwrite previous studies.
13. **Keep tooltips in sync for every user control**:
    - Whenever adding, removing, or meaningfully changing any user-facing control, menu item, toolbar button, panel row, or dialog option, add or update its entry in `app/src/main/assets/tooltips.properties` with concise, non-generic, artist-friendly text (use `\n` for line breaks as needed), wire it with `Tooltips.set(view, key)` (or `Tooltips.setDynamic(view, text)` for dynamic items like custom presets), and update `TooltipCatalogChecks.EXPECTED_KEYS`. Do not use Android's native `setTooltipText()`, which does not rotate with `QuarterTurnLayout`.
