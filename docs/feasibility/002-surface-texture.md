# Feasibility study: Simulated paper & canvas surface textures — 2026-12-21

## Question

Many drawing apps (such as Infinite Painter) let the brush interact with a simulated paper or canvas texture. Is this practical to implement in MonoPaint given the Supernote Manta/Nomad screen and hardware constraints?

## Verdict

**Yes—very practical**, provided it is implemented as a **lightweight, seamlessly tileable heightmap surface** that modulates logical tones during brush deposition rather than as a full-page raster layer.

---

## Hardware & Screen Constraints

### 1. Why Not a Full-Page Raster Texture Layer?
- **RAM & Layer Budget**: A single Manta page layer (`1920 × 2560`) consumes **9.8 MB** (`tones` + `alpha`), uses one of `ToneDocument.MAX_LAYERS = 8` slots, and adds per-pixel work to `ViewportBitmap.nativeCompose`, `ShapePreview`, `SelectionPreview`, and `ToneDocument.compositeTone`.
- **Storage Limit**: `.mpaint` books are bounded to **16 MiB packed** across up to 100 pages (`DrawingBook.MAX_PACKED_BYTES`); full-page high-frequency grain compresses poorly under Deflate.
- **No True Brush Interaction**: A static `Multiply`/`Overlay` layer on top dims finished strokes uniformly rather than letting light pen pressure skim surface peaks while firm pressure fills valleys.
- **E-Ink Readability**: Covering blank white paper with faint gray texture produces sparse, scattered black dots under MonoPaint's 8×8 ordered dither (`DotPattern`), making empty paper look noisy/dirty on a binary e-ink panel.

### 2. Why a Tileable Heightmap Fits MonoPaint
- **Memory**: A single `256 × 256` procedural heightmap (`byte[65536]`) is **64 KB** (fits in L1/L2 CPU cache) and shared across all pages and layers.
- **CPU Budget**: Sampling `h = tile[(y & 255) * 256 + (x & 255)]` adds only a few operations per covered stamp pixel—well inside MonoPaint's **8 ms** direct `/dev/ebc` coalescing window (`DrawingPad.flush`).
- **Fast E-Ink Compatibility**: Modulating logical 8-bit tones in `ToneDocument` (the same boundary `ToneDabs.pencil` already uses) leaves `DotPattern`, `DirtyRegions`, `fasteink` (`Mode.GRAY` / `Mode.FAST_BINARY`), zoomed `ViewportBitmap`, and calibrated `PngExport` completely untouched.
- **Storage Impact**: When stored as a session/canvas preference in `PaintPreferences` (like `smoothEdges` and `wetGravity`), `.mpaint` files require **zero format changes** and remain 100% backward-compatible. Even if saved per page later, it costs only a few bytes (preset ID, scale, strength).

### 3. Binary Dither Interaction (300 PPI, 8×8 `DotPattern`)
- Fine 1–3 px noise competes with or beats against the 8×8 ordered dither grid (`DotPattern.ORDER`).
- Surface textures should use spatial feature sizes of **~10–24 px** (organic multi-octave cold-press/rough paper tooth, or non-8-aligned weave pitches like 12 px for canvas) so the texture reads clearly through the dot pattern without moiré.
- Keeping blank paper pure white (brush-interactive grain only) preserves crisp e-ink contrast while making strokes look genuinely textured.

---

## Proposed Architecture

1. **`PaperTexture` (pure Java, host-testable)**:
   - Deterministic, lazily generated seamless `256 × 256` heightmaps: `NONE`, `COLD_PRESS`, `ROUGH_PAPER`, `CANVAS`, `LAID`.
   - `contact(x, y, pressure, strength, scale)`: light pressure catches high peaks (`h → 1`), firm pressure pushes paint into valleys (`h → 0`), and repeated passes progressively fill remaining valleys.
2. **Brush & Simulation Integration**:
   - `PressureStroke.applyMask(...)`: modulates non-zero mask alpha bytes by `PaperTexture.contact(...)` before handing off to `ToneDocument` (`paintMask`, `transparentMask`, `PaintLoad`, `WetWatercolor`).
   - `ToneDabs.pencil` / `ToneDabs.soft`: optionally blends the active surface heightmap with existing grain/spray falloff.
   - `WetWatercolor.settle()` *(optional)*: lightly weights settling toward valleys (`1 - h`) for subtle watercolor granulation.
3. **Preferences & UI**:
   - `PaintPreferences`: `paper_texture`, `paper_texture_strength` (0–100%), `paper_texture_scale` (50–200%).
   - `AppSettingsDialog`: preset selector, Strength/Scale sliders, and a small dithered stroke preview.

---

## Confirmed Decisions (2026-12-21)

1. **Scope (Per-Page Persistence via `TSM5`)**: Every page in a `.mpaint` book remembers its own `PaperTexture.Config` (`type`, `strength`, `scale`). Untextured pages (`NONE`) continue writing `TSM3`/`TSM4` for backward compatibility; older files open as `NONE`. `PaintPreferences` remembers the last-chosen texture as the default for new blank paintings.
2. **Locking & Interactive Sample Dialog**: Accessible via **Menu → Paper texture…**, featuring a calibrated e-ink sample box pre-populated with a default light-to-heavy pressure stroke where the user can draw extra test marks (switching presets clears user marks and shows the new default sample). The texture remains changeable as long as the page is blank, and locks once the first mark is made on that page.
3. **Layering**: Baked into the brush/tool pipeline via a shared 64 KB heightmap (not a separate layer; all 8 software layer slots remain free).
4. **Tools**: All drawing tools (Brush, Brush pen, Pencil, Airbrush, Blending stump, Eraser, Fill, Shapes, plus subtle Wet Watercolor valley granulation). Lasso moves already-textured pixels as-is; Masking fluid stays solid.
5. **Blank paper**: Keep blank paper crisp pure white.
6. **Initial presets**: `None (Smooth)`, `Cold-Press Paper`, `Rough Watercolor`, `Canvas Weave`, and `Laid Paper` with **Strength** and **Scale** sliders.

---

## Verification Needed Before Acceptance

- Host unit tests (`scripts/test_document.sh`): determinism, seamless tile wrap, `NONE` bit-exactness, light-pressure peak skimming vs. firm-pressure valley filling, undo/redo.
- On-device CPU benchmark (`-e brushPerfOnly true`): confirm textured strokes stay within the 8 ms per-sample budget.
- Physical visual check on Manta/Nomad: confirm no moiré/beating against the 8×8 `DotPattern` grid and clean calibrated PNG exports.
