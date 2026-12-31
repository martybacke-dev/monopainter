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

- **Text tool (left panel)**:
  - New **Text** button in the side toolbar (reorderable/toggleable in **Settings → Toolbar**); tapping it opens the Text Editor & Styling dialog directly (canvas taps never launch text).
  - **Visual Font Chooser & Favorites**: 32 bundled open-source scalable fonts (Sans, Serif, Script, Display, Monospace) + Android system fonts + custom `.ttf`/`.otf` fonts in `Document/MonoPaint/Fonts`; every font displays in its actual typeface with category filters and persisted `★` Favorites.
  - **Typography & Layout**: Size (`18–600 px`), Bold, Italic, Underline, Strikethrough, All Caps, Left/Center/Right/Justify (multi-line), Horizontal/Vertical direction, letter & line spacing, placement on current layer (default) or new layer.
  - **Fill, Outline & Backing Frame**: Shade, opacity, Glaze, Cutout/Erase mode, outline width/shade, Hollow outline mode, and Box / Rounded / Callout backing frames.
  - **3D, Angle & Perspective**: Drop shadow, 3D block/shaded/striped extrusions, Bevel/Emboss, Long shadow, Double echo, Slant/Shear, and 4-way Perspective tilt.
  - **Follow Shapes, Curve & Lasso Wrap**: Straight, Arc up/down, Circle out/in, Wave, Arch, Bulge, Pinch, Flag, freehand **Draw curve**, and **Lasso wrap** (shrinks to hug the selected object like the regular Lasso, wrapping cleanly around both smooth curves and sharp 90°+ corners) with a draggable **Start** handle along the contour.
  - **Floating Transform**: Move, resize (with proportion lock & crisp vector re-render), rotate (4° snap), live recolor from the color bar, and floating **Edit (`T`)**, **Place (`✓`)**, and **Trash** badges.
