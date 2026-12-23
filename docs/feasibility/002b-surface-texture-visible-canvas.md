# Feasibility study: Visible full-canvas paper/canvas texture — 2026-12-21

Related to: [002-surface-texture.md](002-surface-texture.md)

## Question

In apps like Infinite Painter, the entire blank canvas displays the paper or canvas texture (like real paper), not just the pixels where a brush has painted. Is a visible full-canvas texture practical in Monopainter on Supernote e-ink?

## Verdict

**Yes—technically very practical and fast**, with one important **e-ink visual tradeoff** to manage carefully via a tunable visibility control.

---

## Technical Feasibility (Performance, RAM, Fast E-Ink)

- **Zero extra layer RAM**: `ToneDocument` already composites all visible layers bottom-to-top over a paper base (`255` white). Replacing that constant `255` with a lookup into the existing **64 KB** (`256 × 256`) `PaperTexture` tile costs **0 bytes** of per-page RAM and leaves all 8 layer slots untouched.
- **Native C & Java parity**: Passing the `256 × 256` paper-tone tile (`byte[]`, or `NULL` when off) and `scale` into `ViewportBitmap.nativeCompose`, `ShapePreview.nativeApply`, and `SelectionPreview.nativeApply` adds only a single L1-cached byte lookup per pixel—negligible CPU cost (< 1 ms for a full Manta page) and zero impact on the 8 ms direct `/dev/ebc` stroke budget.
- **Automatic consistency**: Because layers composite source-over the paper base, transparent areas show the textured canvas, semi-transparent washes let the texture shine through, erasing reveals the textured canvas cleanly, and calibrated PNG exports (`exportPixels`) + page thumbnails match the screen automatically.
- **No tool breakage**: `FloodFill` inspects `ToneDocument.layerTone()` (active layer over pure white `255`), so a visible canvas texture never breaks flood-fill region detection.
- **Fast e-ink stays fast**: Rendered through the exact same calibrated 8×8 binary `DotPattern` into `Mode.GRAY` (and `Mode.FAST_BINARY` previews)—no new driver modes or extra flashes.

---

## The E-Ink Visual Tradeoff

On an LCD/OLED tablet (e.g., iPad), blank paper texture uses subtle 2–5% luminance variations (RGB `242–255`). On a 300 PPI Supernote screen using MonoPaint's 8×8 binary dot pattern (`DotPattern`):

- Pure white (`255`) = 64/64 white dots (0 black dots).
- The lightest non-white dot density (`63/64` white) places 1 black dot per 8×8 cell.
- Atelier's lightest palette shade (`225`) is already 50/64 white (22% black coverage).

Therefore, a visible blank-paper texture on e-ink must map **surface peaks to pure white (`255`)** and **surface valleys/recesses to very light dot densities (`225–252`)** so the page stays bright and readable:
- **Canvas Weave & Laid Paper**: Stippled weave hollows and laid ribs read very naturally on e-ink, similar to linen grain or light sketchbook rulings.
- **Cold-Press & Rough Paper**: Light stippling in the deepest valleys gives a subtle speckled paper look; too dark looks noisy/muddy.
- Because taste varies by lighting and preset, exposing a **Canvas visibility** setting (e.g., `0–100%` slider or `Off / Subtle / Medium` toggle inside `PaperTextureDialog`, persisted in `TSM5` with 1 extra byte) lets the user tune or disable the blank-paper appearance independently of brush-tooth strength.

---

## Key Design Questions

1. **Visibility control**: Should blank-canvas visibility be a simple **checkbox ("Show texture on blank canvas")** with a hand-tuned e-ink-friendly subtlety, or a **Visibility slider (0–100%)**?
2. **PNG export**: Should exported PNGs include the visible paper background when enabled? (Recommended: Yes, matching what's on screen.)
3. **Eyedropper on blank paper**: Should sampling blank canvas with the Eyedropper pick pure white (`255`) rather than the stippled paper valley shade? (Recommended: Yes, so tapping blank paper still selects clean white.)
