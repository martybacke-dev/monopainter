# Pending User's Guide Updates

Queue user-facing feature, UI, gesture, brush, or settings changes here whenever
a change is implemented and the user elects to defer updating the User's Guide
until the next batched revision.

When the user approves a User's Guide update:
1. Update the relevant chapter(s), graphics/screenshots, FAQ, and Index entries
   under `docs/guide/`.
2. Run `python docs/guide/scripts/build_guide.py` to regenerate
   `app/src/main/assets/Monopainter_Users_Guide.pdf`,
   `app/src/main/assets/Monopainter_Users_Guide.links.json`, and
   `dist/Monopainter_Users_Guide.pdf`.
3. Clear the incorporated items below.

## Queued Items

- **Pen-only quick brush size sliders**:
  - Slim, vertically centered **Min** (top) and **Max** (bottom) vertical sliders beside the side control panel (snapping to the screen edge when the panel is hidden).
  - Strictly pen-only (ignores fingers and resting palms, passing finger gestures through to the canvas).
  - Active only for brushes, eraser, and blending stump (single-width brushes show one slider; Fill, Shapes, and Lasso hide them). Furthest down = smallest size; live size readout appears beside the thumb while dragging.
  - Configurable in **Settings → Quick brush size sliders**: Show/hide toggle (on by default), **On pen hover** (default) vs **Always on**, and resting **Slider opacity** (`15%–100%`, default 25% Faint; darkens to solid black when hovered or dragged).
