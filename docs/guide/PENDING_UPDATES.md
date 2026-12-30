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

- **Mask a Lasso selection with one tap** (`2026-12-30`):
  - Tapping the **Masking Fluid** control on the top color bar while a **Lasso** selection is floating applies masking fluid over the entire selection (at its current position, scale, and rotation, preserving soft edges) as a single undoable step.
  - Update **Chapter 3 (Lasso Selection)**, **Chapter 4 (Page-Wide Masking Fluid)**, and **FAQ** (parallel to filling a Lasso selection).
