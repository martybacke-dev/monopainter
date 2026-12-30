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

- **Timelapse Video Recorder & MP4 Export**: Document **Menu → Record Timelapse…** / **Stop Timelapse…**, the floating **`● REC`** badge, the four capture modes (**Canvas only**, **Canvas + wet watercolor**, **Viewport (zoom & pan)**, and **Full UI**), smooth grayscale vs. e-ink dot appearance, the **Export Timelapse** dialog controls (file name, Full speed / Fit to 15/30/60 s, 15/24/30 fps, final-frame hold, 720p/1080p/Native resolution, orientation matching, and destination folder), and automatic scratch-file cleanup after export or discard.
- **Shapes default-proportion lock & floating toggle**: Document the **Lock default proportion** checkbox in the **Shapes** panel and the floating padlock badge beside the rotate knob for toggling between default-proportion and freestyle resizing before committing a shape.
- **Lasso proportion lock & freestyle resize toggle**: Document the floating padlock badge on Lasso selections (always starting locked to uniform proportion; tap to unlock freestyle X/Y resizing or tap again to re-lock).
