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

- **Lasso clipboard indicator & one-tap cross-page Paste**:
  - Copying a **Lasso** selection shows a small clipboard badge in the top-left corner and an edge arrow (`▸` / `▾`) on the **Lasso** toolbar button so it is immediately visible when something is ready to paste onto another layer, page, or painting.
  - Tapping the Lasso button's arrow from any tool (or tapping the selected Lasso button again) opens the **Clipboard** popup with a live dithered thumbnail preview, pixel dimensions, one-tap **Paste**, and **Clear**.
  - Tapping outside a pasted selection while another drawing tool is active places it cleanly without leaving a stray mark.

- **Predictable minimum/maximum brush size limits** (`78cf9bb`):
  - Adjusting a brush's **Maximum** size (in Brush Attributes, the quick brush-size sliders, the 3-finger gesture, or the numeric keypad) stops at the current **Minimum** size (or `2 px` when Minimum is `1 px`) instead of pulling Minimum down with it.
  - Increasing a brush's **Minimum** size past the current **Maximum** size automatically raises Maximum to match across all brush-size controls.

- **Per-page remembered brush, settings, color, and wetness** (`01663b7`):
  - While a painting is open, each page remembers the last-used brush (or utility tool), brush settings (including Supernote Note pen presets), color, transparent/opaque mode, watercolor mode, canvas wetness, erase mode, and masking fluid mode, restoring them automatically when returning to that page.
  - Reordering, duplicating, inserting, or deleting pages keeps remembered tool states aligned with their pages; untouched or newly added pages keep the current brush/color until you leave them.
  - Session-only: opening or creating another painting wipes all per-page remembered tool states.
