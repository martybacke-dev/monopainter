#import "template.typ": *

#show: guide_doc.with(title: "Monopainter User's Guide", version: "0.8")

// ============================================================================
// COVER PAGE
// ============================================================================
#page(margin: (top: 16mm, bottom: 14mm, left: 13mm, right: 13mm), header: none, footer: none)[
  #v(4pt)
  #grid(
    columns: (auto, 1fr),
    column-gutter: 10pt,
    align: horizon,
    block(
      width: 34pt,
      height: 34pt,
      radius: 7pt,
      fill: ink,
      align(center + horizon, box(fill: white, radius: 4pt, inset: 4pt, image("icons/ic_brush.svg", width: 20pt, height: 20pt))),
    ),
    [
      #text(size: 8.5pt, weight: "bold", tracking: 1.5pt, fill: muted)[SUPERNOTE STUDIO MANUAL]
      #v(-3pt)
      #text(size: 9pt, fill: charcoal)[Edition 0.8 · Manta & Nomad]
    ],
  )

  #v(14pt)
  #line(length: 100%, stroke: 2pt + ink)
  #v(10pt)

  #text(size: 28pt, weight: "bold", fill: ink, tracking: -0.5pt)[Monopainter]
  #v(-6pt)
  #text(size: 16pt, weight: "regular", fill: charcoal)[Complete User's Guide]

  #v(8pt)
  #text(size: 10pt, fill: muted)[
    Monochrome sketching, calibrated 65-shade e-ink painting, gravity-driven watercolor,
    oil media, and multi-layer sketchbooks for Supernote Manta and Nomad.
  ]

  #v(14pt)

  // Clean architectural preview showcase on cover
  #block(
    width: 100%,
    stroke: 1pt + ink,
    radius: 4pt,
    inset: 8pt,
    fill: tint,
  )[
    #grid(
      columns: (1fr, 1fr),
      column-gutter: 8pt,
      row-gutter: 7pt,
      [
        #text(size: 8.5pt, weight: "bold", fill: ink)[#ic("brush", size: 11pt) 59 Artist Brushes & Note Pens] \
        #text(size: 7.8pt, fill: charcoal)[Inking pens, 4H–8B tilt pencils, Micron fineliners, bristles, pattern & texture brushes, and Note pens.]
      ],
      [
        #text(size: 8.5pt, weight: "bold", fill: ink)[#ic("watercolor", size: 11pt) Live Watercolor & Oil Media] \
        #text(size: 7.8pt, fill: charcoal)[Gravity-driven wet pigment flow, instant hair-dryer freeze, oil load depletion, and palette rubbing.]
      ],
      [
        #text(size: 8.5pt, weight: "bold", fill: ink)[#ic("shapes", size: 11pt) Shapes, Custom Stamps & Text] \
        #text(size: 7.8pt, fill: charcoal)[36 vector shapes, custom lasso/PNG/GIF/SVG/`.snstk` shapes, 6 guide grids, and rich curved/lasso-wrapped typography.]
      ],
      [
        #text(size: 8.5pt, weight: "bold", fill: ink)[#ic("layers", size: 11pt) 8 Layers, Masks & Timelapse] \
        #text(size: 7.8pt, fill: charcoal)[Non-destructive layer stacks, peelable masking fluid, 4 paper grains, and MP4 timelapse export.]
      ],
    )
  ]

  #v(14pt)

  // Quick Jump Links right from Cover
  #block(
    width: 100%,
    stroke: (top: 0.8pt + rule_gray, bottom: 0.8pt + rule_gray),
    inset: (y: 7pt),
  )[
    #set text(size: 8.6pt)
    #align(center)[
      #text(weight: "bold", fill: ink)[Quick Jump:] #h(6pt)
      #link(<toc-page>)[#underline[Contents]] #h(6pt)·#h(6pt)
      #link(<part-intro>)[#underline[Introduction]] #h(6pt)·#h(6pt)
      #link(<part-beginner>)[#underline[Beginner's Guide]] #h(6pt)·#h(6pt)
      #link(<part-advanced>)[#underline[Full Guide]] #h(6pt)·#h(6pt)
      #link(<part-faq>)[#underline[FAQ]] #h(6pt)·#h(6pt)
      #link(<index-page>)[#underline[Index]]
    ]
  ]

  #v(1fr)
  #line(length: 100%, stroke: 0.8pt + ink)
  #v(4pt)
  #grid(
    columns: (1fr, auto),
    text(size: 8pt, fill: muted)[Formatted natively at 3:4 (300 PPI) for crisp grayscale reading on Supernote Nomad (7.8") and Manta (10.7").],
    text(size: 8.5pt, weight: "bold", fill: ink)[Version 0.8],
  )
]

// ============================================================================
// TABLE OF CONTENTS
// ============================================================================
#pagebreak()
#heading(level: 1, outlined: false)[Table of Contents] <toc-page>
#v(-4pt)
#line(length: 100%, stroke: 1.2pt + ink)
#v(4pt)
#text(size: 8.4pt, fill: muted)[Tap any heading or page number to jump directly to that section. Use the footer links on any page to return to Contents or the Index.]
#v(4pt)
#outline(title: none, depth: 2, indent: 1.2em)

// ============================================================================
// PART I — INTRODUCTION
// ============================================================================
#part_opener(
  "Part I",
  "Introduction",
  "Why Monopainter exists, what sets it apart on Supernote e-ink, and how Manta and Nomad compare.",
) <part-intro>

== What Makes Monopainter Different <sec-why>
#idx("Direct e-ink engine") #idx("Grayscale (65 shades)") #idx("Dot dithering") #idx("Low-latency drawing")

Most drawing applications on e-ink tablets fall into one of two camps: lightweight note-taking tools with a handful of basic pens, or general Android painting apps built for backlit LCD screens that feel sluggish and washed out on electronic paper. *Monopainter* was engineered from the ground up specifically for monochrome Supernote e-ink hardware.

=== Built-In High-Speed E-Ink Graphics Routines
Instead of waiting on Android's general-purpose screen compositor for every pen sample, Monopainter drives the Supernote display through specialized, low-latency native graphics routines. Pen strokes, shape drags, brush-size adjustments, and toolbar feedback update only the exact screen patch that changed—eliminating the sluggish cursor lag and jarring full-screen flashes common in standard Android apps. Even rapid cross-hatching, sweeping calligraphy, and zoomed-in detailing feel immediate and natural under the ceramic or felt stylus nib.

=== Calibrated 65-Shade Monochrome Fidelity
E-ink panels display a limited number of physical gray steps, and naive gray rendering often leaves dark leading artifacts at the tip of a moving pen. Monopainter stores every stroke internally as smooth, full-precision grayscale tones, then maps visible regions onto the panel through an 8×8 coordinate-anchored dot pattern calibrated specifically for Supernote Carta screens. The result is *65 clean, evenly spaced shades*—from velvety black to pure paper white—that look crisp on screen while still exporting as silky smooth grayscale PNGs or PDFs for sharing and printing.

=== Real-World Traditional Media Physics
Monopainter brings physical studio techniques rarely seen on any e-ink device:
- *Gravity-driven Wet Watercolor*: Transparent washes glaze instantly while the pen is down, then lift, bleed, and flow downhill toward whichever edge of the tablet you tilt—until you tap the rippling droplet to freeze them dry with a virtual hair dryer.
- *Oil Paint Load & Palette Rubbing*: Opaque brushes can carry a realistic charge of paint that thins and transitions into smudging along the stroke until you rub the stylus across the color bar or a palette swatch to reload.
- *Tactile Paper Tooth & Peelable Masking Fluid*: Four procedural paper surfaces respond physically to stylus pressure, while a page-wide masking fluid stencil shields any combination of layers and peels cleanly off in one tap.
- *Studio Precision*: Up to 8 non-destructive layers, 45+ curated artist brushes alongside Supernote Note-style pens, a 36-shape vector tool with 7 line styles, and multi-page `.mpaint` sketchbooks.

#callout("No Root or System Modifications Required")[
  Monopainter's fast e-ink graphics run cleanly under ordinary app permissions. If a future Supernote firmware update ever changes display behavior, you can switch instantly to *Standard Android* screen drawing in *Menu → Settings* without losing access to any drawing feature or file.
]

== Supernote Manta & Nomad Hardware <sec-devices>
#idx("Supernote Manta") #idx("Supernote Nomad") #idx("Nomad Simulation Mode")

Monopainter automatically detects whether it is running on a *Supernote Manta (10.7")* or a *Supernote Nomad (7.8")*—and also works cleanly on other arm64 Android tablets in standard Android mode. Because both Supernote panels share an exact 3:4 aspect ratio at 300 PPI, artwork created on one tablet opens cleanly on the other.

#ui_figure(
  "diagrams/manta_vs_nomad.svg",
  "Scaled comparison of Supernote Manta (10.7\") and Nomad (7.8\") layouts. Both share a 3:4 aspect ratio at 300 PPI.",
  width: 100%,
)

#spec_table(
  (1.2fr, 1.4fr, 1.4fr),
  ("Specification", "Supernote Manta (10.7\")", "Supernote Nomad (7.8\")"),
  [*Panel Resolution*], [1920 × 2560 px (300 PPI)], [1404 × 1872 px (300 PPI)],
  [*Default Brush Slots*], [6 slots (adjustable 2–8)], [4 slots (adjustable 2–8)],
  [*Page Controls*], [Expanded `< 1/N >` + Page menu], [Compact `Pages` drawer button],
  [*Stylus Tilt*], [Full pressure & tilt sensing], [Full pressure & tilt sensing],
  [*Special Layout Mode*], [Includes *Nomad Simulation Mode*], [Compact controls & tighter edge swipes],
)

== Files, Autosave & Supernote Cloud Safety <sec-storage>
#idx("Autosave") #idx("Recovery save") #idx("Supernote Cloud") #idx("Mpaint files (.mpaint)") #idx("Document folder")

Monopainter uses a single-file sketchbook format (`*.mpaint`) that bundles every page, layer, masking fluid stencil, and paper texture together.
- *Where paintings live*: Once you grant storage access on launch, named paintings save in `Document/Monopainter/` on Supernote (so they appear directly inside Supernote's *Files* app and survive app reinstalls). On non-Supernote Android tablets they live in `Documents/Monopainter/`.
- *Where exports live*: Exported PNG, PDF, and ZIP files save to `EXPORT/Monopainter/` on Supernote (or `Pictures/Monopainter/` on other tablets), or any custom folder you choose.
- *Automatic saving & Cloud-safe recovery*: There is no manual Save button to forget. Unnamed drafts live safely in private app storage until you name them via *Save painting as…*. Named files automatically save within 60 seconds of drawing, whenever you leave Monopainter, and before opening or starting another painting. Working recovery snapshots stay in private storage so *Supernote Cloud sync* never creates duplicate conflict files while you sketch.

== How to Install & Update Monopainter <sec-install>
#idx("Installing Monopainter") #idx("Updating Monopainter") #idx("Sideloading") #idx("ADB (Android Debug Bridge)") #idx("Mac installation") #idx("Windows installation")

Because Supernote's built-in *Files* app only opens documents and images, you cannot tap an `.apk` file inside *Files* to install it. Instead, you install Monopainter from a Windows PC or Mac over USB (called *sideloading*).

#callout("Safe & Reversible — No Rooting Required")[
  Sideloading uses Supernote's built-in *Sideloading* switch to install a standard Android app package (`Monopainter.apk`). It *does not* root your tablet, *does not* modify Supernote's system software, and *does not* risk your notes. You can uninstall Monopainter anytime from *Settings → Apps*, and named paintings in `Document/Monopainter/` remain untouched.
]

=== Before You Begin (Required for Every Method)
+ *Enable Sideloading on your Supernote (one-time)*: Swipe down from the top bar, tap *Settings → Security & Privacy*, and toggle *Sideloading* *ON*.
+ *Download the APK on your computer*: Download the latest `Monopainter.apk` from GitHub Releases (not the source code ZIP).
+ *Connect via USB-C*: Plug your Supernote into your computer using a USB-C *data* cable (the cable included with your Supernote works best; charge-only cables will not connect). Unlock the tablet screen.

=== Method 1: Less Technical Options (No Command Line)
If you prefer not to type terminal commands, choose either beginner-friendly approach:
- *Option A — Graphical Sideloader App (Easiest for Windows & Mac)*: Download a free, open-source desktop tool such as *Android Sideloader* (by `ryan-andrew` on GitHub, available for Windows, macOS, and Linux). With your Supernote plugged in and *Sideloading* enabled, open *Android Sideloader*, click *Choose APK file*, select `Monopainter.apk`, and click *Install APK*. Once it reports success, unplug and launch *Monopainter* from the App Drawer.
- *Option B — One-Time File Manager Bootstrap (Future Installs On-Device)*: If you want to drag-and-drop future `.apk` files over USB (or *Browse & Access*) and install them directly on the tablet, first sideload a third-party Android file manager (such as *Cx File Explorer*, *Total Commander*, or *MiXplorer*) once using Option A or Method 2 below. Thereafter, copy any `.apk` into `Download/` or `Document/`, open your *third-party file manager* (not Supernote's built-in *Files* app), tap the `.apk`, and tap *Install*.

=== Method 2: Installing with ADB (Complete Beginner's Guide)
*What is ADB?* *Android Debug Bridge* (`adb`) is Google's free, official utility that lets a computer talk to an Android device (including Supernote) over USB and install apps cleanly in one command. No programming experience is needed—just follow these four steps.

*Step 1 — Download Google's Platform Tools (Windows & Mac)*
+ On your computer, open a web browser and visit `developer.android.com/tools/releases/platform-tools`.
+ Click *Download SDK Platform-Tools for Windows* or *Download SDK Platform-Tools for Mac*, accept the terms, and save the ZIP file.
+ *Unzip* the downloaded file (on Windows: right-click → *Extract All…*; on Mac: double-click the ZIP). This creates a folder named `platform-tools`.
+ Copy your downloaded `Monopainter.apk` *into that `platform-tools` folder*. Keeping the APK in the same folder avoids typing long file paths.

*Step 2 — Open a Terminal in the `platform-tools` Folder*
- *Windows*: Open the `platform-tools` folder in *File Explorer* (you should see `adb.exe` and `Monopainter.apk` inside). Click the address bar at the top of the window, type `powershell`, and press *Enter*. A terminal window opens already inside that folder.
- *Mac*: Press *Cmd + Space*, type `Terminal`, and press *Enter*. In Terminal, type `cd ` (including a space after `cd`), drag the `platform-tools` folder from *Finder* into the Terminal window, and press *Enter*.

*Step 3 — Verify Your Supernote Connection* \
With your Supernote plugged in, unlocked, and *Sideloading* ON, type the command for your computer and press *Enter*:

#block(fill: tint, stroke: 0.6pt + rule_gray, radius: 3pt, inset: 6pt, width: 100%, above: 4pt, below: 5pt)[
  #set text(size: 8.2pt)
  *Windows (PowerShell):* `.\adb.exe devices` \
  *Mac (Terminal):* `./adb devices`
]

- Watch your Supernote screen: if an *"Allow USB debugging?"* prompt appears, check *Always allow from this computer* and tap *Allow*.
- Terminal should display a device ID followed by `device` (for example, `SN100B...   device`).
- *Troubleshooting*: If it says `unauthorized`, unlock your Supernote, accept the prompt, and run the command again. If nothing is listed below *List of devices attached*, double-check that *Sideloading* is ON and try another USB-C data cable or USB port.

*Step 4 — Install Monopainter* \
Now type the install command and press *Enter*:

#block(fill: tint, stroke: 0.6pt + rule_gray, radius: 3pt, inset: 6pt, width: 100%, above: 4pt, below: 5pt)[
  #set text(size: 8.2pt)
  *Windows (PowerShell):* `.\adb.exe install -r Monopainter.apk` \
  *Mac (Terminal):* `./adb install -r Monopainter.apk`
]

Wait a few seconds until Terminal prints `Success`. Unplug your Supernote, open *Monopainter* from the App Drawer, and tap *Allow* when asked for storage permission so your paintings save in `Document/Monopainter/`.

#pagebreak()
=== How to Install Updates to Monopainter
When a newer version of Monopainter is released, finish your current stroke (or close Monopainter), download the new `Monopainter.apk`, and install it *directly over* your existing installation:
- *Using ADB*: Copy the new `Monopainter.apk` into your `platform-tools` folder (replacing the old file), connect your Supernote via USB, and run the same command with `-r` (*replace while keeping data*):

#block(fill: tint, stroke: 0.6pt + rule_gray, radius: 3pt, inset: 6pt, width: 100%, above: 3pt, below: 5pt)[
  #set text(size: 8.2pt)
  *Windows (PowerShell):* `.\adb.exe install -r Monopainter.apk` \
  *Mac (Terminal):* `./adb install -r Monopainter.apk`
]

- *Using Android Sideloader*: Connect via USB, choose the new `Monopainter.apk`, and click *Install APK*—it updates in place automatically.
- *Using a Third-Party File Manager*: Copy the new `Monopainter.apk` onto your Supernote, tap it inside your third-party file manager, and tap *Update* / *Install*.

#note_box("Do Not Uninstall Before Updating")[
  Always update *in place*—never uninstall Monopainter first. Updating in place keeps all named paintings, unnamed drafts, custom brushes, saved palettes, and settings intact. Uninstalling deletes any unnamed drafts still in app-private storage as well as your custom brushes and preferences.
]

// ============================================================================
// PART II — BEGINNER'S GUIDE
// ============================================================================
#part_opener(
  "Part II",
  "Beginner's Guide",
  "Get comfortable in five minutes: tour the interface, draw your first layered sketch, and learn the core gestures.",
) <part-beginner>

== Tour of the Workspace <sec-workspace>
#idx("Workspace tour") #idx("Toolbar") #idx("Color bar") #idx("Header bar")

Every control in Monopainter is organized into two clean strips along the edges of your paper: the *Header & Color Bar* along the top, and the *Side Toolbar* along the left (or right for left-handed artists). Holding any button for one second displays a helpful on-screen tooltip.

#block(breakable: false, width: 100%, above: 4pt, below: 6pt)[
#figure(
  caption: text(size: 8.2pt, fill: muted, style: "italic")[Annotated Manta workspace showing the 12 primary interface zones.],
  gap: 5pt,
  block(
    stroke: 0.9pt + ink,
    radius: 3pt,
    inset: 2pt,
    fill: white,
    box(width: 56%)[
      #image("screenshots/01_workspace_full.png", width: 100%)
      // Numbered callout pins placed cleanly over key UI zones
      #place(top + left, dx: 2%, dy: 4.5%, pin(1, size: 13pt))
      #place(top + left, dx: 10%, dy: 4.5%, pin(2, size: 13pt))
      #place(top + left, dx: 16%, dy: 4.5%, pin(3, size: 13pt))
      #place(top + left, dx: 24%, dy: 4.5%, pin(4, size: 13pt))
      #place(top + left, dx: 45%, dy: 4.5%, pin(5, size: 13pt))
      #place(top + left, dx: 73%, dy: 4.5%, pin(6, size: 13pt))
      #place(top + left, dx: 89%, dy: 4.5%, pin(7, size: 13pt))
      #place(top + left, dx: 9.5%, dy: 16%, pin(8, size: 13pt))
      #place(top + left, dx: 9.5%, dy: 40%, pin(9, size: 13pt))
      #place(top + left, dx: 9.5%, dy: 56%, pin(10, size: 13pt))
      #place(top + left, dx: 9.5%, dy: 67%, pin(11, size: 13pt))
      #place(top + left, dx: 9.5%, dy: 94%, pin(12, size: 13pt))
    ],
  ),
)
]

#spec_table(
  (auto, 1.1fr, 2.5fr),
  ("#", "Control", "What It Does"),
  [#pin(1, size: 11pt)], [*File Menu* #ic("menu", size: 10pt)], [New, Open, Save as, Import image, Export painting, Record timelapse, About this painting, Fullscreen, Settings, and Open User's Guide.],
  [#pin(2, size: 11pt)], [*Undo / Redo* #ic("undo", size: 10pt)#ic("redo", size: 10pt)], [Step backward or forward (also 2-finger tap / 3-finger tap on canvas).],
  [#pin(3, size: 11pt)], [*Mask & Water* #ic("masking_fluid", size: 10pt)#ic("watercolor", size: 10pt)], [Masking fluid stencil, Watercolor mode droplet, and Canvas Wetness slider.],
  [#pin(4, size: 11pt)], [*Eyedropper* #ic("eyedropper", size: 10pt)], [Sample any visible shade directly from your painting.],
  [#pin(5, size: 11pt)], [*65-Shade Color Bar*], [Tap or drag from black (left) to white (right); rub to reload an oil brush.],
  [#pin(6, size: 11pt)], [*Erase / Paint Modes*], [#ic("eraser", size: 10pt) Erase with active tool, #ic("transparent", size: 10pt) Transparent glaze, and #ic("opaque", size: 10pt) Opaque paint.],
  [#pin(7, size: 11pt)], [*Page Controls*], [Previous/Next page, page thumbnail browser (`1/1`), and Page Actions menu.],
  [#pin(8, size: 11pt)], [*Brush Slots*], [Configurable quick-access brushes. Hover stylus (~0.5 s) to see the brush name; tap active slot for settings; tap `▸` for sub-brushes.],
  [#pin(9, size: 11pt)], [*Utility Tools*], [#ic("fill", size: 10pt) Fill, #ic("shapes", size: 10pt) Shapes (Built-in & Custom), *Text*, #ic("eraser", size: 10pt) Eraser, #ic("soften", size: 10pt) Blending stump, and #ic("lasso", size: 10pt) Lasso.],
  [#pin(10, size: 11pt)], [*Layers, Grid & Zoom*], [#ic("layers", size: 10pt) Up to 8 layers (shows `2 of 4` when multi-layer) + paper texture; #ic("grid", size: 10pt) Guide grids & guided drawing lock; #ic("zoom", size: 10pt) lock/unlock zoom & double-tap for 100%.],
  [#pin(11, size: 11pt)], [*Sidebar Palette*], [#ic("palette", size: 10pt) Edit custom saved shade swatches; tap a swatch to pick or rub to load oil.],
  [#pin(12, size: 11pt)], [*Page Indicator*], [Always-visible page badge (`Pg 1`) anchored at the bottom-left of the toolbar. Tap it to open the *Pages* overview.],
)

== Your First Five Minutes <sec-first-five>
#idx("Getting started") #idx("Stylus pressure") #idx("Stylus tilt")

Follow these six quick steps to experience how Monopainter responds on your Supernote:

+ *Pick a brush*: Tap *Slot 1* on the left toolbar, or tap its right-edge chevron (`▸`) and choose *Browse All Brushes…* to try an *HB Pencil*, *Manga G-Pen*, or *Needle-point Pen*.
+ *Choose a shade*: Tap anywhere along the top *Color Bar*—black on the far left, mid-grays in the middle, white on the far right.
+ *Sketch with pressure & tilt*: Draw lightly for crisp hairlines, press firmer to broaden the stroke, and lean the stylus on its side to shade broadly with Pencils or turn a Flat/Filbert brush edge.
+ *Undo effortlessly*: Tap anywhere on the canvas with *two fingers* to Undo, or *three fingers* to Redo. Flip the stylus to its eraser end (or hold its side button, if equipped) to erase immediately.
+ *Add a shading layer*: Tap #ic("layers", size: 11pt) *Layers*, tap *Add layer*, and drag its *Opacity* slider to 60% so you can build soft shadow tones without risking your linework.
+ *Name your sketchbook*: Tap #ic("menu", size: 11pt) *Menu → Save painting as…*, give it a name, and relax—Monopainter autosaves it continuously from then on.

#ui_figure(
  "diagrams/pen_pressure_tilt.svg",
  "Left: Adjustable Pressure Response curves from Light (linear) to Firm (quartic). Right: Upright tip vs. tilted broad shading.",
  width: 100%,
)

== Essential Gestures at a Glance <sec-beginner-gestures>
#idx("Gestures") #idx("Two-finger tap") #idx("Three-finger tap") #idx("Brush size gesture")

Monopainter separates finger gestures from stylus drawing so your palm never leaves accidental marks while quick multi-finger shortcuts keep you in creative flow.

#ui_figure(
  "diagrams/gestures_multifinger.svg",
  "Multi-finger canvas gestures for Undo, Redo, on-canvas brush sizing/nib rotation, and pinch-zoom navigation.",
  width: 100%,
)

#ui_figure(
  "diagrams/gestures_swipes.svg",
  "One-finger edge swipes, upper-corner fullscreen swipe, and book-style horizontal page-turn swipes.",
  width: 100%,
)

#callout("Tip: Tooltips Are Always One Second Away")[
  Unsure what an icon or slider does? *Press and hold* any button, slider, or checkbox for 1 second to pop up a plain-English explanation. You can adjust how long tooltips stay visible (1–15 seconds) in *Menu → Settings*.
]

// ============================================================================
// PART III — COMPLETE ADVANCED USER'S GUIDE
// ============================================================================
#part_opener(
  "Part III",
  "Full Advanced User's Guide",
  "In-depth mastery of every brush, real-media simulation, utility tool, layer workflow, gesture, export option, and setting.",
) <part-advanced>

// ----------------------------------------------------------------------------
// CHAPTER 1: BRUSH SLOTS & BRUSH CATALOG
// ----------------------------------------------------------------------------
== Chapter 1: Brush Slots & the 59-Brush Catalog <sec-brushes>
#idx("Brush slots") #idx("Brush catalog") #idx("Favorites") #idx("Custom brushes") #idx("Supernote Note pens")

Monopainter replaces cluttered tool strips with configurable *Brush Slots* (default *6* on Manta, *4* on Nomad, customizable from *2 to 8* in *Menu → Settings → Toolbar*). Each slot acts as a dedicated seat for your favorite brushes.

=== Two-Zone Brush Slot Controls
Every brush slot button has two independent tap zones:
- *Main icon zone*: Tap an inactive slot to switch to it. Tap an *already active* slot to open its *Brush Attributes* panel.
- *Edge chevron (`▸` portrait / `▾` landscape)*: Tap the narrow chevron strip along the slot's edge to open its quick-access sub-brush popover without changing tools first.

#side_by_side(
  "screenshots/02_brush_slot_popover.png",
  "Tapping a slot's chevron opens its quick sub-brush list.",
  [
    *Inside the Slot Popover:*
    - Tap any pinned sub-brush to switch that slot immediately.
    - Use each sub-brush's *↑ / ↓* arrows to reorder the brushes *within* that slot, or tap the *↑ / ↓* arrows in the popover header to reorder the slot itself on the toolbar.
    - Tap *+ Add Brush to Slot* to pin additional favorite brushes into this slot's quick list.
    - Tap *Browse All Brushes…* to open the full 8-category *Brush Catalog* and assign any brush to the slot.
    - Editing a brush updates it globally everywhere it is referenced, so your tuned settings stay consistent across slots.
  ],
  img_width: 44%,
)

=== Navigating the Brush Catalog
The *Brush Catalog* organizes 59 built-in artist brushes into eight focused categories plus your own *Custom* category. Every entry shows a real, live-rendered dithered stroke sample so you can judge its taper, grain, and texture at a glance. Tap the star (`☆`/`★`) on any brush to pin it into the *Favorites* section at the top of the catalog.

#ui_figure(
  "screenshots/03_brush_catalog.png",
  "The Brush Catalog displays category filters on the left and calibrated e-ink stroke previews on the right.",
  width: 84%,
)

=== Complete Brush Categories Reference
#idx("Technical Fineliner") #idx("Micron nib sizes") #idx("Technical Pencil") #idx("Cross Hatch") #idx("Bristles") #idx("Dryness")

#spec_table(
  (1.15fr, 2.45fr),
  ("Category", "Included Brushes & Highlights"),
  [*Inking & Pens* (6)], [*Technical Fineliner* (10 discrete Micron nibs `003`–`12`, `0.15–0.70 mm` with toolbar code badge), *Monoline Ink*, *Manga G-Pen*, *Flex Dip Pen*, *Italic Fountain Pen* (fixed nib angle), *Sumi Ink Brush*. Features *Dryness* slider (`0–80%`) for realistic nib skip.],
  [*Pencils & Dry Media* (12)], [9 tilt-shading graphite grades (*4H* through *8B*) with *Tilt Fade* and *Grain*, *Technical Pencil* (9 lead diameters `0.2–2.0 mm` & `H–4B` grades), *Vine Charcoal*, and *Soft Chalk Pastel*.],
  [*Markers & Highlighters* (4)], [*Chisel Marker*, *Round Alcohol Marker*, *Flat Felt Marker*, and *Wide Highlighter*. Transparent glaze by default with felt-fiber *Dryness* texture.],
  [*Paint & Bristle* (5)], [*Flat Bristle*, *Dry Brush* (oil-loaded), *Opaque Gouache*, *Heavy Acrylic* (oil-loaded), and *Sumi-e Dry Bristle*. Supports multi-strand *Bristles* and *Oil paint mode*.],
  [*Watercolor & Washes* (4)], [*Wet Wash*, *Flat Wash*, *Bloom & Bleed*, and *Clear Water Blender*. Auto-engages Watercolor mode for flowing washes and lifting.],
  [*Airbrush, Stipple & Texture* (16)], [*Fine Airbrush*, *Grain Shader*, *Fine Stipple*, *Ink Splatter*, *Coarse Spray*, *Cross Hatch 1*, *Cross Hatch 2*, *Doodle Dots*, *Cut Out*, *Ribbon*, *Grid*, *Tube*, *Dash 45*, *Denimite*, *Tone Shader*, and *Texture* (powered by the 24-texture shared *Texture Library*).],
  [*Supernote Note* (4)], [*Needle-point Pen*, *Ink Pen*, *Calligraphy Pen*, and *Marker*—featuring the familiar Note-style attribute panel with millimeter width presets, `(−)/(+)` live S-curve stepper, and 4 quick shade dots.],
  [*Legacy* (8)], [Original Monopainter classics: *Round Brush*, *Flat Brush*, *Filbert Brush*, *Oil Filbert*, *Dry Brush Pen*, *Wet Brush Pen*, *Graphite Pencil*, and *Soft Airbrush*.],
)

=== Pattern, Structural & Texture Brushes + Texture Library
#idx("Doodle Dots") #idx("Cut Out") #idx("Ribbon brush") #idx("Grid brush") #idx("Tube brush") #idx("Dash 45") #idx("Denimite") #idx("Tone Shader") #idx("Texture brush") #idx("Texture Library")

The *Airbrush, Stipple & Texture* category includes nine specialized creative brushes built for crisp monochrome e-ink illustration:
- *Doodle Dots*: Lays a playful trail of dots along your stroke with 5 *Dot shape* options (*Organic*, *Round*, *Square*, *Diamond*, *Star*), *Size*, *Spacing*, *Irregularity*, and *Flow*.
- *Cut Out*: Draws smooth curved dashed and dotted paths with 6 *Dash style* rhythms (*Medium Dash*, *Short Dash*, *Long Dash*, *Dash Dot*, *Dash Dot Dot*, *Dotted*), *Width*, *Spacing*, and *Flow*.
- *Ribbon*: Paints a folded two-sided 3D ribbon whose dark front and lighter edged back flip automatically when stroke direction reverses, with 4 *Ribbon style* finishes (*Two-Tone*, *Light Back*, *Outline Back*, *Shaded*), pressure-sensitive *Min/Max width*, *Follow pen tilt*, *Nib angle*, and *Flow*.
- *Grid*: Paints a canvas-anchored procedural grid texture with soft pressure-sensitive buildup across 6 geometries (*Square*, *Isometric*, *Hex*, *Brick*, *Dot Grid*, *Cross Grid*), *Cell size*, *Line thickness*, *Grid angle* (`0–180°`), *Softness*, and *Flow*.
- *Tube*: Extrudes a 3D shaded or wireframe tube that coils over itself as you stroke, with 6 cross-section shapes (*Circle*, *Ellipse*, *Square*, *Diamond*, *Hexagon*, *Star*), 5 styles (*Smooth*, *Glossy*, *Metallic*, *Outline*, *Wireframe*), *Min/Max diameter*, *Light angle* (`0–360°`), and *Flow*.
- *Dash 45*: Canvas-anchored parallel diagonal hatching dashes (default `45°`, adjustable `0–180°`) with crisp scattered edges, pressure-sensitive buildup, *Dash size*, *Density*, *Softness*, and *Flow*.
- *Denimite*: Dense canvas-anchored field of short tangled micro-fibers with *Fiber size*, *Density*, *Softness*, and *Flow*—ideal for fibrous cross-hatched shading that stays crisp without muddying.
- *Tone Shader*: Soft velvety shading brush modulated by a fixed fine paper/cloth grain (default *Fine Tooth*). Light strokes highlight delicate tooth texture while firmer pressure or repeated passes build smoothly into deep solid dark tone.
- *Texture*: Generic texture-painting brush that stamps any seamless tile from the *Texture Library* in canvas-anchored alignment, with *Scale* (`25–250%`), *Depth*, *Angle* (`0–180°`), *Invert texture*, *Softness*, and *Flow*.

*Shared Texture Library (24 E-Ink Textures)*: Tap the *Texture* row in the *Texture* brush, *Tone Shader*, the *Fill (Paint Bucket)* tool, or any standard *Brush*, *Pencil*, or *Airbrush* to open a 3-column visual e-ink texture browser (*Fine Tooth*, *Linen Weave*, *Burlap Canvas*, *Diagonal Twill*, *Polka Dots*, *Bold Dots*, *Checkerboard*, *Graph Grid*, *Isometric Grid*, *Scattered Stars*, *Vertical/Horizontal Stripes*, *Brick Wall*, *Stacked Slate*, *Crackle Mosaic*, *Wood Planks*, *Tree Bark*, *Crumpled Paper*, *Rough Stucco*, *Pebbles & Gravel*, *Cloud Mottle*, *Organic Blotches*, *Bold Chevron*, and *Fine Stipple Grain*). Adjust *Scale*, *Strength/Depth*, and *Invert texture*—or choose *None (Off)* to return any brush or fill to smooth paint.

=== Brush Attributes & Supernote Note Pen Panels
#idx("Brush Attributes") #idx("Brush cursor") #idx("Nib angle") #idx("Pressure response") #idx("Quick brush size sliders")

Tapping an active brush slot opens its attribute controls. Standard artist brushes display a live stroke sample, actual-size *Min/Max Footprint* diagram, size and response sliders, per-brush *Brush cursor* overrides (*Off*, *Hover only*, *While drawing*, plus *Ignore System Default*), *Copy* (to fork a custom brush into *Custom*), and *Reset* (to restore built-in defaults).

*Pen-Only Quick Brush Size Sliders*: For instant size tweaks without opening a panel, slim vertically centered *Min* (top) and *Max* (bottom) sliders sit right beside the side control panel (snapping to the screen edge when the panel is hidden). They are strictly *pen-only*—fingers and resting palms pass right through to the canvas—and reveal/darken only when your stylus hovers within a few pixels. Dragging adjusts smoothly relative to your last-set size (with fine `±5 px` Min / `±10 px` Max travel over the first third, and the full range over the rest) while showing a live size preview badge beside the active brush button. Active for all brushes, the eraser, and the blending stump (single-width brushes show one slider; Fill, Shapes, and Lasso hide them). Configure visibility, *On pen hover* vs. *Always on*, and resting opacity (`15–100%`, default 25%) in *Settings → Quick brush size sliders*.

#block(breakable: false, above: 6pt, below: 8pt)[
  #grid(
    columns: (1fr, 1fr),
    column-gutter: 8pt,
    align: top,
    [
      #block(stroke: 0.8pt + ink, radius: 3pt, inset: 2pt, fill: white, image("screenshots/04_brush_attributes.png", width: 100%))
      #v(2pt)
      #align(center, text(size: 7.8pt, fill: muted, style: "italic")[Standard Brush Attributes panel with live stroke & footprint preview.])
    ],
    [
      #block(stroke: 0.8pt + ink, radius: 3pt, inset: 2pt, fill: white, image("screenshots/05_note_pen_panel.png", width: 100%))
      #v(2pt)
      #align(center, text(size: 7.8pt, fill: muted, style: "italic")[Supernote Note Pen panel with mm presets, S-curve stepper, and 4 shades.])
    ],
  )
]

=== On-Canvas Brush Size, Nib Rotation & Numeric Keypad
#idx("Numeric keypad") #idx("On-canvas brush size") #idx("Rotate Nib")

You never need to open a menu mid-sketch to adjust brush size or chisel angle:
- *2-Finger Hold (0.3 s) + Pen Drag Left/Right*: Adjusts *Maximum size* (or steps through Micron nibs / Technical Pencil lead sizes / Note pen widths). Lowering *Maximum* stops at the current *Minimum* size (or `2 px` when Minimum is `1 px`) rather than pulling Minimum down with it.
- *3-Finger Hold (0.3 s) + Pen Drag Left/Right*: Adjusts *Minimum size*. Raising *Minimum* past the current *Maximum* automatically raises *Maximum* to match across Brush Attributes, quick brush-size sliders, gestures, and the numeric keypad.
- *Rotate Nib (Flat & Filbert brushes)*: While the 2-finger overlay is open on a shaped brush, drag the *Rotate Nib* handle to orbit smoothly through 360° (snapping cleanly every 90°).
- *Exact Numeric Entry*: Tap the pixel-size or degree readout box in the upper-right corner of the overlay to open a clean numeric keypad and type an exact pixel diameter or nib angle (`0–180°`).

// ----------------------------------------------------------------------------
// CHAPTER 2: COLOR BAR, PAINT MODES & REAL MEDIA PHYSICS
// ----------------------------------------------------------------------------
== Chapter 2: Color Bar, Paint Modes & Real Media <sec-color-media>
#idx("Opaque mode") #idx("Transparent glaze") #idx("Oil paint mode") #idx("Watercolor mode") #idx("Hair dryer") #idx("Wetness slider") #idx("Palette editor")

Monopainter's top *Color Bar* gives you instant control over shade, opacity model, canvas dampness, and real-media interactions.

#ui_figure(
  "diagrams/medium_modes.svg",
  "Comparison of Monopainter's four paint behaviors: Opaque, Transparent Glaze, Oil Paint Load, and Wet Watercolor.",
  width: 100%,
)

=== Shade Bar, Eyedropper, Erase Color & Saved Palette
- *65-Shade Color Bar*: Tap or drag smoothly from pure black (0%) to pure white (100%). The indicator square beneath the bar tracks your selected shade—and on a *Wet Brush Pen*, automatically slides to show the remaining ink loaded in the bristles after each stroke.
- *Eyedropper* #ic("eyedropper", size: 11pt): Tap then touch anywhere on the canvas to sample the exact visible composite gray.
- *Erase Color* #ic("eraser", size: 11pt): Turns your *current tool* into a matching-texture eraser (erase with charcoal grain, flat bristles, shapes, or airbrush spray!).

#side_by_side(
  "screenshots/09_palette_editor.png",
  "Saved Palette Editor with add-slot and drag-to-trash.",
  [
    *Custom Sidebar Palette* #ic("palette", size: 11pt):
    - Tap any swatch under the Palette icon on the toolbar to jump immediately to a favorite tonal value.
    - Tap the *Palette* icon to open the editor: tap the dashed `+` cell then pick a shade on the top color bar to save a new swatch; tap any existing swatch to replace it; drag swatches to reorder them; or drag a swatch onto the trash icon #ic("trash", size: 10pt) to delete it.
    - *Oil Paint Reload*: Rub your stylus back and forth over any sidebar swatch or on the color bar to reload an oil brush!
  ],
  img_width: 40%,
)

=== Oil Paint Mode (Load Depletion & Palette Rubbing)
#idx("Palette rubbing") #idx("Loading speed") #idx("Minimum load")

Available on *Paint & Bristle* and *Legacy* brushes when #ic("opaque", size: 11pt) *Opaque* paint is active:
- Enable *Oil paint mode when opaque* in Brush Attributes.
- As you paint a stroke, the brush's finite *Paint Load* gradually depletes, transitioning organically from rich covering paint into directional smudging of the tones underneath.
- *Rub your pen* along the top color bar or across any sidebar palette swatch to pick up fresh paint. *Loading speed* controls how quickly rubbing refills the brush; *Minimum load* sets how much paint a quick single tap picks up.

=== Wet Canvas, Wet Watercolor & The Hair Dryer
#idx("Wet canvas") #idx("Gravity") #idx("Dry brush pen") #idx("Wet brush pen") #idx("Clear water")

- *Canvas Wetness Slider* (vertical bar beside the droplet): Slide up (`1–100%`) to dampen the paper so strokes bleed and mingle into underlying paint; higher wetness stays wet longer. Slide to `0%` to dry the paper.
- *Watercolor Mode* #ic("watercolor", size: 11pt): Solid droplet = ON; dashed = OFF. When combined with #ic("transparent", size: 11pt) *Transparent* paint, brushes, flat fills, and shapes paint live watercolor:
  - While the pen is down, your stroke lays down as an instant, zero-lag flat glaze.
  - The moment you lift the pen, pigment lifts, blooms, blends, and runs downhill when *Watercolor uses gravity* is enabled in Settings.
  - *Instant Dry (Hair Dryer)* #ic("hair_dryer", size: 11pt): While paint is actively flowing, the droplet outline ripples. Tap the rippling droplet once—it flashes a hair dryer icon and freezes every wet pixel immediately in place!
- *Dry & Wet Brush Pens*: The *Dry Brush Pen* pushes and smears existing paint (`Carry` and `Strength` sliders). The *Wet Brush Pen* lays flowing water that carries ink between strokes; toggle *Hold ink between strokes* off to paint with *Clear Water* that only lifts and spreads existing pigment, or adjust *Coverage* in opaque mode for gouache-like layering.

// ----------------------------------------------------------------------------
// CHAPTER 3: UTILITY TOOLS IN DEPTH
// ----------------------------------------------------------------------------
== Chapter 3: Fill, Shapes, Text, Eraser, Stump & Lasso <sec-tools>
#idx("Fill tool") #idx("Linear gradient") #idx("Circular gradient") #idx("Shapes tool") #idx("Custom shapes") #idx("Supernote stickers (.snstk)") #idx("Line styles") #idx("Text tool") #idx("Lasso wrap text") #idx("Eraser") #idx("Blending stump") #idx("Lasso tool")

=== Fill & Gradients #ic("fill", size: 11pt)
Tap Fill again while active to choose between three modes:
- *Flat Fill* #ic("fill", size: 11pt): Tap any enclosed area to flood it cleanly at logical tone precision. If *Watercolor mode* is active, the entire region lays down as a living watercolor wash.
- *Linear Gradient* #ic("fill_linear", size: 11pt): Drag a line across the region to set direction and span, then pick a second shade from the color bar, palette, eyedropper, or *Erase color* (for a smooth fade to transparent!).
- *Circular Gradient* #ic("fill_circular", size: 11pt): Drag from center to outer radius, then select your second shade.
- *Tolerance (`0–100%`)*: Controls how closely neighboring shades must match the tapped pixel.
- *Fill Texture (Shared Texture Library)* #idx("Textured fill"): Tap the *Texture* picker inside Fill settings to flood-fill any enclosed region with any of the 24 seamless e-ink textures (such as *Brick Wall*, *Polka Dots*, *Linen Weave*, *Isometric Grid*, *Crackle Mosaic*, or *Wood Planks*) using *Scale* (`25–250%`), *Texture strength* (`0–100%`), *Angle* (`0–180°`), and *Invert texture*, with a live 1:1 dithered preview as you adjust the controls. Works with Flat Fill, Linear Gradient, and Circular Gradient—and leaves pattern gaps cleanly transparent over lower layers! Tap *Reset* to return all Fill settings and texture options to their defaults.
- *Filling a Floating Lasso Selection*: Whenever a Lasso selection is floating on the canvas, tapping the *Fill* tool immediately recolors the selected artwork to your current shade (preserving soft antialiased edges) while keeping the selection floating so you can try multiple shades before placing it!

=== Upgraded Shapes Tool: 36 Shapes & 7 Line Styles #ic("shapes", size: 11pt)
The *Shapes* tool features a complete *6×6 vector icon grid* covering 36 geometric shapes plus *7 solid, dashed, and dotted line styles*. The toolbar's Shapes button dynamically updates to display whichever shape you currently have selected.

#ui_figure(
  "screenshots/06_shapes_panel.png",
  "The Shapes panel with the 6×6 icon grid (36 shapes), 7 line styles, outline width stepper/slider (1–128 px), and Filled shape toggle.",
  width: 66%,
)

- *Lines, Curves & Arrows*: Straight Line, Wavy Line, Curve, Arrow, Double Arrow, Curved Arrow, Double Curved Arrow, 2D Axis, 3D Axis, and Curly Bracket (`{`).
- *2D Polygons & Ellipses*: Scalene, Isosceles, Equilateral, and Right Triangles; Square, Rectangle, Irregular/Isosceles/Right Trapezoids, Parallelogram, Rhombus, Pentagon, Hexagon, Octagon, Circle, Oval, and 5-Point Star.
- *3D Geometric Solids (with dashed hidden edges)*: Cone, Triangular Pyramid, Triangular Prism, Cube, Square Pyramid, Cylinder, Ellipsoid, Sphere, and Hemisphere.
- *7 Line Styles*: Solid, Short Dash, Medium Dash, Long Dash, Dash-Dot, Dash-Dot-Dot, and Long-Short Dash. Arrowheads stay crisp and solid even on dashed shafts.
- *Outline Width & Fill*: Adjust stroke width from `1–128 px` using the slider or `−`/`+` step buttons. Toggle *Filled shape* on any closed 2D or 3D shape. Shapes fully honor *Erase color*, *Paper Texture*, *Masking Fluid*, and *Watercolor wash* mode.

#ui_figure(
  "diagrams/floating_handles.svg",
  "Live floating handles for adjusting Shapes, Lasso selections, and Imported Images before committing them as one undo step.",
  width: 100%,
)

*Drawing & Adjusting a Shape:*
- *Endpoint lines* (Line, Wavy Line, Arrow, Double Arrow): Drag from start to end, then drag either endpoint handle (`A`/`B`) or drag the shaft to reposition.
- *Center-radius shapes* (Circle, Sphere): Touch the center and drag outward to set the radius.
- *Proportion Lock & Freestyle Toggle* #idx("Proportion lock"): Check *Lock default proportion* in the Shapes panel to create any box-based shape (rectangles, polygons, stars, cones, cylinders, prisms, etc.) at its natural aspect ratio. While *any* shape is floating before commit, a *padlock badge* beside the rotate knob lets you tap to toggle between *Locked (default proportion)* and *Freestyle* X/Y resizing at any time.
- *Rotate & Commit*: Drag the round rotation knob (snaps cleanly to 90° quarter turns within ±4°). Tap outside the frame to commit the shape permanently as a single undoable step.

*Custom Shapes Tab (`Built-in` | `Custom`)* #idx("Custom shapes") #idx("SVG import") #idx("Supernote stickers (.snstk)"):
Switch to the *Custom* tab at the top of the Shapes panel to build, organize, and reuse your own library of shapes and stamps:
- *Add from Canvas (`+ Lasso`)*: Closes the panel so you can lasso any artwork across *all visible layers* without altering your drawing. White/near-white pixels are automatically converted to a clean transparent background.
- *Dual Mode — Smooth Bézier Vector vs. Picture Stamp*: When saving a lasso capture or imported image, Monopainter analyzes its tones and recommends either a *Vector shape* (auto-traced with sub-pixel contours, interior holes, and smooth cubic Bézier curves so it scales cleanly to any size with Outline, Filled, Line Styles, and Color Bar shading) or a *Picture stamp* (stored at high resolution with full 8-bit grayscale shading and transparency, dragged to size and adjusted with floating move/resize/rotate handles). You can switch between both modes with a live preview before saving.
- *Import PNG, GIF, SVG, `.zip` & Supernote `.snstk` Stickers (`+ Import`)*: Load standalone *PNG* or *GIF* images (honoring existing transparency, with an optional *Remove white background* toggle), native *SVG vectors (`.svg`)* with full mathematical curve precision and zero rasterization loss, lossless Monopainter *`.zip`* shape packs from `Document/MonoPaint/Shapes/`, or native *Supernote `.snstk`* sticker packs from `EXPORT/` (decoding high-resolution vector `STICKERTRAILS` when present, with a searchable multi-sticker picker).
- *Named Groups, Auto-Splitting & Search*: Imported `.snstk` packs are placed into their own named group tab (all stickers from the pack stay together in one tab, even when exceeding 50). Non-sticker additions (lasso, PNG/GIF, SVG) automatically split into a new group (`General`, `General 2`, …) once a group exceeds 50 shapes. Use the search bar to filter shapes within the active tab, or long-press any group tab to *Rename* or *Delete* the group.
- *Bulk Manage (`Select` & `Select All`)*: Tap *Select* in the Custom tab to multi-select shapes—tap *Select All* to select every visible shape in the current tab (then uncheck any you want to keep), and *Move*, *Export*, or *Delete* them together in one step. Long-press any individual shape tile to *Rename*, *Move to group…*, or *Delete* it.
- *Export (`Export`)*: Export *all* custom shapes regardless of source (or only selected shapes) as a lossless *Monopainter pack (`.zip`)* that preserves group tabs for Manta ↔ Nomad transfer, a *Portable SVG & PNG (`.zip`)* archive organized by group folders for Inkscape, Illustrator, and other apps, or a *Supernote `.snstk`* sticker pack saved directly to `EXPORT/`.

=== Text Tool: Typography, 3D Effects, Curves & Lasso Wrap <sec-text>
#idx("Text tool") #idx("Fonts") #idx("3D text effects") #idx("Lasso wrap text")
Tap the *Text* button in the side toolbar (reorderable and toggleable in *Settings → Toolbar*) to open the Text Editor & Styling dialog directly—tapping the canvas never accidentally launches the text editor.

- *Visual Font Chooser & Favorites*: Choose from *32 bundled scalable fonts* across Sans, Serif, Script, Display, and Monospace, plus Android system fonts and any custom `.ttf`/`.otf` fonts you place in `Document/MonoPaint/Fonts`. Every font previews in its actual typeface with category filters and `★` Favorites pinned at the top.
- *Typography, Fill & Backing Frames*: Adjust size (`18–600 px`), *Bold*, *Italic*, *Underline*, *Strikethrough*, *All Caps*, *Left / Center / Right / Justify* alignment (for multi-line text), *Horizontal* or *Vertical* direction, letter & line spacing, opacity, *Glaze*, *Cutout / Erase* mode, outline width & shade, *Hollow* outline lettering, and optional *Box*, *Rounded*, or *Callout* backing frames.
- *3D, Angle & Perspective Effects*: Add *Drop shadow*, *3D block*, *3D shaded*, *3D striped*, *Bevel / Emboss*, *Long shadow*, *Double echo*, *Slant / Shear*, and 4-way *Perspective* tilt.
- *Follow Shapes, Freehand Curves & Lasso Wrap*: Bend text along *Arc up/down*, *Circle out/in*, *Wave*, *Arch*, *Bulge*, *Pinch*, or *Flag*, draw a freehand *Curve* on the canvas, or draw a *Lasso wrap* loop that shrinks to hug an object (preserving sharp 90°+ corners) with a draggable *Start* handle along the contour. When placing text along a drawn curve or lasso, Monopainter evaluates the actual font, descenders, underlines, outlines, drop shadows, and 3D effects so descender-free text sits tightly against the curve while no letters or effects cover or dip below it.
- *Floating Transform & Placement*: Move, resize (with proportion padlock and crisp vector re-rendering), rotate (±4° quarter-turn snap), or recolor live from the color bar. Tap the floating *T* badge to re-edit, *Trash* to discard, or *✓* / outside the frame to commit onto the *current layer* (default) or a *new layer* as one undoable step.

=== Eraser #ic("eraser", size: 11pt) & Blending Stump #ic("soften", size: 11pt)
- *Eraser*: At *0% Softness*, erases cleanly to reveal lower layers; above 0%, fades paint gradually as you rub. If your stylus has an *eraser tail* or *primary side button*, using it always engages the Eraser automatically without switching tools. When *Guided Drawing* is locked on, the Eraser also follows your active guide grid!
- *Blending Stump*: Pulls and smudges existing tones smoothly in the direction you rub. Lower *Strength* blends subtly across repeated passes; higher *Strength* pulls bolder tonal transitions.

=== Lasso Selection #ic("lasso", size: 11pt)
Draw a freehand loop around any artwork on the active layer to lift it cleanly:
- *Transform & Proportion Padlock*: Drag inside the frame to move, drag any corner dot to resize, or drag the round knob to rotate (with ±4° quarter-turn snapping). Floating Lasso selections (and imported or pasted images) always start *locked to uniform proportion*—tap the *padlock badge* beside the action icons to unlock *Freestyle* X/Y stretching, or tap it again to re-lock.
- *Copy, Clipboard Indicator & Cross-Page Paste* #idx("Lasso clipboard"): Tap the floating *Copy* button to place a selection on the clipboard. Whenever something is ready to paste, the *Lasso* toolbar button displays a small clipboard badge in its top-left corner and an edge arrow (`▸` / `▾`). Tap that arrow from *any* tool (or tap the selected Lasso button again) to open the *Clipboard* popup with a live dithered thumbnail preview, pixel dimensions, one-tap *Paste* (onto any layer, page, or painting), and *Clear*.
- *Recolor with Fill*: Tap *Fill* #ic("fill", size: 10pt) while a selection is floating to tint its pixels to your current shade.
- *Mask with Masking Fluid*: Tap *Masking Fluid* #ic("masking_fluid", size: 10pt) while a selection is floating to apply masking fluid over the entire selection (preserving soft edges and any move, scale, or rotation) as a single undoable step.
- *Commit*: Tap outside the selection frame (or select another tool) to place it down cleanly as one undo step without leaving a stray mark.

// ----------------------------------------------------------------------------
// CHAPTER 4: LAYERS, PAPER TEXTURE & MASKING FLUID
// ----------------------------------------------------------------------------
== Chapter 4: Layers, Paper Texture & Masking Fluid <sec-layers>
#idx("Layers") #idx("Layer opacity") #idx("Paper texture") #idx("Masking fluid") #idx("Peel mask")

Monopainter gives you a full non-destructive studio stack on every page—up to *8 independent layers*, a tactile *Paper Texture* surface, and a *page-wide Masking Fluid stencil*.

#ui_figure(
  "diagrams/layer_stack_mask.svg",
  "Exploded view of a Monopainter page: base Paper Texture, up to 8 adjustable-opacity layers, and page-wide Masking Fluid shielding all layers.",
  width: 100%,
)

=== Managing the Layer Stack #ic("layers", size: 11pt)
#side_by_side(
  "screenshots/07_layers_panel.png",
  "Layers panel with 2 layers, eye toggles, opacity slider, and Paper Texture button.",
  [
    - *Active Layer Indicator*: Whenever a page has more than one layer, the bottom of the *Layers* toolbar icon displays `<active> of <total>` (for example, `2 of 4`) so you can verify your active layer at a glance. On single-layer pages, no indicator is shown.
    - *Add layer*: Creates a blank transparent layer directly above the active layer (up to 8 per page).
    - *Select*: Tap any layer row to make it the active drawing target (indicated by `✓`). Upper layers cover lower layers.
    - *Visibility* #ic("layer_visible", size: 10pt)/#ic("layer_hidden", size: 10pt): Tap the eye icon to show or hide a layer on screen and in exports.
    - *Opacity (`0–100%`)*: Adjusts the active layer's transparency smoothly; commits as a single undo step when released.
    - *Move up / Move down, Rename, Merge… & Delete*: Reorder layers freely, give them meaningful names (*Inks*, *Shadows*, *Wash*), combine layers with *Merge…* (*Merge down*, *Merge visible*, *Merge all*, or pick specific layers with checkboxes—one undoable step keeping exact opacity), or delete them (undoable!).
    - *Stays Open Until Done*: The Layers panel remains open while you switch layers, adjust opacity, toggle visibility, rename, merge, delete, or change paper texture—closing only when you tap *Done*.
  ],
  img_width: 44%,
)

=== Paper Texture (Surface Tooth)
#idx("Cold-press paper") #idx("Rough watercolor") #idx("Canvas weave") #idx("Laid paper")

Tap *Paper: …* at the bottom of the *Layers* panel to give your page realistic physical surface grain before (or while) you draw.

#side_by_side(
  "screenshots/08_paper_texture.png",
  "Paper Texture chooser with live interactive test box.",
  [
    - *5 Surfaces*: *None (Smooth)*, *Cold-Press Paper* (balanced pebbled watercolor grain), *Rough Watercolor* (bold organic tooth for dry-brush skips), *Canvas Weave* (interwoven fabric for oil/gouache), and *Laid Paper* (fine parallel ribs for pencil & charcoal).
    - *Interactive Test Box*: Sketch lightly and firmly right inside the preview box at real screen scale to feel the tooth before applying.
    - *Strength (`0–100%`)* & *Scale (`50–200%`)*: Tune how strongly valleys resist light pressure and how coarse or fine the weave appears.
    - *Use as default for new drawings*: Automatically applies your favorite paper to every fresh blank painting.
  ],
  img_width: 45%,
)

=== Page-Wide Masking Fluid #ic("masking_fluid", size: 11pt)
- *Apply*: Tap #ic("masking_fluid", size: 11pt) on the top bar as if choosing a color, then paint protective areas with *any* brush, shape, or fill. Masked areas appear as crisp diagonal hatching.
- *Protection*: Paint, erasing, fills, and creeping wet watercolor cannot affect pixels under the mask on *any* layer.
- *Trim or Refine*: Turn on both #ic("masking_fluid", size: 11pt) *Masking fluid* and #ic("eraser", size: 11pt) *Erase color* to carve or rub away part of the stencil with any brush.
- *Mask a Floating Lasso Selection*: Tap *Masking fluid* #ic("masking_fluid", size: 10pt) while a *Lasso* selection is floating to mask the entire selected shape in one undoable step.
- *Peel All Off* #ic("peel", size: 11pt): Press and hold the Masking Fluid icon until the *Peel* button pops out below it; tap *Peel* (or slide onto it and release) to lift all masking fluid off the page at once, revealing crisp protected highlights!

// ----------------------------------------------------------------------------
// CHAPTER 5: GUIDE GRIDS & GUIDED DRAWING
// ----------------------------------------------------------------------------
== Chapter 5: Guide Grids & Guided Drawing <sec-grids>
#idx("Guide grid") #idx("Guided drawing") #idx("Isometric grid") #idx("Curvilinear perspective") #idx("1-point perspective") #idx("2-point perspective") #idx("3-point perspective") #idx("Vanishing points")

Monopainter includes a full studio perspective and grid system inspired by *Infinite Painter*. Each page stores its own non-destructive guide configuration—never consuming any of your 8 artwork layers, never interfering with fills or the eyedropper, and automatically carrying over whenever you *Duplicate* a page.

#ui_figure(
  "diagrams/guide_grids.svg",
  "The 6 non-destructive guide grid modes: 2D Grid (Lines or Dots), Isometric, Curvilinear (5-Pt & 4-Pt), and 1-, 2-, and 3-Point Perspective.",
  width: 100%,
)

=== Fast Left-Toolbar Grid Button #ic("grid", size: 11pt)
The dedicated *Guide Grid* button on the side toolbar stays clean and compact—showing only its icon, active outline, and top-left padlock (no bottom text caption)—and gives you three instant tap zones so you never lose drawing rhythm:
- *Main icon tap*: Shows or hides the guide grid on the current page. When visible, the button outlines cleanly.
- *Top-left padlock corner*: Toggles *Guided Drawing Lock* ON or OFF independently of visibility! When locked while the grid is hidden, the padlock closes—letting you sketch with clean guided lines on a completely uncluttered sheet.
- *Edge chevron (`▸` portrait / `▾` landscape)*: Opens the full *Guide Grid* panel.

=== The 6 Grid Modes & Curvilinear Variations
Open the *Guide Grid* panel from the button's chevron to choose your grid type and fine-tune its geometry:
- *1. Grid (Lines or Dots)*: Classic 2D square grid rendered as intersecting *Lines* or *Dots*, with adjustable *Spacing* (`16–300 px`), *Angle* (`-90°` to `90°`), and calibrated 300 PPI real-world size presets—*Metric* (`2 mm`, `4 mm`, `5 mm`, `10 mm`) and *Imperial* (`1/8"`, `1/4"`, `1/2"`, `1"`).
- *2. Isometric*: Triangular axonometric grid with adjustable *Spacing*, diagonal *Angle* (`15°–45°`; `30°` is classic isometric), and a *Show & guide vertical lines* toggle.
- *3. Curvilinear (3 Variations)*:
  - *5-Point Fisheye (`5-Pt`)*: Circular globe with a center vanishing point plus four cardinal perimeter vanishing points; horizontal and vertical lines curve smoothly as circular arcs while depth lines radiate from center.
  - *4-Point Vertical Cylindrical (`4-Pt V`)*: Curved verticals converging toward top/bottom vanishing points paired with straight horizontals—ideal for tall architecture looking up or down.
  - *4-Point Horizontal Panoramic (`4-Pt H`)*: Curved horizontals converging toward left/right vanishing points paired with straight verticals—ideal for wide streetscapes and vistas.
  - Tune *Divisions* (`4–24`), *Size / Radius*, *Rotation*, and *Highlight horizon / frame*.
- *4. 1-Point Perspective*: One vanishing point (`VP1`) with horizontal, vertical, and converging depth rays (`6–48` lines per VP), optional *Show horizon line*, and *Keep horizon level* toggle.
- *5. 2-Point Perspective*: Two horizon vanishing points (`VP1`, `VP2`) with verticals, *Lines per VP*, and a *VP1–VP2 spread* slider that effortlessly pushes vanishing points far off-canvas for natural architectural proportion.
- *6. 3-Point Perspective*: Adds a third *VP3* vanishing point above (zenith) or below (nadir) the horizon, adjustable via the *VP3 vertical* slider or direct dragging.

=== On-Canvas Handle Editing, Placement & Guided Drawing
- *Edit Handles*: Tap *Edit Handles* in the Grid panel to display high-contrast draggable targets (`VP1`, `VP2`, `VP3`, `Center`, `Size`, `Origin`, `Tilt`) directly on your canvas alongside a floating `Edit Grid: drag handles [Reset] [Done]` banner. Two-finger pinch-zoom and pan remain active while editing so you can zoom out and drag vanishing points beyond the page edges; accidental painting is blocked until you tap *Done*.
- *Above vs. Below Artwork*: Choose *Above artwork* (default—automatically adapts contrast over dark ink so guides stay readable over shaded washes) or *Below artwork* (sits beneath Layer 1 like a paper template so opaque paint covers it). Adjust *Grid darkness* from `5%` to `100%` and *Line thickness* from `1 px` to `8 px` (which also scales dot-grid dot size). Both sliders include *Use as default* and *Reset to default* controls so your preferred appearance applies to newly configured grids.
- *Guided Drawing (Works Anywhere Between Grid Lines)*: Whenever the padlock is locked ON, starting a stroke with *any* brush, pencil, technical pen, airbrush, watercolor brush, or the *Eraser* locks onto the imaginary horizontal, vertical, isometric, perspective ray, or curvilinear arc passing through your exact pen-down point—based on the initial direction you move. Quick taps still place dots normally.
- *Exporting with or without the Grid*: Hidden grids are *never* exported. When a page's grid is visible, *Menu → Export painting…* offers an optional *Include visible guide grid* checkbox (unchecked by default).

// ----------------------------------------------------------------------------
// CHAPTER 6: NAVIGATION, ROTATION, FULLSCREEN & PAGES
// ----------------------------------------------------------------------------
== Chapter 6: Zoom, Rotation, Fullscreen & Pages <sec-navigation>
#idx("Zoom") #idx("Free rotation") #idx("App rotation") #idx("Fullscreen") #idx("Expand canvas") #idx("Multi-page sketchbook") #idx("Page thumbnails")

=== Zoom, Pan & Free Canvas Rotation #ic("zoom", size: 11pt)
- *Lock / Unlock*: Tap the *Zoom* button on the toolbar to unlock (or re-lock) two-finger canvas navigation. Locking Zoom prevents accidental shifts while resting your hand and keeps 2-/3-finger taps crisp.
- *Navigate*: While unlocked, pinch with two fingers to zoom smoothly up to *800%*, drag with two fingers to pan, and twist two fingers to rotate the canvas freely to any comfortable drawing angle (snapping gently to 0°, 90°, 180°, and 270° within ±4°).
- *Reset to 100%*: Quickly *double-tap* the Zoom button to snap immediately back to 100% upright view while keeping your lock preference intact.

=== Portrait / Landscape App Rotation #ic("rotate", size: 11pt)
Monopainter rotates its own interface across all four orientations while keeping your artwork *physically anchored* on the glass—so turning the tablet feels exactly like turning a real paper sketchbook. Turn your tablet and tap the *Rotate* button that appears in the header, or trigger a turn anytime via *Menu → Settings → Turn to landscape / portrait*.

=== Fullscreen Layouts & Expanding the Canvas
#side_by_side(
  "screenshots/12_fullscreen_dialog.png",
  "Fullscreen layout chooser from Menu → Fullscreen…",
  [
    - *Four Layouts*: *All controls*, *Colors only* (hides side toolbar), *Tools only* (hides top color bar), or *Canvas only* (pure edge-to-edge drawing).
    - *Instant Swipe Toggles*: Even while Zoom is locked, swipe one finger from the canvas off the toolbar edge or top edge to hide/show that bar independently, or swipe diagonally into the upper corner to hide/restore both bars. Press *Back* anytime to restore all bars.
    - *Keep Size vs. Expand Canvas*: The first time you hide bars on a page, Monopainter asks whether to *Keep canvas size* (extra space for panning) or *Expand canvas* (adds blank paper margins around your artwork without scaling existing strokes; undoable).
  ],
  img_width: 42%,
)

=== Multi-Page Sketchbooks #ic("pages", size: 11pt)
#idx("Page overview") #idx("Reorder pages") #idx("Delete multiple pages") #idx("Add pages")
Every `.mpaint` file is a complete multi-page sketchbook (up to 200 pages):
- *Turn Pages*: Tap `<` / `>` in the header (or the compact *Pages* drawer on Nomad), or use a long one-finger horizontal swipe across the canvas. Swiping left on the *last page* automatically appends a fresh blank page!
- *Pages Overview*: Tap the `1 / N` indicator in the header—or the bottom-left `Pg N` badge on the toolbar—to open a visual thumbnail grid of every page:
  - *Jump to a Page*: Tap any page thumbnail to open it immediately.
  - *Drag-and-Drop Reorder*: Long-press any thumbnail and drag it to a new position with a live drop-bar indicator.
  - *Keypad Move (`Move…`)*: Enter a specific target page number on the e-ink numeric keypad and choose *After page X* (default) or *Before page X* to reposition a page cleanly across large sketchbooks.
  - *Multi-Select & Batch Delete (`Select`)*: Tap *Select* to check one or more pages (with *Select all / Clear*), then *Delete* them together in one confirmed step (always keeping at least one page).
  - *Duplicate & Add Pages*: Duplicate any selected page or tap *+ Add pages…* directly from the overview.
- *Add Pages (Before / After & Count)*: Tapping *Add page* in the top-right *Page Actions* menu #ic("page", size: 11pt) opens the *Add pages* dialog where you can insert blank pages *After current page* (default) or *Before current page*, and choose how many pages to add using the `−`/`+` stepper, quick-pick chips (`1`, `2`, `5`, `10`), or tapping the count to enter an exact number on the numeric keypad.
- *Other Page Actions* #ic("page", size: 11pt): *Duplicate* the current page, *Delete* the current page (asks for confirmation), *Clear page* (all layers, undoable), or *Clear layer* (active layer only, undoable).
- *Per-Page Remembered Tool State* #idx("Per-page tool state"): While a painting is open, each page remembers the last-used brush (or utility tool), brush settings (including Supernote Note pen presets), color, transparent/opaque mode, watercolor mode, canvas wetness, erase mode, and masking fluid mode, restoring them automatically when you return to that page. Reordering, duplicating, inserting, or deleting pages keeps remembered tool states aligned with their pages; opening or creating another painting starts fresh.

// ----------------------------------------------------------------------------
// CHAPTER 7: FILES, TIMELAPSE, EXPORT & APP SETTINGS
// ----------------------------------------------------------------------------
== Chapter 7: Files, Timelapse, Export & Settings <sec-files-settings>
#idx("File menu") #idx("Import image") #idx("Timelapse video") #idx("Export PNG") #idx("Export PDF") #idx("Export ZIP") #idx("Dithered export") #idx("Include guide grid") #idx("App Settings")

=== File Menu & Importing Images #ic("menu", size: 11pt)
#side_by_side(
  "screenshots/10_file_menu.png",
  "File Menu accessed from the upper-left corner.",
  [
    - *New painting*: Starts a fresh blank sketchbook (prompts to name any unsaved draft first).
    - *Open painting*: Visual folder browser showing first-page thumbnails of all saved `.mpaint` books; supports subfolders.
    - *Save painting as…*: Names a draft—or saves a branch copy of an existing painting so the original stays preserved as it was.
    - *Import image…* #ic("import", size: 11pt): Brings any PNG or JPEG onto your *Current layer* or a *New layer*, fitted to page or at *Actual size*, with 90° quarter-turn preview. Arrives floating with move/scale/rotate handles and proportion padlock.
  ],
  img_width: 40%,
)

- *Record / Stop timelapse…* #ic("timelapse", size: 11pt): Records your painting session and exports a crisp MP4 video (see below).
- *About this painting*: Displays exact pixel dimensions, page count, layer count, zoom/rotation state, and memory footprint.
- *Fullscreen…* & *Settings*: Layout visibility and app preferences.
- *Open User's Guide* #ic("guide", size: 11pt): Located at the very bottom of the menu (below *Settings*). Opens this illustrated manual with clickable TOC/Index links and keeps a copy updated in `Document/Monopainter/` for Supernote's Document Reader.

=== Recording & Exporting Timelapse Videos #ic("timelapse", size: 11pt)
Share your complete creative process as a clean MP4 video right from your Supernote:
- *Starting a Recording*: Tap *Menu → Record Timelapse…* and pick one of four capture modes:
  - *Canvas only (default)*: Clean, distraction-free frames of your artwork after each stroke.
  - *Canvas + wet watercolor*: Also captures animated wet watercolor blooms and gravity drips as they spread.
  - *Viewport (zoom & pan)*: Follows your live zooming, panning, and canvas rotation.
  - *Full UI*: Captures the entire Monopainter workspace including toolbars and menus.
- *Appearance*: Choose *Smooth grayscale* (best for phones, monitors, and social media) or *1-bit e-ink dot pattern* (authentic Supernote paper aesthetic).
- *Stopping & Exporting*: While recording, a compact *`● REC`* badge floats unobtrusively in the corner of the canvas. Tap *`● REC`* or choose *Menu → Stop timelapse…* (asks for confirmation so an accidental palm tap never interrupts your recording) to open *Export timelapse*:
  - Configure *File name*, *Pacing* (*Full speed* or fit to *15 s*, *30 s*, or *60 s*), *Frame rate* (*15*, *24*, or *30 fps*), *Final-frame hold* (*Off*, *2*, *3*, or *5 s*), *Resolution* (*720p*, *1080p*, or *Native*), *Orientation matching*, and destination folder.
  - Internal temporary capture frames are automatically deleted as soon as the MP4 finishes exporting—or immediately if you discard/cancel the recording—so storage never fills up.

=== Exporting Your Artwork (PNG, PDF & ZIP) #ic("export", size: 11pt)
#side_by_side(
  "screenshots/11_export_dialog.png",
  "Export painting dialog supporting PNG, multi-page PDF, and ZIP archives.",
  [
    - *Scope*: Export *This page* or *All pages* in the sketchbook.
    - *Formats*:
      - *PNG (`.png`)*: Standard lossless image for single pages.
      - *PDF (`.pdf`)*: Compact single- or multi-page PDF ready for Supernote's Document Reader, printing, or sharing.
      - *ZIP of PNGs (`.zip`)*: All pages exported as numbered PNGs in one archive.
    - *Appearance*:
      - *Smooth grayscale (unchecked)*: Best for sharing, editing, or printing.
      - *1-bit e-ink dot pattern (checked)*: Exact calibrated dots—choose page size, Manta/Nomad screen, or custom pixels.
  ],
  img_width: 44%,
)

- *Include visible guide grid*: Appears automatically only when a page's guide grid is visible (unchecked by default). Hidden grids are never exported.
- *Destination*: Defaults to `EXPORT/Monopainter/` on Supernote; tap *Change…* to choose any folder.

=== App Settings #ic("settings", size: 11pt)
Open *Menu → Settings* to tailor Monopainter to your hand, eyes, and workflow.

#side_by_side(
  "screenshots/13_settings_dialog.png",
  "App Settings dialog for hand layout, typography, real-media physics, and toolbar order.",
  [
    - *Drawing hand*: Switches toolbar placement between *Right-handed* (left rail) and *Left-handed* (right rail).
    - *Turn to landscape / portrait*: Manual orientation toggle.
    - *Settings text size & Tooltip display*: Switch between *Medium* and *Large* bold typography and adjust tooltip timeout (`1–15 s`).
    - *Watercolor uses gravity*: Enables accelerometer-driven downhill pigment flow.
    - *Smooth brush edges*: Anti-aliases dry brush and hard eraser edges for cleaner PNG exports (adds minimal latency).
    - *Auto-switch paint mode*: Lets curated brushes automatically select Opaque, Transparent, or Watercolor when picked.
  ],
  img_width: 44%,
)

- *Brush cursor & outline*: Set system default (*Off*, *Hover only*, *While drawing*) and customize outline thickness (`1–6 px`) with live dark/light contrast preview.
- *Quick brush size sliders*: Toggle the pen-only side sliders on/off (on by default), choose *On pen hover* (default) or *Always on*, and adjust resting opacity (`15–100%`, default 25%).
- *Screen drawing*: Choose *Fast e-ink* (native low-latency graphics) or *Standard Android* fallback.
- *Nomad Simulation Mode* (Manta): Previews the 7.8" Nomad workspace centered on the Manta panel.
- *Toolbar*: Set visible *Brush slots* (`2–8`), reorder individual brush slots up/down, toggle toolbar items (including *Text*, *Layers*, *Guide grid*, *Zoom*, and *Palette*) on/off, and reorder toolbar entries up/down.

// ============================================================================
// PART IV — FAQ & TROUBLESHOOTING
// ============================================================================
#part_opener(
  "Part IV",
  "Frequently Asked Questions",
  "Quick, practical answers to the most common artist questions and troubleshooting steps.",
) <part-faq>

#let qa(q, a) = block(breakable: false, above: 6pt, below: 7pt)[
  #text(weight: "bold", size: 9.6pt, fill: ink)[Q: #q]
  #v(1.5pt)
  #set text(size: 9pt, fill: charcoal)
  #a
]

#qa(
  "Where are my drawings saved, and will reinstalling Monopainter erase them?",
  [#idx("Reinstalling app") Once you allow file access, named paintings are stored in `Document/Monopainter/` on Supernote (or `Documents/Monopainter/` on other tablets). That folder lives outside the app, so updating or reinstalling Monopainter preserves all your named sketchbooks. Unnamed drafts live inside private app storage until you name them with *Save painting as…*.],
)

#qa(
  "Why didn't Supernote Cloud create conflict copies while I was drawing?",
  [#idx("Cloud conflicts") Monopainter intentionally keeps its rapid working recovery snapshot (`_recovery.mpaint`) in app-private storage rather than inside `Document/`, and writes named `.mpaint` files at most once per minute plus when you pause or switch paintings. This keeps Supernote Cloud sync clean and conflict-free.],
)

#qa(
  "After a Supernote firmware update, strokes look strange or don't refresh cleanly. What should I do?",
  [#idx("Firmware updates") #idx("Standard Android mode") Open *Menu → Settings → Screen drawing* and switch from *Fast e-ink* to *Standard Android*. Every brush, layer, watercolor, and export feature continues working identically until a Monopainter update adds support for the new firmware build.],
)

#qa(
  "Why does a brush stop laying paint and start smudging?",
  [#idx("Smudging brush") That brush has *Oil paint mode when opaque* turned on (default on *Dry Brush*, *Heavy Acrylic*, *Sumi-e Dry Bristle*, and *Oil Filbert*). Rub your stylus back and forth across the top color bar or a sidebar palette swatch to reload it—or uncheck *Oil paint mode when opaque* in Brush Attributes for unlimited paint.],
)

#qa(
  "My wet watercolor keeps spreading—how do I stop it right now?",
  [#idx("Stopping watercolor") Tap the rippling *Watercolor droplet* #ic("watercolor", size: 10pt) in the top bar. It flashes the *Hair Dryer* #ic("hair_dryer", size: 10pt) and freezes all moving pigment instantly while keeping your Watercolor mode and Wetness settings ready for the next stroke.],
)

#qa(
  "How do I bring back the toolbar or color bar after hiding them?",
  [#idx("Restore toolbars") Swipe one finger inward from the hidden bar's edge, swipe diagonally down from the upper corner, or simply press your tablet's *Back* gesture/button to restore every control bar at once.],
)

#qa(
  "Why don't pinch-zoom and two-finger pan respond?",
  [#idx("Zoom locked") Check the padlock on the #ic("zoom", size: 10pt) *Zoom* button in the toolbar. Tap *Zoom* once to unlock pinch, pan, and free canvas rotation. Note that 2-finger Undo, 3-finger Redo, brush-size holds, and edge swipes still work even while Zoom is locked!],
)

#qa(
  "How do I get smooth grayscale PNGs vs. e-ink dotted exports?",
  [#idx("Smooth grayscale export") In *Menu → Export painting…*, leave *Use e-ink dot pattern* *unchecked* for smooth continuous grayscale (ideal for computers, phones, social media, and printing). Check it only when exporting an image specifically for crisp 1:1 viewing on a Supernote screen.],
)

#qa(
  "Can I erase using the exact texture of my charcoal pencil or flat bristle brush?",
  [#idx("Textured erasing") Yes! Tap the *Erase color* #ic("eraser", size: 10pt) button beside the color bar (instead of switching to the round Eraser tool). Your active brush, pencil, shape, or fill now erases using its own shape, tilt, and paper grain.],
)

#qa(
  "My pen's side button or tail end always erases—can I use that quickly?",
  [#idx("Stylus side button") Yes. Holding a stylus's primary side button or flipping to its eraser tail automatically engages the Eraser tool for as long as it is held, then returns seamlessly to your previous brush.],
)

#qa(
  "How do I customize a built-in brush without losing the original?",
  [#idx("Copy brush") #idx("Reset brush") Open the brush's *Brush Attributes* panel and tap *Copy* to save a named duplicate into the *Custom* category. You can also edit any built-in brush directly and tap *Reset* (or *Restore Defaults* on Note pens) anytime to return it to factory tuning.],
)

#qa(
  "How do I fill a Lasso selection with a solid shade?",
  [#idx("Fill Lasso selection") Draw a loop with the *Lasso* tool #ic("lasso", size: 10pt) so the selection is floating, pick your desired shade on the color bar (or Eyedropper), and tap the *Fill* #ic("fill", size: 10pt) tool. The selected pixels recolor cleanly while staying floating so you can adjust shades or move them before tapping outside to place.],
)

#qa(
  "Can I use guided perspective drawing without seeing the grid lines on screen?",
  [#idx("Hidden guided drawing") Yes! Tap the *top-left padlock corner* of the *Guide Grid* #ic("grid", size: 10pt) button on the toolbar to lock Guided Drawing ON, then tap the main grid icon to hide the visible grid lines. The padlock stays closed (with a `Lock` label) and all brushes and the eraser continue following your perspective or grid trajectories invisibly.],
)

#qa(
  "Can I use the Texture Library with the Paint Bucket (Fill) or my regular brushes?",
  [#idx("Texture Library") Yes! Open the settings panel for *Fill* #ic("fill", size: 10pt) (Flat, Linear, or Circular) or any standard *Brush*, *Pencil*, or *Airbrush*, and tap the *Texture: None · Choose…* row to browse all 24 seamless e-ink textures. Adjust *Scale*, *Strength*, and *Invert texture*—or pick *None (Off)* anytime to return to smooth paint.],
)

#qa(
  "Can I view or annotate this User's Guide in Supernote's built-in Document Reader?",
  [#idx("Supernote Document Reader") Yes! Whenever you open this guide from *Menu → Open User's Guide (PDF)* (at the bottom of the main menu, below *Settings*) or tap *Save PDF* in the viewer bar, Monopainter saves an up-to-date copy to `Document/Monopainter/Monopainter_Users_Guide.pdf`. Open Supernote's *Files → Document → Monopainter* anytime to read, bookmark, or scribble handwritten notes on it.],
)

#qa(
  [Can I share `.mpaint` sketchbooks between my Manta and Nomad?],
  [#idx("Sharing between tablets") Yes. Copy any `.mpaint` file between `Document/Monopainter/` on your Manta and Nomad (via USB or Supernote Cloud). Every page, layer, mask, and paper texture opens faithfully on both tablets.],
)

// ============================================================================
// HYPERLINKED ALPHABETICAL INDEX
// ============================================================================
#part_opener(
  "Reference",
  "Alphabetical Index",
  "Tap any bold page number to jump directly to that topic.",
) <index-page>

#v(2pt)
#render_index()
