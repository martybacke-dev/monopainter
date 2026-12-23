# Feasibility Study: Slot-Based Brush System & Extensible Brush Engine — 2026-12-22

## Question

Replace MonoPaint's fixed 4 drawing-tool buttons (`Brush`, `Brush pen`, `Pencil`, `Airbrush`) and unbounded "Add to Toolbar" favorites list with a slot-based brush system (4 slots on Nomad, 6 default / configurable on Manta) supporting per-slot quick-access sub-brushes, a scrollable brush library with pinned favorites, and a future catalog of brushes modeled after popular drawing apps (including a **Supernote Note** category). Is this practical on the Supernote Manta/Nomad hardware and MonoPaint architecture?

## Verdict

**Yes — highly practical and a major usability improvement.**

MonoPaint's existing toolbar was built around a small fixed tool list plus flat favorites distinguished only by tiny dots. Fixed brush slots with category icons, dynamic tooltips, per-slot quick-access popovers, and a browsable brush library with calibrated dithered stroke previews eliminate toolbar clutter while scaling cleanly to dozens of brushes within Supernote's e-ink and CPU constraints.

---

## E-Ink & Architectural Analysis

### 1. Slot Button Ergonomics (Portrait & Landscape)
- Putting three separate hit targets inside a `60 × 60 dp` `ToolButton` is tight for fingers and conflicts directionally in landscape mode.
- **Adopted layout (Option 1)**: 2 zones per slot button:
  - Main tap: activate the slot; tapping an already-active slot again (including after drawing on the canvas) opens the **Brush Attributes Panel**.
  - Edge chevron (`▸` in portrait, `▾` in landscape): opens a compact **Slot Popover** showing that slot's quick-access sub-brushes plus **`+ Add to Slot`** and **`Browse All Brushes…`**.

### 2. Visual Identification on E-Ink
- Toolbar slots render crisp category icons (`ToolIcons.of(...)`) through `ControlRaster` so they remain binary/dithered and compatible with `Mode.FAST_BINARY` (`SelectionFeedback`).
- Each slot's dynamic tooltip (`Tooltips.setDynamic`) updates automatically to show the active brush's name and current settings summary.
- Calibrated dithered **stroke sample previews** (`BrushPreview`, rendered through `ToneDocument` + `ToolStrokes` + `DotPattern`) appear inside both the **Brush Selection Dialog** and the **Brush Attributes Panel** (updating live as sliders change).

### 3. Shared Brush Definitions vs. Per-Slot Tweaks
- **Adopted model**: Shared brush definitions in `BrushCatalog`. Editing a brush's attributes updates that brush everywhere it is referenced. Built-in brushes retain immutable `defaultSettings` so the user can always tap **Reset**. Tapping **Copy** forks a new custom brush (favorited by default) so the user can maintain multiple size/behavior variants across slots or sub-brushes.

### 4. Utility Tools & Existing Brushes
- Non-brush utility tools (`Fill`, `Shapes`, `Eraser`, `Blending stump`, `Lasso`, `Layers`, `Zoom`, `Palette`) remain unchanged in the toolbar. Only the brush controls are replaced by the new brush slots. (Specialized eraser brushes may be added to the brush library later.)
- All existing MonoPaint brushes (`Round Brush`, `Flat Brush`, `Filbert Brush`, `Oil Filbert`, `Dry Brush Pen`, `Wet Brush Pen`, `Graphite Pencil`, `Soft Airbrush`) are preserved in a **`Legacy`** category with their existing `ToolControls` attribute panels intact.

### 5. Emulating Popular Drawing App Brushes (Phase 3)
| Brush Family | Feasibility | Notes |
| --- | --- | --- |
| **Inking & Pens** (Technical/Micron, Monoline, G-Pen, Dip Pen, Fountain/Calligraphy, Brush Pen) | **Excellent** | `PressureStroke` + `sweep` + tilt/fixed nib angle + taper. |
| **Pencils & Dry Media** (2H–8B Graphite, Mechanical, Charcoal, Conté, Chalk, Pastel) | **Excellent** | `ToneDabs` + `PaperTexture` + tilt broadening. |
| **Markers & Highlighters** (Chisel, Round Alcohol, Flat Felt) | **Excellent** | Flat/chisel head + `transparentMask` glaze. |
| **Paint & Bristle** (Oil Filbert, Dry Brush, Gouache, Acrylic, Sumi-e) | **Very Good** | `PressureStroke` + `PaintLoad` + revived `BristleTexture`. |
| **Watercolor & Washes** (Wet Wash, Flat Wash, Bloom/Bleed, Water Blender) | **Excellent** | `WetWatercolor` + `BrushInk` + `WatercolorWash` + `CanvasGravity`. |
| **Airbrush, Stipple & Texture** (Soft Airbrush, Grain Shader, Stipple, Splatter) | **Very Good** | Distance-spaced dabs + scatter/jitter. |
| **Supernote Note Category** | **Excellent** | Planned category replicating Supernote Note's pens, pencils, and markers. |
| **Heavy Multi-Stamp Rotated Brushes (>128 px)** | **Skipped** | Rotating large textured bitmaps in Java at 240 Hz risks exceeding the 8 ms `/dev/ebc` budget. |
| **3D Impasto Lighting / Chromatic Mixing** | **Skipped** | Monochrome 65-shade e-ink panel; not applicable. |

---

## Confirmed Decisions (2026-12-22)

1. **Slot Button Layout**: Option 1 — 2 zones per slot (main body activates / 2nd+ tap opens attributes; edge chevron opens the Slot Popover with quick-access sub-brushes, `+ Add to Slot`, and `Browse All Brushes…`).
2. **Second-Tap Behavior**: Tapping an already-active brush slot always opens the Brush Attributes Panel (including after drawing on the canvas).
3. **Slot Visuals**: Category icons on the toolbar slot button, dynamic tooltips reflecting the active brush's details, and calibrated dithered stroke sample previews in the Brush Attributes Panel and Brush Selection Dialog.
4. **Utility Tools Unchanged**: Keep `Fill`, `Shapes`, `Eraser`, `Blending stump`, `Lasso`, `Layers`, `Zoom`, and `Palette` unchanged (minus "Add to Toolbar" in `ToolSettingsPanel`).
5. **Slot Count**: Default **4** slots on Nomad, **6** slots on Manta (`5` on other tablets), configurable **2–8** in **Settings → Toolbar**.
6. **Brush Ownership**: Shared brush definitions in `BrushCatalog` with **Copy** (fork to `Custom`) and **Reset** (restore built-in default).
7. **Legacy Category**: Existing MonoPaint brushes and their attribute panels are preserved under the **`Legacy`** category.
8. **Future Emulated Brushes**: Skip >128 px rotated multi-stamp and 3D impasto brushes; include a planned **`Supernote Note`** category alongside other emulated brush families in Phase 3.
