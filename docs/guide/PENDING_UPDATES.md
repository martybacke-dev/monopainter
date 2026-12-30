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

- **New pattern & decorative brushes under Airbrush, Stipple & Texture** (`2026-12-30`):
  - **Doodle Dots**: Trail of dots along the stroke with **Dot shape** (`Organic`, `Round`, `Square`, `Diamond`, `Star`), **Size**, **Spacing**, **Irregularity**, and **Flow**.
  - **Cut Out**: Smooth curved dashed and dotted lines along the stroke with **Dash style** (`Medium Dash`, `Short Dash`, `Long Dash`, `Dash Dot`, `Dash Dot Dot`, `Dotted`), **Width**, **Spacing**, and **Flow**.
  - **Ribbon**: Two-sided 3D folded ribbon whose front and lighter edged back flip automatically when stroke direction reverses, with **Ribbon style** (`Two-Tone`, `Light Back`, `Outline Back`, `Shaded`), pressure-sensitive **Min/Max width**, **Follow pen tilt**, **Nib angle**, and **Flow**.
  - **Grid**: Canvas-anchored procedural grid texture painted with soft pressure-sensitive buildup, with 6 **Grid geometry** options (`Square`, `Isometric`, `Hex`, `Brick`, `Dot Grid`, `Cross Grid`), **Min/Max brush size**, **Cell size**, **Line thickness**, **Grid angle** (`0–180°`), **Softness**, and **Flow**.
  - **Tube**: 3D shaded or wireframe extruded tube that coils over itself as you stroke, with 6 **Tube shape** cross-sections (`Circle`, `Ellipse`, `Square`, `Diamond`, `Hexagon`, `Star`), 5 **Tube style** finishes (`Smooth`, `Glossy`, `Metallic`, `Outline`, `Wireframe`), pressure-sensitive **Min/Max diameter**, **Light angle** (`0–360°`), and **Flow**.
  - Update the Brush Catalog / Airbrush, Stipple & Texture brush list (now 12 brushes; 55 built-in brushes total) and Index entries.
