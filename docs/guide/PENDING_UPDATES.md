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

- **Per-page remembered brush, settings, color, and wetness** (`01663b7`):
  - While a painting is open, each page remembers the last-used brush (or utility tool), brush settings (including Supernote Note pen presets), color, transparent/opaque mode, watercolor mode, canvas wetness, erase mode, and masking fluid mode, restoring them automatically when returning to that page.
  - Reordering, duplicating, inserting, or deleting pages keeps remembered tool states aligned with their pages; untouched or newly added pages keep the current brush/color until you leave them.
  - Session-only: opening or creating another painting wipes all per-page remembered tool states.
