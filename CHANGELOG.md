# Changelog

User-facing changes since the last release. Add an entry under **Unreleased**
with each change; when cutting a release, turn that section into
`dist/RELEASE_NOTES.md` and retitle it with the new version.

## 0.8 (Unreleased)

- **Smooth Bézier custom shapes, native SVG import, named groups & bulk management**:
  - **High-precision vector tracing & `.snstk` sticker import**: Supernote
    `.snstk` imports now decode the high-resolution vector stroke trails
    (`STICKERTRAILS`) when present instead of only the 96×96 preview bitmap,
    and vector tracing now uses sub-pixel contour extraction with smooth cubic
    Bézier curves so enlarged shapes stay crisp and smooth at any size.
  - **Native SVG vector import**: Import `.svg` files directly as custom vector
    shapes (`+ Import → SVG vector (.svg)`) with full mathematical curve
    precision and zero rasterization loss.
  - **Named groups, auto-splitting & search**: Imported `.snstk` sticker packs
    are placed into their own named group tab (all stickers from the pack stay
    together in one tab), while other custom shapes automatically split into a
    new group once a group exceeds 50 shapes. Use the search bar in the Custom
    tab to filter shapes by name, or long-press any group tab to rename or
    delete it.
  - **Bulk Select & Select All**: Tap **Select** in the Custom shapes tab to
    multi-select shapes—use **Select All** to select every visible shape in the
    current tab (then uncheck any you want to keep), and **Delete**, **Move**,
    or **Export** them in one step.
  - **Grouped & portable exports**: **Export** now lets you export *all* custom
    shapes regardless of source as a lossless Monopainter `.zip` pack
    (preserving group tabs when transferring to another Supernote), a **Portable
    SVG & PNG (.zip)** archive organized into folders by group for Inkscape,
    Illustrator, and other apps, or a Supernote `.snstk` sticker pack.

- **Lasso clipboard indicator & one-tap cross-page Paste**:
  - Copying a **Lasso** selection now displays a small clipboard badge and
    edge arrow (`▸` / `▾`) on the **Lasso** toolbar button so you can see at a
    glance when something is ready to paste on another layer, page, or painting.
  - Tap the Lasso button's arrow from *any* tool (or tap the selected Lasso
    button again) to open the **Clipboard** popup with a live thumbnail preview,
    pixel dimensions, one-tap **Paste**, and **Clear**.
  - Tapping outside a pasted selection while another drawing tool is active now
    cleanly places it without leaving an accidental dot on the canvas.

- **Predictable minimum/maximum brush size limits**:
  - Adjusting a brush's **Maximum** size (in Brush Attributes, the quick
    brush-size sliders, the 3-finger gesture, or the numeric keypad) now stops
    at the current **Minimum** size instead of pulling the minimum size down
    with it.
  - Increasing a brush's **Minimum** size past the current **Maximum** size
    automatically raises the maximum size to match across all size controls.

- **Per-page remembered brush, color & wetness**:
  - While a painting is open, each page remembers the brush (or utility tool),
    brush settings, color, transparent/opaque mode, watercolor mode, and canvas
    wetness last used on that page, restoring them automatically whenever you
    return to it.
  - Reordering, duplicating, inserting, or deleting pages keeps every page's
    remembered settings aligned with its page, and opening or creating another
    painting starts fresh without carrying over old per-page settings.

- **Reorderable brush slots & sub-brushes**:
  - Reorder your toolbar brush slots directly from each slot's quick popover
    (`▸` / `▾` chevron → header **↑ / ↓**) or from **Settings → Toolbar** right
    below the brush slot count control. Moving a slot preserves all of its
    sub-brushes and keeps the active brush selected.
  - Reorder the brushes **within any brush slot** using the per-brush **↑ / ↓**
    arrows right inside that slot's quick popover.

- **Page overview reordering, multi-delete & page management**:
  - **Drag-and-drop reordering**: Long-press any page thumbnail in the **Pages**
    overview and drag it to a new position with a live drop indicator.
  - **Keypad move (before / after page X)**: Tap **Move…** to enter an exact
    destination page number on the e-ink numeric keypad and place the page
    **After page X** (default) or **Before page X**.
  - **Multi-select & batch delete**: Tap **Select** to check one or more pages
    (with **Select all / Clear**), then **Delete** them together in a single
    confirmed action (always keeping at least one page).
  - **Duplicate & Add pages**: Duplicate any selected page or open **+ Add
    pages…** directly from the Pages overview.

- **Add multiple pages before or after the current page**:
  - Tapping **Add page** in the top-right page controls now opens the **Add
    pages** dialog where you can choose **After current page** (default) or
    **Before current page**, and pick how many blank pages to insert using the
    `−`/`+` stepper, quick-pick chips (`1`, `2`, `5`, `10`), or tapping the
    count to enter an exact number on the numeric keypad.

- **Pen-only quick brush size sliders**:
  - Added slim, vertically centered **Min** (top) and **Max** (bottom) brush
    size sliders right against the side control panel (snapping to the screen
    edge whenever the side panel is hidden).
  - Strictly **pen-only**: fingers and resting palms pass right through to the
    canvas without moving the sliders.
  - **Proximity hover**: reveals (in **On pen hover** mode) and darkens only
    when the pen hovers within a few pixels of the sliders—staying completely
    calm and flicker-free while drawing elsewhere on the canvas.
  - **Relative non-linear fine-tuning**: dragging adjusts smoothly relative to
    the last-set brush size (with fine `±5 px` Min / `±10 px` Max resolution
    over the first third of travel and the full range over the remaining
    two-thirds), and displays a live brush-size preview popup adjacent to the
    active brush's toolbar button.
  - Active for all brushes, the eraser, and the blending stump (single-width
    brushes show one slider; Fill, Shapes, and Lasso hide the sliders).
  - Configurable in **Settings → Quick brush size sliders**: toggle active/off
    (on by default), choose **On pen hover** (default) or **Always on**, and
    adjust resting opacity (faint 25% by default).

- **Custom Shapes tab, Lasso capture, PNG/GIF, `.zip` & Supernote `.snstk` stickers**:
  - Added a **Built-in | Custom** tab bar to the **Shapes** panel.
  - **Add from Canvas (`+ Lasso`)**: Lasso any artwork across all visible
    layers (leaving your drawing untouched); white pixels are automatically
    removed to a clean transparent background.
  - **Dual Vector & Picture Stamp mode**: Automatically detects whether a
    captured or imported shape is a flat silhouette/line drawing (**Vector
    shape**—auto-traced with interior holes so it scales crisply to any size
    with Outline, Filled, Line Styles, and Color Bar shading) or shaded artwork
    (**Picture stamp**—saved at high resolution with full grayscale shading and
    transparency, placed as a movable/resizable/rotatable stamp), with a live
    preview toggle to switch between the two.
  - **Import & Export**: Import standalone **PNG** and **GIF** files (honoring
    existing transparency), lossless Monopainter **`.zip`** shape packs (in
    `Document/MonoPaint/Shapes/` for Manta ↔ Nomad transfer), and native
    **Supernote `.snstk` sticker packs** (in `EXPORT/`, with a searchable
    multi-sticker picker for large packs). Export all or selected custom shapes
    to either `.zip` or Supernote `.snstk`.

- **Text tool in the left panel**:
  - Added a dedicated **Text** button to the side toolbar (reorderable and
    toggleable in **Settings → Toolbar**). Opening it lets you type single- or
    multi-line text and float it onto the canvas—tapping the canvas never
    accidentally opens the text editor.
  - **Visual Font Chooser & Favorites**: Includes **32 bundled scalable fonts**
    (Sans, Serif, Script, Display, and Monospace) in addition to Android system
    fonts and any custom `.ttf`/`.otf` fonts you place in
    `Document/MonoPaint/Fonts`. Every font renders in its actual typeface with
    category filters and `★` Favorites pinned at the top.
  - **Typography, Fill & Frames**: Supports Bold, Italic, Underline,
    Strikethrough, All Caps, Left/Center/Right/Justify alignment (for multi-line
    text), Horizontal or Vertical direction, letter & line spacing, opacity,
    glaze, cutout/erase mode, outline width & shade, hollow outline lettering,
    and optional Box / Rounded / Callout backing frames.
  - **3D, Angle & Perspective Effects**: Drop shadow, 3D solid/shaded/striped
    extrusion, Bevel/Emboss, Long shadow, Double echo, Slant/Shear, and
    4-direction Perspective tilt.
  - **Follow Shapes, Freehand Curves & Lasso Wrap**: Bend text along Arcs,
    Circles, Waves, Arch, Bulge, Pinch, Flag, a freehand curve you draw on the
    canvas, or a **Lasso loop** that shrinks to hug the selected object (just
    like the regular Lasso) and wraps cleanly around both smooth curves and
    sharp 90°+ corners—with a draggable **Start** handle to slide the text
    smoothly around the object to the exact starting point. Text placed along a
    drawn curve or lasso automatically measures the actual font, descenders,
    underlines, outlines, drop shadows, and 3D effects so descender-free text
    sits tightly against the curve while no letters or effects cover or dip
    below it.
  - **Move, Resize, Rotate & Layer Choice**: Adjust position, scale (uniform
    or unlocked, re-rendered crisply from vector outlines), and rotation on the
    canvas, recolor live from the color bar, or tap the floating **T** badge to
    re-edit before placing onto the **current layer** (default) or a **new
    layer** as one undoable step.

- **Layers panel improvements & layer merging**:
  - The **Layers** panel now stays open while you switch layers, adjust
    opacity, toggle visibility, rename, merge, delete, or change paper texture,
    closing only when you tap **Done**.
  - Added a **Merge…** button to the Layers panel with **Merge down**, **Merge
    visible**, **Merge all**, and a checklist to merge any combination of
    selected layers. Merging preserves exact source-over opacity and is a
    single undoable step.

- **Paint Bucket (Fill) texture angle, live preview & Reset**:
  - When a texture is enabled on the **Fill (Paint Bucket)** tool, you can now
    rotate its **Angle (`0–180°`)**, watch a live 1:1 dithered **texture
    preview** as you adjust scale, strength, angle, or invert, and tap
    **Reset** to return all Fill settings and texture options to their defaults.

- **Tappable bottom-left page number**: Tapping the page indicator (`Pg 1`,
  `Pg 2`, etc.) at the bottom-left of the sidebar now opens the **Pages**
  overview dialog.

- **Shapes button shows the selected shape**: Selecting a shape (and toggling
  filled/outline) in the Shapes panel updates the **Shapes** toolbar button
  icon to display that shape.

- **Brush name on hover**: Hovering your stylus over any brush slot button in
  the side panel for about half a second now displays a crisp monochrome badge
  with that brush's name.

- **Guide Grid darkness, line thickness & defaults**:
  - **Grid darkness** can now be dialed much fainter (down to **5%** instead
    of 20%), with **Use as default** and **Reset to default** buttons.
  - Added a **Line thickness** slider (**1–8 px**, also scaling dot-grid dot
    size) with its own **Use as default** and **Reset to default** buttons.
  - Saved defaults apply automatically to newly configured guide grids.

- **Clearer menu names & consistent capitalization**:
  - Renamed **Open User's Guide (PDF)** to **Open User's Guide**.
  - Renamed **Export Drawing…** to **Export painting…**.
  - Renamed **About painting** to **About this painting**.
  - Standardized menu and dialog titles to consistent sentence case across the
    app (including **Record/Stop timelapse…**, **Guide grid**, **Add brush to
    slot**, **Browse all brushes…**, and **End recording?**).

- **Mask a Lasso selection with one tap**: While a **Lasso** selection is
  floating, tapping the **Masking Fluid** button on the top color bar now
  applies masking fluid over the entire selection (preserving soft edges and
  any move/scale/rotation) as a single undoable step.

- **New Texture Library & 4 new shading/texture brushes (Dash 45, Denimite,
  Tone Shader, Texture)**:
  - **Shared Texture Library (24 e-ink textures)**: Added a curated monochrome
    library of 24 seamless tileable textures tuned for crisp e-ink clarity—
    including *Fine Tooth*, *Linen Weave*, *Burlap Canvas*, *Diagonal Twill*,
    *Polka Dots*, *Bold Dots*, *Checkerboard*, *Graph Grid*, *Isometric Grid*,
    *Scattered Stars*, *Vertical/Horizontal Stripes*, *Brick Wall*, *Stacked
    Slate*, *Crackle Mosaic*, *Wood Planks*, *Tree Bark*, *Crumpled Paper*,
    *Rough Stucco*, *Pebbles & Gravel*, *Cloud Mottle*, *Organic Blotches*,
    *Bold Chevron*, and *Fine Stipple Grain*—with a visual 3-column e-ink
    picker plus **Scale (`25–250%`)**, **Strength/Depth**, and **Invert**
    controls. Available on the **Texture** brush, **Tone Shader**, the **Fill
    (Paint Bucket)** tool (Flat, Linear, and Circular gradients), and
    optionally on any standard **Brush**, **Pencil**, or **Airbrush**.
  - **Dash 45**: Canvas-anchored parallel diagonal hatching dashes (default
    `45°`, adjustable `0–180°`) with crisp scattered edges, pressure-sensitive
    tone buildup, **Dash size**, **Density**, **Softness**, and **Flow**.
  - **Denimite**: Dense canvas-anchored field of short tangled micro-fibers
    with scattered edges and **Fiber size**, **Density**, **Softness**, and
    **Flow** controls.
  - **Tone Shader**: Soft velvety shading brush modulated by a fixed
    fine-tooth grain (default *Fine Tooth*) that reveals delicate texture on
    light strokes and smoothly fills to deep solid tone on firm or layered
    passes.
  - **Texture**: Dedicated generic texture-painting brush that paints any
    texture from the Texture Library in canvas-anchored alignment with
    **Scale**, **Depth**, **Angle (`0–180°`)**, **Invert**, **Softness**, and
    **Flow**.

- **New pattern & decorative brushes (Doodle Dots, Cut Out, Ribbon, Grid, Tube)**:
  Added five new built-in brushes under **Airbrush, Stipple & Texture**:
  - **Doodle Dots**: Lays a playful trail of dots along your stroke with
    selectable dot shapes (**Organic**, **Round**, **Square**, **Diamond**,
    and **Star**), plus **Size**, **Spacing**, **Irregularity**, and **Flow**
    controls.
  - **Cut Out**: Draws smooth curved dashed and dotted lines along your stroke
    with selectable dash rhythms (**Medium Dash**, **Short Dash**, **Long Dash**,
    **Dash Dot**, **Dash Dot Dot**, and **Dotted**), plus **Width**,
    **Spacing**, and **Flow** controls.
  - **Ribbon**: Draws a folded two-sided 3D ribbon whose front and lighter
    edged back flip automatically when your stroke changes direction, with
    **Ribbon style** (**Two-Tone**, **Light Back**, **Outline Back**,
    **Shaded**), pressure-sensitive **Min/Max width**, **Follow pen tilt**,
    **Nib angle**, and **Flow** controls.
  - **Grid**: Paints a canvas-anchored procedural grid texture with soft
    pressure-sensitive buildup so you can fade grids in gradually and layer
    passes cleanly. Supports 6 geometries (**Square**, **Isometric**, **Hex**,
    **Brick**, **Dot Grid**, and **Cross Grid**) plus **Brush size**,
    **Cell size**, **Line thickness**, **Grid angle**, **Softness**, and
    **Flow**.
  - **Tube**: Draws a 3D shaded or wireframe extruded tube that coils over
    itself as you stroke, with 6 cross-section shapes (**Circle**, **Ellipse**,
    **Square**, **Diamond**, **Hexagon**, and **Star**), 5 rendering styles
    (**Smooth**, **Glossy**, **Metallic**, **Outline**, and **Wireframe** with
    hidden-line removal, longitudinal ribs, and cross-section rings),
    pressure-sensitive **Min/Max diameter**, **Light angle** (`0–360°`), and
    **Flow**.

- **Updated Illustrated User's Guide (Edition 0.8)**: Added a complete
  **How to Install & Update Monopainter** section (with beginner-friendly ADB
  step-by-step instructions for Windows and Mac, graphical sideloader and
  third-party file manager alternatives, and in-place update instructions), a
  full **Guide Grids & Guided Drawing** chapter with diagram (including 300 PPI
  Metric/Imperial 2D grid presets), **Timelapse Video** recording/export
  documentation, Shapes & Lasso proportion-lock badges, the Layers active-layer
  badge, and updated File Menu references.

- **Guide Grids & Guided Drawing**: Added a dedicated **Guide Grid** control
  to the side toolbar (with quick-tap visibility toggle, top-left padlock
  switch for guided drawing, and chevron for full grid settings). Supports 6
  non-destructive per-page grid modes without consuming any of the 8 artwork
  layers: **Grid** (lines or dots, with metric 2/4/5/10 mm and imperial
  1/8", 1/4", 1/2", 1" size presets at 300 PPI), **Isometric**, **Curvilinear** (5-Point
  Fisheye, 4-Point Vertical Cylindrical, and 4-Point Horizontal Panoramic),
  **1-Point**, **2-Point**, and **3-Point Perspective**. Includes draggable
  on-canvas handles (**Edit Handles**), spacing/density/spread/angle/darkness
  controls, **Above** (default) or **Below artwork** placement, guided drawing
  for all brushes and the eraser anywhere between grid lines (even when the
  grid is hidden), per-page persistence & page-duplication inheritance, and an
  optional **Include visible guide grid** checkbox in **Export Drawing…**
  (off by default, never exported when hidden).

- **Active layer indicator on the Layers toolbar icon**: When a page has more
  than one layer, the bottom of the **Layers** button now shows which layer is
  active (for example, `2 of 4`). On single-layer pages, no indicator is shown.

- **User's Guide moved to the main menu**: Moved **Open User's Guide (PDF)**
  from inside **Settings** to the bottom of the main hamburger menu (below
  **Settings**), with its description combined into its long-press tooltip.

- **Freestyle proportion toggle for Lasso selections**: Floating Lasso
  selections (and imported/pasted images) now include the same padlock badge
  beside the action icons. They always start locked to uniform proportion;
  tapping the padlock unlocks freestyle X/Y stretching, and tapping it again
  re-locks to uniform proportion.

- **Default-proportion lock & live toggle for all Shapes**: Added a **Lock
  default proportion** checkbox in the **Shapes** panel so any box-based shape
  (polygons, stars, rectangles, cones, cylinders, prisms, etc.) can be created
  at its natural aspect ratio. While a shape is floating before commit, a
  padlock badge beside the rotate knob lets you toggle between **Locked
  (default proportion)** and **Freestyle** resizing at any time.

- **Reliable 2/3-finger brush size overlay when lowering the pen**: Deferred
  finger-tap dismissal of the brush-size overlay to finger-up so a palm touching
  the glass right before the pen tip arrives no longer dismisses the overlay.

- **Cleaner hover cursor cleanup over gray strokes**: Forced a clean gray-mode
  e-ink refresh pass when fast-binary previews (such as the hovering brush
  cursor) end, clearing residual ghosting trails over non-black strokes.

- **Timelapse Video Recorder & MP4 Export**: Record timelapses of your drawing
  from **Menu → Record Timelapse…** with four capture modes (**Canvas only**
  default, **Canvas + wet watercolor**, **Viewport (zoom & pan)**, and **Full
  UI**) plus smooth grayscale or e-ink dot appearance. Tapping **Menu → Stop
  Timelapse…** or the floating **`● REC`** badge opens the **Export Timelapse**
  dialog with pacing controls (full speed or fit to 15/30/60 s), frame rate
  (15/24/30 fps), final-frame hold (Off/2/3/5 s), resolution (720p/1080p/Native),
  orientation matching, and destination folder selection. Internal capture
  scratch files are automatically deleted as soon as the MP4 finishes exporting
  or if you discard/cancel the recording.

- **Illustrated Grayscale User's Guide (PDF) in Settings**: Added a
  comprehensive 36-page illustrated grayscale User's Guide formatted natively
  for Supernote Nomad and Manta (with Introduction, Beginner's Guide, Full
  Advanced Guide, FAQ, hyperlinked Table of Contents, and hyperlinked
  Alphabetical Index). Tap **Open User's Guide (PDF)** in **Menu → Settings**
  to read it directly in Monopainter with clickable links and a Contents
  drawer, or save/view the synced copy in `Document/Monopainter/` inside
  Supernote's built-in Document Reader. Also included in release distributions.

- **Upgraded Shapes tool with 36 shapes and 7 line styles**: Expanded the
  **Shapes** picker into a crisp 6×6 icon grid featuring 36 geometric shapes
  (lines, wavy lines, curves, single and double straight/curved arrows, 2D and
  3D coordinate axes, curly brackets, triangles, trapezoids, polygons, stars,
  and 3D solids with dashed hidden edges) plus 7 solid/dashed/dotted line
  styles, outline width `−`/`+` step buttons, and a dynamic toolbar icon that
  shows your active shape.

- **Smooth rapid sketching with Brush Cursor on Nomad**: Fixed lag during
  rapid strokes (such as cross-hatching) when the **Brush cursor** is enabled
  on the Nomad. The hover cursor now waits briefly after a stroke before
  reappearing, and the fast preview display session is reused instead of being
  rebuilt between strokes.

- **Micron nib-size presets for Technical Fineliner**: Replaced the width
  slider on **Technical Fineliner** with a fixed-width radio-button grid of 10
  Micron nib sizes (**003 · 0.15 mm** through **12 · 0.70 mm**), a toolbar nib
  code badge (`003`–`12`), and 2-finger on-canvas nib-size stepping.

- **Fill Lasso selection with Paint Bucket**: While a Lasso selection is
  floating, tapping the **Paint Bucket** recolors the selected pixels to your
  current shade (preserving soft edges) while keeping the selection floating on
  the Lasso tool. You can also pick a new shade from the color bar or
  eyedropper while a selection is floating and tap Paint Bucket again before
  placing it.

- **Snappier on-canvas brush size & nib rotation, smooth 360° knob orbit, and
  exact-entry keypad**: Optimized the 2- and 3-finger hold brush size and
  nib-angle overlay with single-region incremental updates and display-paced
  coalescing so continuous drags stay responsive without falling behind. Fixed
  the rotation handle jumping 180° when crossing 12 o'clock or 6 o'clock. You
  can now tap the size or angle readout box in the upper-right corner of the
  overlay to open a numeric keypad and type an exact pixel size or angle
  (`0–180°`).

- **Cleaner pen, marker, and watercolor settings & aligned Brush Cursor
  buttons**: Removed the **Oil paint mode when opaque** option from all
  **Inking & Pens** brushes (Technical Fineliner, Monoline Ink, Manga G-Pen,
  Flex Dip Pen, Italic Fountain Pen, Sumi Ink Brush), all **Markers &
  Highlighters**, and all **Watercolor & Washes**. Fixed vertical alignment and
  text clipping on the three **Brush cursor** radio buttons (*Off*, *Hover
  only*, *While drawing*) in brush settings panels and App Settings.

- **Swipe left on the last page to add a new page**: Swiping left from the
  right side of the canvas when you are already on the last page now adds a new
  page and switches to it automatically.

- **9 tilt-driven Drawing Pencils (4H–8B) and Technical Pencil**: Replaced
  the 4 graphite presets and experimental Test Pencil under **Pencils & Dry
  Media** with a full 9-grade set (**4H, 2H, H, HB, B, 2B, 4B, 6B, 8B**), all
  powered by the new tilt-driven pencil engine (width controlled purely by
  tilt, **Pressure sensitivity** for darkness, and **Tilt fade** to soften
  broad tilted shading). Also added **Technical Pencil**, a mechanical pencil
  with fixed lead-size radio presets (`0.2–2.0 mm`), hardness grades
  (`H, HB, B, 2B, 4B`), fine graphite tooth, subtle built-in pressure
  darkening, a toolbar `mm` badge, and 2-finger on-canvas lead-size stepping.

- **Fixed width for all Markers & Highlighters**: All four brushes in
  **Markers & Highlighters** (Chisel Marker, Round Alcohol Marker, Flat Felt
  Marker, and Wide Highlighter) now draw at a constant, fixed width with a
  single **Width** slider—just like the fixed-width pens—instead of varying
  width with pen pressure.

- **Dryness control for pens & markers and upgraded dry-brush bristles**:
  Brushes in **Inking & Pens** and **Markers & Highlighters** now show a
  **Dryness (0–80%)** slider instead of **Bristles**. Markers and highlighters
  draw tight, straight, stroke-following dry-felt streaks with subtle edge ink
  catch; pens and fineliners sputter and skip naturally on fast or light
  strokes. Every pass uses a fresh pattern so brushing over the same spot
  progressively fills in. Actual bristle brushes (**Paint & Bristle** and
  **Legacy**) also gain speed-sensitive dry breakup, paper-valley skipping, and
  outer-hair fraying along the stroke.

- **Cleaner settings for fixed-shape brushes**: Removed the Round / Flat /
  Filbert tip selector from the settings panels for brushes in **Markers &
  Highlighters** and **Inking & Pens**, since each of those brushes has a
  predefined tip shape.

- **Automatic toolbar restore on tablet wake**: If both control panels are
  hidden (Canvas only mode) when the tablet goes to sleep, waking the tablet
  now brings both panels back automatically so a blank page never looks like a
  frozen or blank screen.

- **On-canvas brush size & nib angle gesture (2- and 3-finger hold + pen
  drag)**: Press and hold **2 fingers** on the canvas (for minimum size, or
  width on single-width brushes and Supernote Note pens) or **3 fingers** (for
  maximum size on variable-width brushes) to enter configuration mode. A
  fixed-size, high-contrast on-screen overlay immediately appears showing the
  live brush outline at its current nib rotation, current pixel size, and
  labeled **Decrease** / **Increase** left/right arrows; touch the pen down and
  drag left or right to adjust, then lift the pen to apply (also reflected in
  the brush settings panel). For shaped nibs (Flat and Filbert) opened with a
  2-finger hold, a circular Lasso-style rotate handle inside the box lets you
  drag around the nib to rotate its angle (`0°–180°`, with 4° quarter-turn
  snapping).

- **Brush cursor (Off / Hover only / While drawing)**: Added an opt-in
  **Brush cursor** setting in **Settings** (default **Off**). **Hover only**
  shows the brush's actual shape and tilt while hovering above the screen—with
  a dashed outer ring for maximum size and a solid inner ring for minimum size
  on pressure-sensitive brushes (or a single solid outline for fixed-width
  brushes). **While drawing** also tracks the live pressure and tilt outline
  on the canvas as you draw. Each brush's settings panel has matching **Off /
  Hover only / While drawing** override buttons and an **Ignore System Default**
  checkbox to keep the cursor off for that brush even when the global setting
  is enabled. Also added a **Cursor outline** thickness slider (1–6 px, default
  1 px) in **Settings** with a live light/dark preview and a **Reset** button
  so you can make the cursor bolder and darker on e-ink.

- **Flowing brush bristles**: Brushes with **Bristles** enabled now lay down
  organic, randomized bristle streaks that follow the direction of your stroke
  around curves and turns—with natural dry-brush breakup along the stroke—
  instead of revealing a fixed vertical pattern on the page.
- **Export Drawing (PDF, ZIP of PNGs, and PNG)**: Renamed **Export PNG…** to
  **Export Drawing…** and redesigned the export dialog with clear sections for
  pages, format, file name (with automatic extension preview), appearance, and
  destination. Export the current page as **PNG** or **PDF**, or export all
  pages (up to 200) as a compact **PDF** (default) or a **ZIP of numbered
  PNGs**. Clarified the **Use e-ink dot pattern (for Supernote viewing)**
  option and tooltip, added **Overwrite** vs. **Keep Both** (`name (1).ext`)
  handling when a file already exists, and added a live progress dialog with
  estimated time remaining and a **Cancel** button.
- **Slot-based brush system**: Replaced the four fixed brush tool buttons and
  the "Add to Toolbar" favorites strip with configurable brush slots (4 by
  default on Nomad, 6 on Manta, adjustable from 2 to 8 in **Settings →
  Toolbar**). Each slot has two tap zones: tap the main icon to activate the
  brush (or tap again to open **Brush Attributes**), and tap the edge arrow to
  open that slot's quick-access sub-brush list.
- **Brush Library with Favorites and stroke previews**: Browse all available
  brushes in a scrollable dialog with **Favorites (`★`)** pinned at the top and
  live calibrated dithered stroke previews. All existing MonoPaint brushes are
  preserved in the **Legacy** category with their existing controls intact.
- **Shared brush definitions with Copy & Reset**: Editing a brush updates it
  wherever it is used; built-in brushes can always be reset to their defaults,
  and **Copy** forks a new custom brush in the **Custom** category. Existing
  custom brush favorites are migrated automatically on first launch.
- **Supernote Note brush category & attribute panels**: Added four built-in
  brushes modeled after the Supernote Note app — **Needle-point Pen** (fixed
  width, 4 presets from 0.1–2.0 mm), **Ink Pen** (pressure-sensitive tapered
  stroke, 3 presets from 0.3–2.0 mm), **Calligraphy Pen** (broad-nib thick/thin
  pressure-sensitive stroke, 3 presets from 0.5–2.0 mm), and **Marker**
  (pressure-sensitive squared flat stroke) — each with matching Supernote Note
  toolbar icons, mm slot captions, and a dedicated Note-style attribute panel
  with definable width presets, `(−) / (+)` stroke-preview stepper, 4 preset
  shade buttons, and **Restore Defaults**.
- **Live brush tooltips and previews**: Hover/hold tooltips on each brush slot
  now display the active brush's name and current settings, and **Brush
  Attributes** includes a live sample stroke preview.
- **Six new curated brush families (30 built-in brushes)**: Added **Inking &
  Pens** (Technical Fineliner, Monoline Ink, Manga G-Pen, Flex Dip Pen, Italic
  Fountain Pen, Sumi Ink Brush), **Pencils & Dry Media** (2H Drafting, HB
  Sketch, 4B Shading, 8B Soft Graphite, Vine Charcoal, Soft Chalk Pastel),
  **Markers & Highlighters** (Chisel Marker, Round Alcohol Marker, Flat Felt
  Marker, Wide Highlighter), **Paint & Bristle** (Flat Bristle, Dry Brush,
  Opaque Gouache, Heavy Acrylic, Sumi-e Dry Bristle), **Watercolor & Washes**
  (Wet Wash, Flat Wash, Bloom & Bleed, Clear Water Blender), and **Airbrush,
  Stipple & Texture** (Fine Airbrush, Grain Shader, Fine Stipple, Ink Splatter,
  Coarse Spray). Parameters were calibrated using CC0/ISC open-source brush
  references (MyPaint, libmypaint, and Krita) plus physical nib and graphite
  standards.
- **Category-based Brush Browser**: The **Choose Brush** dialog now shows a
  two-pane layout with **Favorites** and all brush categories (with counts) on
  the left, and only the selected category's brushes and dithered previews on
  the right for fast browsing on e-ink.
- **New brush engine controls**: Added **Follow pen tilt** and **Nib angle**
  (for fixed-angle italic/chisel nibs), **Bristles** (paper-aligned bristle
  lanes), dry-media **Grain** (clumped charcoal/chalk texture), and airbrush
  **Scatter** and **Spacing** (for grain shaders, stipple, spray, and
  splatter).
- **Clean up temporary `working_pages` files**: Prevented internal temporary
  page files from leaking into the shared drawings folder or accumulating across
  sessions, and automatically cleaned up any leftover `working_pages` folder on
  startup.
- **Cross Hatch 1 & Cross Hatch 2 brushes**: Added two new hatching pattern
  brushes under **Airbrush, Stipple & Texture** — **Cross Hatch 1** (alternating
  criss-cross diagonal hatch bands) and **Cross Hatch 2** (4-line parallel
  hatching ribbon that follows your stroke). Adjusting **Thickness** scales both
  the line width and the spacing between hatch lines together.
- **Pixel-hugging marching-ants Lasso selection**: Drawing a Lasso loop now
  shows a crisp dashed line, and lifting a selection wraps its outline tightly
  around the actual artwork (including multiple separated pieces) instead of a
  box. On fast e-ink devices, the dashed outline gently marches for a few
  seconds and then pauses automatically to save battery and prevent ghosting.
- **Automatic paint-mode switching (Settings toggle)**: Selecting a brush now
  automatically switches to its natural paint mode (opaque, transparent glaze,
  watercolor, or smooth edges). You can turn this off in **Settings →
  Auto-switch paint mode for brushes**.

## 0.6.2

- **Lasso copy and multi-paste**: A floating Lasso selection now includes Copy
  and Paste handles alongside Rotate and Delete. Tap Copy, then Paste to place
  a duplicate with full move, rotate, and resize controls; after positioning
  the copy, tapping Paste again repeats the same relative offset, rotation,
  and size change for rapid step-and-repeat patterns. You can also tap the
  selected Lasso toolbar button to paste onto another layer or page.
- **Up to 200 pages per painting**: Raised the maximum page count per painting
  from 100 to 200.
- **Disk usage and free space in About painting**: **Menu → About painting**
  now displays the saved drawing's file size on disk alongside the device's
  available free storage space.
- **Predictive page preloading**: When flipping forward or backward through
  pages, Monopainter anticipates your scroll direction and preloads the next
  page in the background so consecutive page turns appear faster, then discards
  preloaded pages from memory after 10 seconds of inactivity.

## 0.6.1

- **Full-screen canvas independent of control panels**: The canvas now always
  spans the full tablet screen behind the top and side control bars, so initial
  page sizing, fit-to-screen, zooming, and rotation never shift or resize when
  panels are shown or hidden.
- **About painting**: Added **Menu → About painting** to view the current
  painting's canvas size, page count, layers, paper texture, zoom/rotation, and
  RAM/disk memory usage.

## 0.6

- **Variable page resolution for new paintings**: Starting a new painting now
  lets you choose the page size from presets spanning your tablet's full screen
  size (smallest allowed, including the space behind the control bars) up to
  **3000 × 4000 (12 MP)**, or enter a custom width and height. All pages added
  to a painting inherit its size, and your last chosen size becomes the default.
- **No more "Expand canvas?" prompt in fullscreen**: Because every new painting
  already covers at least the full device screen behind the control panels,
  hiding the bars simply reveals the rest of the page without prompting to
  expand it.
- **Free two-finger canvas rotation with degree badge**: With Zoom unlocked,
  twist two fingers to rotate the canvas to any angle (with soft snapping at
  0°, 90°, 180°, and −90°) while brushes and pen tilt stay aligned. A floating
  rotation badge (e.g. `↺ 24°`) appears in the canvas corner—even with panels
  hidden—and tapping it snaps back to 0°; the Zoom button also shows the
  current angle.
- **Quick-pinch fit toggle**: With Zoom unlocked, a quick inward pinch snaps
  the whole page to fit the view at 0°; another quick pinch jumps right back to
  your previous zoom, pan, and rotation without changing panel visibility.
- **Disk-backed multi-page storage**: Inactive pages in multi-page paintings
  are now offloaded to private storage rather than held in memory, and
  per-stroke recovery saves only the active page—keeping large, high-resolution
  multi-page books fast and responsive from 1 page up to 100 pages.

## 0.5

- **Cleaner Lasso trash icon**: The delete trashcan beside the Lasso rotate
  handle is now drawn as a crisp standalone trashcan without an enclosing
  circle.
- **Diagonal corner swipe for panels**: Swipe diagonally up toward the
  upper-left corner (upper-right when the toolbar is on the right) with one
  finger to hide both the tool and color panels at once; swipe diagonally down
  from that corner to bring them both back.
- **Swipe to turn pages**: Make a long one-finger horizontal swipe across the
  canvas to turn pages like a book—start near the far right and swipe left for
  the next page, or start near the far left and swipe right for the previous
  page.
- **Page number in the side panel**: The current page (`Pg X`) is now shown
  at the bottom of the side toolbar and hides along with it.
- **Hold-to-view tooltips**: Press and hold any button, tool, slider, menu
  item, or dialog control for one second to see a concise description of what
  it does without activating it. After you lift your pen or finger, the tooltip
  stays visible for 5 seconds (adjustable from 1 to 15 seconds in **Settings →
  Tooltip display**).
- **Adjustable shapes & Lasso improvements**: Shapes now mirror the Lasso
  controls (drag anywhere inside to move, corner dots to resize, curved-arrow
  rotate handle). If the rotate handle would go off-screen, it flips to the
  opposite side of the shape or selection. The Lasso now also includes a
  trashcan icon beside the rotate handle—tap it to delete everything inside
  the loop as one undoable step.
- **Paper and canvas textures**: Open **Layers → Paper** on a blank page to
  choose **Cold-Press Paper**, **Rough Watercolor**, **Canvas Weave**, or
  **Laid Paper** (with adjustable Strength and Scale) and try it live in the
  interactive sample box before drawing. Every drawing tool interacts with the
  surface tooth—light pressure skims the peaks and firmer pressure fills the
  valleys—while blank paper stays crisp white. Each page remembers its own
  texture once drawing begins, and you can also set a default texture for new
  drawings inside the dialog.
- Renamed the app to **Monopainter** and added the version and build number in
  **Settings**.
- New **Lasso** tool: draw a loop around part of the current layer to pick it
  up, then drag inside it to move it, drag a corner dot to resize it, or drag
  the round knob to turn it. The knob turns with the piece, so it stays under
  your pen, and sits just inside it when there's no room on screen. It keeps its proportions, and turns settle on
  quarter turns so a sideways piece stays crisp. Tap outside it, or pick any
  other tool, to put it down; Undo puts it back where it was.
- **Import image…** in the menu brings a PNG or JPEG onto the page, on the
  current layer or a new one (it remembers which you picked last), fitted to the page or at its own size, and turned
  a quarter at a time with **Turn left** and **Turn right**, with a preview of
  how it will sit on the page. You choose
  it in MonoPaint's own browser, with previews, which turns with the app and
  opens in the folder you last imported from (Download at first). On a page
  set to **Expand canvas**, importing first expands the page to the whole
  screen, as hiding the bars would, so a fitted picture fills the screen. It arrives
  picked up like a Lasso piece, so you can move, resize and turn it before you
  tap outside it. Import a reference photo, erase patches of it, and paint them
  back in to practice textures like hair or wood grain. A PNG you exported from
  MonoPaint comes back with the same grays.
- The **Open painting** and **Save painting as…** browsers use the same larger
  bold text as the other panels (and the Large text setting).
- A menu or panel you open with your finger closes when you tap outside it with
  your finger, so you don't have to find the pen. One you open with the pen
  still ignores your resting hand and closes only for the pen.
- The **wet brush pen** has a **Hold ink between strokes** setting, on at
  first. Turn it off for the first wet brush pen: it lays only clear water and
  holds no ink, lifting the paint it touches and letting it thin out through
  the wet area, so it looks really watery. Choosing a color with it goes back
  to your brush.
- The wet brush pen now sizes like a real one: press harder for a bigger
  footprint, and tilt only points which way it spreads from the tip. It gives
  out the same water however hard you press, set by **Strength**, which now
  starts at 60%. Full strength evens out everything under the stroke; lower
  keeps darks where they were. The dry brush pen works as before.
- With **opaque** paint chosen in the top bar, the wet brush pen paints like
  gouache: each stroke covers half of what's under it with its color, so white
  pushes dark back while the paint stays wet and blends at the edges. Go over a
  spot again to cover more. The pen's **Coverage** setting, 50% at first, sets
  how much each stroke covers. With Hold ink on, the brush starts every stroke
  dipped in the selected color again and the color bar's marker stays on it.
- If the tablet's display refuses a fast update, for example as you unplug it,
  MonoPaint reconnects a second later instead of drawing slowly until you
  reopen it. It switches to standard drawing only if the display keeps failing.
- The rippling watercolor droplet and the color bar's marker reuse one display
  connection instead of opening a new one for every frame.

## 0.98.3

- With the **wet brush pen**, the Eraser color now erases with the pen's
  footprint, like other tools. To clean the brush, tap white.

## 0.98.2

- In landscape, the dots for the Eraser color, the Eyedropper and Masking fluid
  sit beside their icons, on the same side as the color bar's marker, so
  picking one looks like the color marker moved onto it.
- Turning the tablet to landscape for the first time no longer shrinks the
  painting: an expanded page still opens at 100%.
- The blow dryer shakes and blows air as it dries the paint, with no box
  around it.

## 0.98.1

- Supernote firmware 3.30.45 is now tested on both the Manta and the Nomad, so
  MonoPaint no longer says it's untested at startup, and Settings shows it as
  tested.
- In landscape, the Masking fluid button shows its dot again while it's
  selected.

## 0.98

- **Watercolor mode** is now the droplet in the color bar, for every tool
  instead of an option on each brush. The droplet is solid while it's on and
  dashed while it's off. With transparent paint, brushes paint
  watercolor as before, and shapes and flat fills now lay their whole area as a
  watercolor wash that blends and runs downhill too. Pencils, the airbrush and
  gradient fills paint as usual. The wetness slider beside the droplet now
  wets the canvas all by itself: slide it up for a wet canvas, or all the way
  down to dry it. Turn Watercolor mode on again with the droplet if your brushes
  had it on.
- On a wet canvas, watercolor glazes over the paint beneath it: most of that
  paint stays put and shows through, and some comes loose to bleed and run with
  the new wash, more the higher the wetness slider.
- Tap a color with the **wet brush pen** to dip it in that ink, instead of
  switching back to your brush; the Eyedropper dips it too. It gives the ink
  out as you paint and picks up what it passes over, and each time you lift it
  the color bar's marker slides to the ink it has left; tap a color to dip it
  again. The Eraser color still cleans it, and the marker slides to white.

- While wet paint is still moving, the **Watercolor mode** droplet's outline
  ripples: quickly while lots of paint is blending or running, slower and
  slower as it settles, until the droplet comes to rest. It waits while you draw. The dry brush pen's water settling
  for a moment after you lift it doesn't count.
- The brush in **Watercolor mode** paints a flat glaze while the pen is down,
  and the paint blends and runs only once you lift it, so a stroke goes where
  you put it. Rubbing no longer lifts dried paint under its wash; use the wet
  brush pen for that.
- **Masking fluid**, in the color bar beside the Watercolor mode droplet.
  Tap it and paint with any brush, pencil, fill or shape to lay masking fluid;
  it shows as bold diagonal hatching and isn't part of your painting. Then paint
  right over it: opaque paint, transparent glazes, erasing, and wet paint
  seeping across the canvas all stop at its edge, on every layer. Thin fluid,
  like the faded edge of a soft brush, lets some paint through. Turn on the
  Eraser color while Masking fluid is selected to rub fluid off with your tool.
  To peel it all off, hold the Masking fluid button until a Peel button pops
  out below it, then slide the pen onto Peel and lift (or lift, then tap Peel).
  Peeling can be undone, and Clear page peels the fluid too. Pick any shade
  to go back to painting.

- The Wet canvas water drop is a little taller and skinnier, and the drop and
  Masking fluid buttons take only the room they need, so the shade strip is
  wider.

- Supernote firmware 3.30.45 works with MonoPaint. On the Manta, the marker
  under the color bar follows the pen again instead of trailing behind it like
  a snake, and buttons are now drawn in black and white dots, as on the Nomad,
  so their press feedback is fast too. On the Nomad, closing the Layers panel
  or the Pages box no longer leaves a black box over the painting. Older
  firmware behaves as before.

- Small watercolor splotches keep running a little longer. They still take on
  most of their watercolor look right away, but then slow down instead of
  stopping, creeping for about two seconds, so you have time to tilt the
  tablet and let them run where you want. Bigger washes run at full speed as
  before. Going back over a wash with the watercolor brush glazes over it once it
  has slowed, instead of lifting it: starting the new stroke stops the older
  water, so it can't bleed into the new wash through gaps you missed. Paint you
  just laid is still wet enough to bleed into.

- Big watercolor washes run much faster. Every frame of wet paint now shares
  more of its work across the tablet's cores, so a wash covering the whole page
  moves about twice as fast and looks exactly the same as before. A wash that
  big (about a fifth of the page or more) also takes bigger steps: it dries and
  runs downhill in half as many frames, with a little less fine bleeding. A
  page full of watercolor you tilt now runs and settles in about 20 seconds
  instead of a minute and a half on the Nomad.

- On the Manta, the page button at the top right drops down a column of quick
  page action icons: add a page, **duplicate the page** (a copy goes right after
  it and becomes the current page: on page 5 of 8, the copy becomes page 6 of
  9), **delete the page**, **clear the page** and **clear the current layer**.
  Deleting a page asks first; clearing can be undone. On the Nomad, the Pages
  box shows them too: the page arrows and add page on top, the rest below.
  These replace the Clear button.

- The flat brush keeps up with the pen in transparent watercolor paint, as fast
  as the round and filbert brushes, and lays its watercolor the same as before.

- Tap the canvas with two fingers to undo, or with three fingers to redo, like
  Procreate. Each tap acts as soon as your fingers lift, so tap again to undo
  more. A pinch or pan never counts as a tap. The two-finger double tap that hid
  both bars is gone; swipe the bars away instead, or use Menu → Fullscreen.

- Paintings save themselves. Once a painting has a name, MonoPaint keeps its
  file up to date as you work: within a minute of drawing, whenever you leave
  the app, and before you open or start another painting, so switching
  paintings no longer asks "Save changes?". The **Save painting** button is
  gone. A **New painting** is kept inside the app until you give it a name with
  **Save painting as…**, and starting or opening another painting first asks
  whether to name it. On a named painting, Save painting as… makes a copy under
  a new name.

- Transparent paint keeps up with the pen: a transparent brush now lays its
  paint as fast as an opaque one, so big strokes no longer lag behind.
- The **Blow dryer** is back, inside the Watercolor mode droplet, so it stays
  at hand even with the toolbar hidden. While the droplet ripples, tap it to
  dry all wet paint at once: watercolor, wet canvas paint and wet brush pen ink
  stop running and stay as they are. It turns into a blow dryer that
  blows a little air for a moment, then the droplet comes back. Watercolor mode and
  the wetness slider stay as they were, and the tool you were using stays
  selected.
- Watercolor keeps up with the pen too: a big watercolor stroke shows right
  away as its color glazed over the page, then turns into watercolor (lifting,
  soaking and flowing) a moment later, catching up as soon as the tablet has
  time, mostly once you lift the pen. The finished painting is the same as
  before.

- The **Wet brush pen** is back, as a choice on the Brush pen: open the Brush
  pen's settings and pick Dry or Wet, and the toolbar button keeps your
  choice (Dry at first). The wet one's water stays wet and lets ink run
  through it like ink in water, faster where the water is fresher, and it
  runs smoothly instead of in square chunks when you move fast.
- Wet brush pen ink settles much faster: a big stroke now looks finished a
  few seconds after you lift the pen instead of around 20, and the ink keeps
  running while you're still drawing. Wet paint uses all of the tablet's
  processor cores.
- The Wet brush pen now holds ink between strokes. A clean brush soaks up ink
  it rubs over, lightening that spot a little, since dried paint holds more
  ink than shows: touch a black line and the brush fills with gray while the
  line stays dark. It soaks up less as it fills, until it
  only smears. Put it down somewhere else and the ink it collected comes out
  over lighter paint. With the Wet brush pen selected, the eraser in the color
  bar cleans the brush; its dot shows for a moment when you tap it.
- The **Wet canvas uses gravity** setting is now **Watercolor uses gravity**,
  and it's on by default.
- With **Watercolor uses gravity** on, Wet brush pen ink now runs downhill
  through its water and pools at the low edge of the wet area. Tilt the
  tablet a little for a soft gradient, more to pool it hard.
- New brush option, **Watercolor mode when transparent**: with transparent
  paint the brush paints like the Wet brush pen, on a dry or wet canvas. It lifts the
  paint it touches, soaks up ink and carries it between strokes, and its ink
  runs and pools with gravity. The selected color is the lightest shade the
  brush lays; it never runs out of it, and darker colors soak up less. White
  makes it work just like the Wet brush pen. Tap a color to reset the ink the
  brush has picked up. On a dry canvas, dried paint stays put under a wash:
  each brush dab over it soaks it a little, so a couple of passes over line
  art leave it alone, but keep scrubbing a spot and the brush lifts it. It never
  drains into the wash by itself. Paint that's still wet mixes
  freely. With the option off,
  transparent paint works as before.
- The brush's **Oil paint** option is now **Oil paint mode when opaque**: it
  only applies to opaque paint, so transparent paint never runs out.
- Choosing a color while a brush pen is selected switches back to the brush
  you were using before, built-in or favorite, in that color.

## 0.97

- Layer names show again in the Layers panel on the Nomad.
- On the Nomad, tapping a button in the Layers panel no longer leaves it stuck
  on screen after the panel closes, even through a screen refresh. The whole
  panel now disappears at once.
- Autosave no longer breaks when Supernote Cloud sync is on. The autosave copy
  of the painting you're working on now stays inside MonoPaint instead of in
  `Document/MonoPaint`, where syncing it left hundreds of `_recovery` copies and
  eventually made autosave fail. MonoPaint removes those leftovers from the
  folder the first time it opens. Paintings you save are still kept in
  `Document/MonoPaint`.
- Settings has a new **Screen drawing** choice. **Fast e-ink** is the normal
  mode. **Standard Android** is slower but avoids MonoPaint's direct screen
  updates, for firmware (such as a beta) that shows black boxes or other screen
  glitches. Settings also shows your firmware build and whether MonoPaint has
  been tested on it, and MonoPaint tells you once when it starts on firmware
  it hasn't been tested on.
- The Settings window is wider, and choices with long names (such as
  "Standard Android") are no longer cut off.
- Exporting one page of a painting with several pages now names the file for
  its page, such as `statues004.png`, instead of `statues.png`.
- Export PNG has a **Dithered, as on screen** option. It saves the same black
  and white dots MonoPaint shows on the tablet instead of smooth grays. Dots
  only look right at one size, so you also pick the size: the page's own, as
  large as fits a Manta or Nomad screen (for example, exporting a Manta
  painting as the Nomad would show it), or a custom width or height that keeps
  the page's proportions. The app remembers these choices for later exports.
- A page you expanded to fill the screen now opens at 100%, where you painted
  it, instead of shrunk (to about 91%) to fit beside the toolbars.
- MonoPaint no longer keeps the tablet awake. The screen now sleeps and locks
  after the tablet's normal idle time, so leaving MonoPaint open won't drain
  the battery.

## 0.96

- The color selector is faster on the Nomad: only the small marker below the
  shade strip moves, leaving the strip's dots untouched.
- Rapid color taps leave fewer stray marker copies on the Nomad. The marker
  follows each tap immediately, with a cleanup a quarter-second after you pause
  instead of extra refreshes after every tap.
- Paintings are now kept in `Document/MonoPaint`, where the Files app shows them
  and they survive uninstalling or reinstalling MonoPaint. Each launch asks for
  file access until you allow it, saying how many paintings are still stored
  inside the app; then they and the painting you're working on move there
  automatically. After a reinstall, paintings already in that folder open again.
  On tablets other than Supernotes, paintings go to the standard
  `Documents/MonoPaint` instead.
- Export PNG now saves to `EXPORT/MonoPaint` on a Supernote, where the Files
  app shows it, once MonoPaint has file access. Other tablets still use
  `Pictures/MonoPaint`, and a folder chosen with Change folder… still wins.
- The menu no longer has a Canvas size item. Each page still offers Keep
  canvas size or Expand canvas the first time its bars are hidden.
- Paintings are now `.mpaint` files. Existing `.tsm` paintings are renamed
  automatically the first time this version starts.
- New painting and Open painting now ask whether to save unsaved changes first:
  Save, Don't save, or Cancel. If nothing changed since your last save, they go
  straight ahead.
- On the Nomad, shape previews and the gradient direction line now follow the
  pen without leaving a trail of copies or catching up after you stop.
- The app now calls your artwork paintings: New painting, Open painting, Save
  painting as…, and so on.

## 0.95

- MonoPaint now supports drawing on the Supernote Nomad, with a compact Pages
  menu that leaves more room for the color bar.
- Hide the bars for more drawing room. Swipe one finger from the canvas off a
  bar's edge of the screen to hide or show just that bar, starting from any
  layout. The artwork stays in place. Swipes that stop inside the canvas do
  nothing, and Supernote's own gestures still work. On the Manta, upward swipes
  now work reliably even though its touch screen loses the finger just before
  the top edge.
- A two-finger double tap hides both bars when both are showing, or brings both
  back when neither is showing. With one bar showing, it undoes the last bar
  change. The three-finger gesture is gone, and Fullscreen in the menu offers
  all four bar layouts.
- The first time you hide the bars on a page, illustrated buttons let you keep
  the canvas size or expand it with blank margins that fill the screen, without
  stretching the artwork. Each page has its own choice; revisit it in Canvas
  size. Expansion can be undone, and showing the bars again never crops a page.
  Existing drawings still open normally.
- Quickly double-tap the Zoom tool to return to 100%, with the artwork back
  where the page began; an expanded page reaches under the bars. A single tap
  still locks or unlocks zoom and pan, and a double tap keeps your lock setting.
- Export PNG has a **Change folder…** button. It opens at Supernote's EXPORT
  folder, which the tablet's file manager shows (Pictures/MonoPaint doesn't).
  The app remembers the folder you choose for later exports.
- Nomad fixes: tilt-sensitive brushes like Flat follow the pen's tilt; color
  bar markers follow the pen smoothly without leaving a trail and stay on the
  chosen shade after a screen refresh; the wetness slider, swatches, buttons
  and page controls use fast pressed feedback with softer-edged icons.
- Page-navigation buttons clear before the page changes, avoiding repeated
  flashes while the page counter and arrows update.

## 0.91

See the [0.91 release notes](https://github.com/mpdairy/monopaint/releases/tag/v0.91).

## 0.9

See the [0.9 release notes](https://github.com/mpdairy/monopaint/releases/tag/v0.9).
