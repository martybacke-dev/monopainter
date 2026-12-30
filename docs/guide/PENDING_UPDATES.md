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

- **Guide Grid button caption & Metric/Imperial 2D grid presets**: Update Chapter 5 to note that the left-toolbar **Guide Grid** button shows only its icon, outline, and top-left lock (no bottom text caption), and document the new 300 PPI 2D Grid size presets (**Metric**: `2 mm`, `4 mm`, `5 mm`, `10 mm`; **Imperial**: `1/8"`, `1/4"`, `1/2"`, `1"`, spacing up to `300 px`).
