#!/usr/bin/env python3
"""Generate crisp pure-grayscale editorial SVG diagrams for the Monopainter User's Guide."""

import math
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
OUT = ROOT / "docs" / "guide" / "diagrams"

FONT = "DejaVu Sans, Arial, Helvetica, sans-serif"


def svg_wrap(w: int, h: int, body: str) -> str:
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}" '
        f'width="{w}" height="{h}" font-family="{FONT}">\n'
        f'  <defs>\n'
        f'    <marker id="arr" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse">\n'
        f'      <path d="M 1 1 L 9 5 L 1 9 z" fill="#000"/>\n'
        f'    </marker>\n'
        f'    <pattern id="hatch" width="8" height="8" patternUnits="userSpaceOnUse" patternTransform="rotate(45)">\n'
        f'      <line x1="0" y1="0" x2="0" y2="8" stroke="#333" stroke-width="1.6"/>\n'
        f'    </pattern>\n'
        f'    <pattern id="dots" width="6" height="6" patternUnits="userSpaceOnUse">\n'
        f'      <circle cx="2" cy="2" r="1.1" fill="#555"/>\n'
        f'      <circle cx="5" cy="5" r="1.1" fill="#555"/>\n'
        f'    </pattern>\n'
        f'  </defs>\n'
        f'{body}\n'
        f'</svg>\n'
    )


def diagram_manta_vs_nomad() -> str:
    # Proportional 3:4 tablets: Manta 10.7" (h=220, w=165), Nomad 7.8" (h=160, w=120)
    body = """
  <rect x="0" y="0" width="560" height="260" fill="#fff"/>
  <!-- Manta -->
  <g transform="translate(36,14)">
    <rect x="0" y="0" width="166" height="218" rx="12" fill="#f2f2f2" stroke="#000" stroke-width="2"/>
    <rect x="10" y="10" width="146" height="194" rx="2" fill="#fff" stroke="#000" stroke-width="1.2"/>
    <!-- Header bar -->
    <rect x="10" y="10" width="146" height="14" fill="#e6e6e6" stroke="#000" stroke-width="0.9"/>
    <rect x="44" y="13" width="62" height="8" fill="#666"/>
    <text x="132" y="20" font-size="6.5" font-weight="bold" text-anchor="middle">1 / 3  Page</text>
    <!-- Side toolbar with 6 brush slots -->
    <rect x="10" y="24" width="16" height="180" fill="#f5f5f5" stroke="#000" stroke-width="0.9"/>
    <g fill="#fff" stroke="#000" stroke-width="0.7">
      <rect x="12" y="27" width="12" height="12" fill="#222"/>
      <rect x="12" y="41" width="12" height="12"/>
      <rect x="12" y="55" width="12" height="12"/>
      <rect x="12" y="69" width="12" height="12"/>
      <rect x="12" y="83" width="12" height="12"/>
      <rect x="12" y="97" width="12" height="12"/>
      <line x1="12" y1="113" x2="24" y2="113" stroke="#888"/>
      <rect x="12" y="116" width="12" height="10"/>
      <rect x="12" y="128" width="12" height="10"/>
      <rect x="12" y="140" width="12" height="10"/>
    </g>
    <!-- Canvas artwork sketch hint -->
    <path d="M 48 152 Q 86 70 132 146" fill="none" stroke="#333" stroke-width="1.6"/>
    <circle cx="96" cy="94" r="18" fill="url(#dots)" stroke="#000" stroke-width="1"/>
    <text x="83" y="236" font-size="11.5" font-weight="bold" text-anchor="middle">Supernote Manta (10.7")</text>
  </g>

  <!-- Specs middle column -->
  <g transform="translate(218,38)" font-size="9.5" fill="#111">
    <rect x="0" y="0" width="152" height="168" rx="6" fill="#f7f7f7" stroke="#000" stroke-width="1.1"/>
    <text x="76" y="20" font-size="10.5" font-weight="bold" text-anchor="middle">Shared 3:4 · 300 PPI</text>
    <line x1="10" y1="28" x2="142" y2="28" stroke="#bbb" stroke-width="1"/>
    <text x="12" y="46" font-weight="bold">Manta</text>
    <text x="12" y="60">• 1920 × 2560 px panel</text>
    <text x="12" y="73">• 6 default brush slots</text>
    <text x="12" y="86">• Expanded Page menu</text>
    <text x="12" y="99">• Nomad Simulation Mode</text>
    <line x1="10" y1="109" x2="142" y2="109" stroke="#ccc" stroke-width="1"/>
    <text x="12" y="125" font-weight="bold">Nomad</text>
    <text x="12" y="139">• 1404 × 1872 px panel</text>
    <text x="12" y="152">• 4 default brush slots</text>
    <text x="12" y="164">• Compact Pages drawer</text>
  </g>

  <!-- Nomad -->
  <g transform="translate(396,72)">
    <rect x="0" y="0" width="124" height="160" rx="10" fill="#f2f2f2" stroke="#000" stroke-width="2"/>
    <rect x="8" y="8" width="108" height="142" rx="2" fill="#fff" stroke="#000" stroke-width="1.2"/>
    <!-- Header bar -->
    <rect x="8" y="8" width="108" height="13" fill="#e6e6e6" stroke="#000" stroke-width="0.9"/>
    <rect x="34" y="11" width="44" height="7" fill="#666"/>
    <text x="98" y="17" font-size="5.8" font-weight="bold" text-anchor="middle">Pages</text>
    <!-- Side toolbar with 4 brush slots -->
    <rect x="8" y="21" width="15" height="129" fill="#f5f5f5" stroke="#000" stroke-width="0.9"/>
    <g fill="#fff" stroke="#000" stroke-width="0.7">
      <rect x="10" y="24" width="11" height="11" fill="#222"/>
      <rect x="10" y="37" width="11" height="11"/>
      <rect x="10" y="50" width="11" height="11"/>
      <rect x="10" y="63" width="11" height="11"/>
      <line x1="10" y1="78" x2="21" y2="78" stroke="#888"/>
      <rect x="10" y="81" width="11" height="10"/>
      <rect x="10" y="93" width="11" height="10"/>
    </g>
    <path d="M 38 114 Q 68 58 100 110" fill="none" stroke="#333" stroke-width="1.5"/>
    <circle cx="74" cy="74" r="14" fill="url(#dots)" stroke="#000" stroke-width="1"/>
    <text x="62" y="178" font-size="11.5" font-weight="bold" text-anchor="middle">Supernote Nomad (7.8")</text>
  </g>
"""
    return svg_wrap(560, 260, body)


def diagram_gestures_multifinger() -> str:
    body = """
  <rect x="0" y="0" width="560" height="295" fill="#fff"/>
  <!-- Card 1: 2-finger tap Undo -->
  <g transform="translate(8,8)">
    <rect x="0" y="0" width="130" height="150" rx="8" fill="#fafafa" stroke="#000" stroke-width="1.3"/>
    <text x="65" y="20" font-size="10.5" font-weight="bold" text-anchor="middle">2-Finger Tap</text>
    <circle cx="48" cy="68" r="16" fill="none" stroke="#888" stroke-width="1.2" stroke-dasharray="3 2"/>
    <circle cx="82" cy="68" r="16" fill="none" stroke="#888" stroke-width="1.2" stroke-dasharray="3 2"/>
    <circle cx="48" cy="68" r="9" fill="#000"/>
    <circle cx="82" cy="68" r="9" fill="#000"/>
    <text x="48" y="71.5" font-size="9" fill="#fff" font-weight="bold" text-anchor="middle">1</text>
    <text x="82" y="71.5" font-size="9" fill="#fff" font-weight="bold" text-anchor="middle">2</text>
    <line x1="12" y1="104" x2="118" y2="104" stroke="#ccc"/>
    <text x="65" y="122" font-size="10.5" font-weight="bold" text-anchor="middle">Undo</text>
    <text x="65" y="137" font-size="8.5" fill="#444" text-anchor="middle">Quick tap anywhere</text>
  </g>

  <!-- Card 2: 3-finger tap Redo -->
  <g transform="translate(146,8)">
    <rect x="0" y="0" width="130" height="150" rx="8" fill="#fafafa" stroke="#000" stroke-width="1.3"/>
    <text x="65" y="20" font-size="10.5" font-weight="bold" text-anchor="middle">3-Finger Tap</text>
    <circle cx="34" cy="70" r="13" fill="none" stroke="#888" stroke-width="1.2" stroke-dasharray="3 2"/>
    <circle cx="65" cy="62" r="13" fill="none" stroke="#888" stroke-width="1.2" stroke-dasharray="3 2"/>
    <circle cx="96" cy="70" r="13" fill="none" stroke="#888" stroke-width="1.2" stroke-dasharray="3 2"/>
    <circle cx="34" cy="70" r="8.5" fill="#000"/>
    <circle cx="65" cy="62" r="8.5" fill="#000"/>
    <circle cx="96" cy="70" r="8.5" fill="#000"/>
    <text x="34" y="73" font-size="8.5" fill="#fff" font-weight="bold" text-anchor="middle">1</text>
    <text x="65" y="65" font-size="8.5" fill="#fff" font-weight="bold" text-anchor="middle">2</text>
    <text x="96" y="73" font-size="8.5" fill="#fff" font-weight="bold" text-anchor="middle">3</text>
    <line x1="12" y1="104" x2="118" y2="104" stroke="#ccc"/>
    <text x="65" y="122" font-size="10.5" font-weight="bold" text-anchor="middle">Redo</text>
    <text x="65" y="137" font-size="8.5" fill="#444" text-anchor="middle">Quick tap anywhere</text>
  </g>

  <!-- Card 3: 2-finger hold + pen drag -->
  <g transform="translate(284,8)">
    <rect x="0" y="0" width="130" height="150" rx="8" fill="#fafafa" stroke="#000" stroke-width="1.3"/>
    <text x="65" y="20" font-size="10" font-weight="bold" text-anchor="middle">2-Finger Hold + Pen</text>
    <circle cx="30" cy="60" r="8" fill="#000"/>
    <circle cx="50" cy="60" r="8" fill="#000"/>
    <text x="40" y="80" font-size="7.5" fill="#444" text-anchor="middle">hold 0.3s</text>
    <line x1="68" y1="60" x2="118" y2="60" stroke="#000" stroke-width="1.8" marker-start="url(#arr)" marker-end="url(#arr)"/>
    <circle cx="93" cy="60" r="14" fill="none" stroke="#000" stroke-width="1.3" stroke-dasharray="3 2"/>
    <text x="93" y="87" font-size="7.5" font-weight="bold" text-anchor="middle">drag pen</text>
    <line x1="12" y1="104" x2="118" y2="104" stroke="#ccc"/>
    <text x="65" y="120" font-size="9.5" font-weight="bold" text-anchor="middle">Max Size / Nib Angle</text>
    <text x="65" y="134" font-size="8" fill="#444" text-anchor="middle">Tap readout for keypad</text>
  </g>

  <!-- Card 4: 3-finger hold + pen drag -->
  <g transform="translate(422,8)">
    <rect x="0" y="0" width="130" height="150" rx="8" fill="#fafafa" stroke="#000" stroke-width="1.3"/>
    <text x="65" y="20" font-size="10" font-weight="bold" text-anchor="middle">3-Finger Hold + Pen</text>
    <circle cx="24" cy="62" r="7" fill="#000"/>
    <circle cx="40" cy="54" r="7" fill="#000"/>
    <circle cx="56" cy="62" r="7" fill="#000"/>
    <text x="40" y="80" font-size="7.5" fill="#444" text-anchor="middle">hold 0.3s</text>
    <line x1="72" y1="60" x2="118" y2="60" stroke="#000" stroke-width="1.8" marker-start="url(#arr)" marker-end="url(#arr)"/>
    <circle cx="95" cy="60" r="7" fill="none" stroke="#000" stroke-width="1.3"/>
    <text x="95" y="87" font-size="7.5" font-weight="bold" text-anchor="middle">drag pen</text>
    <line x1="12" y1="104" x2="118" y2="104" stroke="#ccc"/>
    <text x="65" y="120" font-size="9.5" font-weight="bold" text-anchor="middle">Min Size</text>
    <text x="65" y="134" font-size="8" fill="#444" text-anchor="middle">Fine-tune light pressure</text>
  </g>

  <!-- Bottom wide card: Pinch Zoom, Pan & Free Rotation -->
  <g transform="translate(8,170)">
    <rect x="0" y="0" width="544" height="116" rx="8" fill="#f4f4f4" stroke="#000" stroke-width="1.3"/>
    <text x="16" y="22" font-size="11" font-weight="bold">Two-Finger Canvas Navigation (when Zoom is Unlocked)</text>
    <!-- Pinch -->
    <g transform="translate(20,34)">
      <circle cx="22" cy="48" r="8" fill="#000"/>
      <circle cx="88" cy="18" r="8" fill="#000"/>
      <line x1="34" y1="42" x2="76" y2="24" stroke="#000" stroke-width="1.6" marker-start="url(#arr)" marker-end="url(#arr)"/>
      <text x="55" y="72" font-size="9" font-weight="bold" text-anchor="middle">Pinch Zoom (up to 800%)</text>
    </g>
    <!-- Pan -->
    <g transform="translate(200,34)">
      <circle cx="32" cy="42" r="8" fill="#000"/>
      <circle cx="52" cy="42" r="8" fill="#000"/>
      <line x1="42" y1="30" x2="96" y2="18" stroke="#000" stroke-width="1.6" marker-end="url(#arr)"/>
      <text x="62" y="72" font-size="9" font-weight="bold" text-anchor="middle">2-Finger Drag to Pan</text>
    </g>
    <!-- Twist rotate -->
    <g transform="translate(380,34)">
      <circle cx="38" cy="34" r="24" fill="none" stroke="#888" stroke-width="1.1" stroke-dasharray="3 2"/>
      <circle cx="18" cy="44" r="7.5" fill="#000"/>
      <circle cx="58" cy="24" r="7.5" fill="#000"/>
      <path d="M 24 16 A 24 24 0 0 1 56 14" fill="none" stroke="#000" stroke-width="1.6" marker-end="url(#arr)"/>
      <text x="66" y="72" font-size="9" font-weight="bold" text-anchor="middle">Twist to Rotate (snaps ±4°)</text>
    </g>
  </g>
"""
    return svg_wrap(560, 295, body)


def diagram_gestures_swipes() -> str:
    body = """
  <rect x="0" y="0" width="560" height="220" fill="#fff"/>
  <!-- Panel 1: Edge swipes -->
  <g transform="translate(12,10)">
    <rect x="0" y="0" width="166" height="198" rx="8" fill="#fafafa" stroke="#000" stroke-width="1.3"/>
    <text x="83" y="19" font-size="10.5" font-weight="bold" text-anchor="middle">Edge Swipes (Toggle Bars)</text>
    <!-- Mini tablet -->
    <rect x="28" y="28" width="110" height="132" rx="4" fill="#fff" stroke="#000" stroke-width="1.4"/>
    <rect x="28" y="28" width="110" height="14" fill="#ddd" stroke="#000" stroke-width="0.9"/>
    <rect x="28" y="42" width="16" height="118" fill="#ddd" stroke="#000" stroke-width="0.9"/>
    <!-- Swipe up to top edge -->
    <circle cx="88" cy="88" r="5" fill="#000"/>
    <line x1="88" y1="82" x2="88" y2="36" stroke="#000" stroke-width="1.8" marker-end="url(#arr)"/>
    <!-- Swipe left to toolbar edge -->
    <circle cx="96" cy="118" r="5" fill="#000"/>
    <line x1="90" y1="118" x2="36" y2="118" stroke="#000" stroke-width="1.8" marker-end="url(#arr)"/>
    <text x="83" y="176" font-size="8.3" fill="#333" text-anchor="middle">Swipe off edge to hide/show</text>
    <text x="83" y="188" font-size="8.3" fill="#333" text-anchor="middle">each bar independently</text>
  </g>

  <!-- Panel 2: Corner swipe -->
  <g transform="translate(197,10)">
    <rect x="0" y="0" width="166" height="198" rx="8" fill="#fafafa" stroke="#000" stroke-width="1.3"/>
    <text x="83" y="19" font-size="10.5" font-weight="bold" text-anchor="middle">Corner Diagonal Swipe</text>
    <rect x="28" y="28" width="110" height="132" rx="4" fill="#fff" stroke="#000" stroke-width="1.4"/>
    <rect x="28" y="28" width="110" height="14" fill="#e6e6e6" stroke="#000" stroke-width="0.9"/>
    <rect x="28" y="42" width="16" height="118" fill="#e6e6e6" stroke="#000" stroke-width="0.9"/>
    <!-- Diagonal arrow to/from upper corner -->
    <circle cx="88" cy="106" r="5" fill="#000"/>
    <line x1="84" y1="102" x2="36" y2="38" stroke="#000" stroke-width="1.8" marker-end="url(#arr)"/>
    <line x1="46" y1="42" x2="94" y2="106" stroke="#555" stroke-width="1.4" stroke-dasharray="3 2" marker-end="url(#arr)"/>
    <text x="83" y="176" font-size="8.3" fill="#333" text-anchor="middle">Up to corner: hide both bars</text>
    <text x="83" y="188" font-size="8.3" fill="#333" text-anchor="middle">Down from corner: restore all</text>
  </g>

  <!-- Panel 3: Page turn swipe -->
  <g transform="translate(382,10)">
    <rect x="0" y="0" width="166" height="198" rx="8" fill="#fafafa" stroke="#000" stroke-width="1.3"/>
    <text x="83" y="19" font-size="10.5" font-weight="bold" text-anchor="middle">Book Page-Turn Swipes</text>
    <rect x="28" y="28" width="110" height="132" rx="4" fill="#fff" stroke="#000" stroke-width="1.4"/>
    <!-- Next page swipe (right -> left) -->
    <circle cx="122" cy="72" r="5" fill="#000"/>
    <line x1="116" y1="72" x2="48" y2="72" stroke="#000" stroke-width="1.8" marker-end="url(#arr)"/>
    <text x="83" y="62" font-size="8" font-weight="bold" text-anchor="middle">Next / New Page</text>
    <!-- Prev page swipe (left -> right) -->
    <circle cx="44" cy="122" r="5" fill="#000"/>
    <line x1="50" y1="122" x2="118" y2="122" stroke="#000" stroke-width="1.8" marker-end="url(#arr)"/>
    <text x="83" y="112" font-size="8" font-weight="bold" text-anchor="middle">Previous Page</text>
    <text x="83" y="176" font-size="8.3" fill="#333" text-anchor="middle">Long 1-finger swipe across</text>
    <text x="83" y="188" font-size="8.3" fill="#333" text-anchor="middle">canvas turns sketchbook pages</text>
  </g>
"""
    return svg_wrap(560, 220, body)


def diagram_pen_pressure_tilt() -> str:
    # Build accurate curves for p^1 (0%), p^2 (50%), p^4 (100%)
    def curve_pts(exp: float) -> str:
        pts = []
        for i in range(41):
            t = i / 40.0
            x = 46 + t * 185
            y = 170 - (t ** exp) * 124
            pts.append(f"{x:.1f},{y:.1f}")
        return " ".join(pts)

    c0 = curve_pts(1.0)
    c50 = curve_pts(2.0)
    c100 = curve_pts(4.0)

    body = f"""
  <rect x="0" y="0" width="560" height="215" fill="#fff"/>
  <!-- Left: Pressure Response Curves -->
  <g transform="translate(8,8)">
    <rect x="0" y="0" width="268" height="198" rx="8" fill="#fafafa" stroke="#000" stroke-width="1.2"/>
    <text x="134" y="20" font-size="10.5" font-weight="bold" text-anchor="middle">Pressure Response Curves</text>
    <!-- Axes -->
    <line x1="46" y1="170" x2="236" y2="170" stroke="#000" stroke-width="1.3" marker-end="url(#arr)"/>
    <line x1="46" y1="170" x2="46" y2="40" stroke="#000" stroke-width="1.3" marker-end="url(#arr)"/>
    <text x="140" y="188" font-size="8.5" text-anchor="middle">Stylus Pressure (light → firm)</text>
    <text x="22" y="108" font-size="8.5" text-anchor="middle" transform="rotate(-90 22 108)">Stroke Size (Min → Max)</text>
    <!-- Curves -->
    <polyline points="{c0}" fill="none" stroke="#666" stroke-width="1.6" stroke-dasharray="4 3"/>
    <polyline points="{c50}" fill="none" stroke="#000" stroke-width="2.2"/>
    <polyline points="{c100}" fill="none" stroke="#000" stroke-width="1.5" stroke-dasharray="2 2"/>
    <!-- Labels -->
    <text x="80" y="92" font-size="8" fill="#444">0% Light (linear)</text>
    <text x="150" y="138" font-size="8.2" font-weight="bold">50% Balanced</text>
    <text x="166" y="164" font-size="8" fill="#222">100% Firm</text>
  </g>

  <!-- Right: Tilt Physics -->
  <g transform="translate(284,8)">
    <rect x="0" y="0" width="268" height="198" rx="8" fill="#fafafa" stroke="#000" stroke-width="1.2"/>
    <text x="134" y="20" font-size="10.5" font-weight="bold" text-anchor="middle">Stylus Tilt: Upright vs. Leaning</text>
    <!-- Paper line -->
    <line x1="20" y1="138" x2="248" y2="138" stroke="#000" stroke-width="1.4"/>
    <!-- Upright stylus -->
    <g transform="translate(68,138)">
      <polygon points="0,0 -4,-14 4,-14" fill="#000"/>
      <rect x="-4" y="-82" width="8" height="68" rx="2" fill="#e0e0e0" stroke="#000" stroke-width="1.2"/>
      <ellipse cx="0" cy="12" rx="4" ry="2.2" fill="#000"/>
      <text x="0" y="30" font-size="8.5" font-weight="bold" text-anchor="middle">Upright</text>
      <text x="0" y="42" font-size="7.8" fill="#444" text-anchor="middle">Fine crisp line</text>
    </g>
    <!-- Leaning stylus -->
    <g transform="translate(178,138)">
      <g transform="rotate(42)">
        <polygon points="0,0 -4,-14 4,-14" fill="#000"/>
        <rect x="-4" y="-82" width="8" height="68" rx="2" fill="#e0e0e0" stroke="#000" stroke-width="1.2"/>
      </g>
      <!-- Angle arc -->
      <path d="M 0,-42 A 42,42 0 0,1 28,-31" fill="none" stroke="#555" stroke-width="1.1" stroke-dasharray="2 2"/>
      <text x="16" y="-44" font-size="7.5" fill="#444">tilt</text>
      <!-- Broad shaded stroke -->
      <ellipse cx="6" cy="12" rx="26" ry="5" fill="url(#dots)" stroke="#000" stroke-width="1"/>
      <text x="6" y="30" font-size="8.5" font-weight="bold" text-anchor="middle">Leaning Side</text>
      <text x="6" y="42" font-size="7.8" fill="#444" text-anchor="middle">Broad shade / turns flat nib</text>
    </g>
  </g>
"""
    return svg_wrap(560, 215, body)


def diagram_layer_stack_mask() -> str:
    # Clean exploded isometric planes
    def plane(y: int, fill: str, stroke: str = "#000", dash: str = "") -> str:
        da = f' stroke-dasharray="{dash}"' if dash else ""
        return f'<polygon points="75,{y} 295,{y-28} 385,{y+12} 165,{y+40}" fill="{fill}" stroke="{stroke}" stroke-width="1.4"{da}/>'

    body = f"""
  <rect x="0" y="0" width="560" height="236" fill="#fff"/>
  <!-- Base Paper -->
  {plane(184, "#efefef", "#000")}
  <text x="405" y="196" font-size="9.5" font-weight="bold">Paper &amp; Paper Texture</text>
  <text x="405" y="209" font-size="8" fill="#444">Cold-press, Rough, Canvas, Laid</text>
  <line x1="365" y1="196" x2="398" y2="196" stroke="#666" stroke-width="1"/>

  <!-- Layer 1 -->
  {plane(142, "#ffffff", "#000")}
  <path d="M 165,158 Q 225,134 290,152" fill="none" stroke="#000" stroke-width="2"/>
  <text x="405" y="154" font-size="9.5" font-weight="bold">Layer 1 · Linework (100%)</text>
  <text x="405" y="167" font-size="8" fill="#444">Crisp ink &amp; pencil structure</text>
  <line x1="365" y1="154" x2="398" y2="154" stroke="#666" stroke-width="1"/>

  <!-- Layer 2 -->
  {plane(100, "#f9f9f9", "#000")}
  <ellipse cx="228" cy="108" rx="46" ry="12" fill="url(#dots)" stroke="#555" stroke-width="0.9"/>
  <text x="405" y="112" font-size="9.5" font-weight="bold">Layer 2 · Shading (60%)</text>
  <text x="405" y="125" font-size="8" fill="#444">Adjustable opacity (up to 8 layers)</text>
  <line x1="365" y1="112" x2="398" y2="112" stroke="#666" stroke-width="1"/>

  <!-- Masking Fluid stencil -->
  {plane(52, "#ffffff", "#000", "5 3")}
  <polygon points="185,56 268,45 292,62 208,73" fill="url(#hatch)" stroke="#000" stroke-width="1.2"/>
  <text x="405" y="64" font-size="9.5" font-weight="bold">Masking Fluid (Page-Wide)</text>
  <text x="405" y="77" font-size="8" fill="#444">Shields all layers from paint,</text>
  <text x="405" y="88" font-size="8" fill="#444">erasing &amp; wet bleed; peel anytime</text>
  <line x1="365" y1="64" x2="398" y2="64" stroke="#666" stroke-width="1"/>

  <!-- Vertical alignment guide -->
  <line x1="230" y1="60" x2="230" y2="195" stroke="#888" stroke-width="0.9" stroke-dasharray="2 3"/>
"""
    return svg_wrap(560, 236, body)


def diagram_medium_modes() -> str:
    body = """
  <rect x="0" y="0" width="560" height="175" fill="#fff"/>
  <!-- 1: Opaque -->
  <g transform="translate(6,8)">
    <rect x="0" y="0" width="130" height="158" rx="7" fill="#fafafa" stroke="#000" stroke-width="1.2"/>
    <text x="65" y="19" font-size="10" font-weight="bold" text-anchor="middle">Opaque Paint</text>
    <rect x="18" y="32" width="60" height="44" fill="#333"/>
    <rect x="48" y="50" width="62" height="42" fill="#d0d0d0" stroke="#000" stroke-width="1.2"/>
    <text x="65" y="114" font-size="8" fill="#222" text-anchor="middle">Covers strokes beneath</text>
    <text x="65" y="126" font-size="8" fill="#222" text-anchor="middle">solidly; light gray &amp; white</text>
    <text x="65" y="138" font-size="8" fill="#222" text-anchor="middle">paint over dark tones.</text>
  </g>
  <!-- 2: Transparent Glaze -->
  <g transform="translate(145,8)">
    <rect x="0" y="0" width="130" height="158" rx="7" fill="#fafafa" stroke="#000" stroke-width="1.2"/>
    <text x="65" y="19" font-size="10" font-weight="bold" text-anchor="middle">Transparent Glaze</text>
    <rect x="18" y="32" width="60" height="44" fill="#999" stroke="#000" stroke-width="0.8"/>
    <rect x="48" y="50" width="62" height="42" fill="#999" stroke="#000" stroke-width="0.8"/>
    <rect x="48" y="50" width="30" height="26" fill="#444"/>
    <text x="65" y="114" font-size="8" fill="#222" text-anchor="middle">Darker marks show through;</text>
    <text x="65" y="126" font-size="8" fill="#222" text-anchor="middle">overlapping passes deepen</text>
    <text x="65" y="138" font-size="8" fill="#222" text-anchor="middle">tone like layered ink wash.</text>
  </g>
  <!-- 3: Oil Paint Mode -->
  <g transform="translate(284,8)">
    <rect x="0" y="0" width="130" height="158" rx="7" fill="#fafafa" stroke="#000" stroke-width="1.2"/>
    <text x="65" y="19" font-size="10" font-weight="bold" text-anchor="middle">Oil Paint Load</text>
    <!-- Stroke fading from black to gray to smudge -->
    <rect x="16" y="42" width="28" height="20" rx="4" fill="#111"/>
    <rect x="42" y="42" width="28" height="20" fill="#666"/>
    <rect x="68" y="42" width="24" height="20" fill="#aaa"/>
    <rect x="90" y="42" width="24" height="20" rx="4" fill="url(#dots)" stroke="#666" stroke-width="0.8"/>
    <text x="26" y="76" font-size="7.2" text-anchor="middle">Full</text>
    <text x="64" y="76" font-size="7.2" text-anchor="middle">Thins</text>
    <text x="102" y="76" font-size="7.2" text-anchor="middle">Smudge</text>
    <line x1="20" y1="88" x2="110" y2="88" stroke="#000" stroke-width="1.2" marker-end="url(#arr)"/>
    <text x="65" y="114" font-size="8" fill="#222" text-anchor="middle">Runs out along stroke, then</text>
    <text x="65" y="126" font-size="8" fill="#222" text-anchor="middle">smudges. Rub color bar or</text>
    <text x="65" y="138" font-size="8" fill="#222" text-anchor="middle">palette swatch to reload.</text>
  </g>
  <!-- 4: Wet Watercolor + Gravity -->
  <g transform="translate(423,8)">
    <rect x="0" y="0" width="130" height="158" rx="7" fill="#fafafa" stroke="#000" stroke-width="1.2"/>
    <text x="65" y="19" font-size="10" font-weight="bold" text-anchor="middle">Wet Watercolor</text>
    <path d="M 30,42 C 25,68 48,86 66,88 C 88,90 105,72 98,46 C 92,32 36,30 30,42 Z" fill="url(#dots)" stroke="#000" stroke-width="1.2"/>
    <path d="M 46,78 C 56,88 78,88 88,76" fill="none" stroke="#222" stroke-width="2.5"/>
    <line x1="65" y1="38" x2="65" y2="78" stroke="#000" stroke-width="1.6" marker-end="url(#arr)"/>
    <rect x="72" y="54" width="38" height="12" rx="2" fill="#fff"/>
    <text x="91" y="63" font-size="7.5" font-weight="bold" text-anchor="middle">gravity</text>
    <text x="65" y="114" font-size="8" fill="#222" text-anchor="middle">Flows, lifts &amp; pools downhill</text>
    <text x="65" y="126" font-size="8" fill="#222" text-anchor="middle">after pen-up. Tap rippling</text>
    <text x="65" y="138" font-size="8" fill="#222" text-anchor="middle">droplet to dry instantly.</text>
  </g>
"""
    return svg_wrap(560, 175, body)


def diagram_floating_handles() -> str:
    body = """
  <rect x="0" y="0" width="560" height="205" fill="#fff"/>
  <!-- Left: Box / Lasso / Image handles -->
  <g transform="translate(10,8)">
    <rect x="0" y="0" width="290" height="188" rx="8" fill="#fafafa" stroke="#000" stroke-width="1.2"/>
    <text x="145" y="20" font-size="10.5" font-weight="bold" text-anchor="middle">Box Shapes, Lasso &amp; Imported Images</text>
    <!-- Rotation knob -->
    <line x1="125" y1="70" x2="125" y2="44" stroke="#000" stroke-width="1.4"/>
    <circle cx="125" cy="40" r="7" fill="#fff" stroke="#000" stroke-width="1.8"/>
    <text x="140" y="43" font-size="8.2" font-weight="bold">Rotate knob (snaps 90° ±4°)</text>
    <!-- Dashed frame -->
    <rect x="65" y="70" width="120" height="78" fill="#fff" stroke="#000" stroke-width="1.3" stroke-dasharray="4 3"/>
    <!-- Star inside -->
    <polygon points="125,80 134,102 158,104 139,118 145,140 125,127 105,140 111,118 92,104 116,102" fill="#e0e0e0" stroke="#000" stroke-width="1.5"/>
    <!-- Corner scale dots -->
    <circle cx="65" cy="70" r="5" fill="#000"/>
    <circle cx="185" cy="70" r="5" fill="#000"/>
    <circle cx="65" cy="148" r="5" fill="#000"/>
    <circle cx="185" cy="148" r="5" fill="#000"/>
    <!-- Callouts -->
    <text x="195" y="73" font-size="8.2">Corner dot:</text>
    <text x="195" y="84" font-size="8.2">Drag to resize</text>
    <text x="195" y="114" font-size="8.2">Drag inside:</text>
    <text x="195" y="125" font-size="8.2">Move position</text>
    <text x="145" y="174" font-size="8.5" font-weight="bold" text-anchor="middle">Tap outside frame to commit as 1 undo step</text>
  </g>

  <!-- Right: Endpoint Line / Arrow handles -->
  <g transform="translate(310,8)">
    <rect x="0" y="0" width="240" height="188" rx="8" fill="#fafafa" stroke="#000" stroke-width="1.2"/>
    <text x="120" y="20" font-size="10.5" font-weight="bold" text-anchor="middle">Endpoint Lines &amp; Arrows</text>
    <!-- Dashed line + arrow -->
    <line x1="48" y1="132" x2="192" y2="62" stroke="#000" stroke-width="2.4" stroke-dasharray="8 5"/>
    <polyline points="174,59 192,62 183,78" fill="none" stroke="#000" stroke-width="2.2"/>
    <circle cx="48" cy="132" r="6" fill="#fff" stroke="#000" stroke-width="2"/>
    <circle cx="192" cy="62" r="6" fill="#fff" stroke="#000" stroke-width="2"/>
    <text x="48" y="152" font-size="8.2" font-weight="bold" text-anchor="middle">End A</text>
    <text x="192" y="48" font-size="8.2" font-weight="bold" text-anchor="middle">End B</text>
    <text x="132" y="132" font-size="8.2" text-anchor="middle">Drag shaft to move</text>
    <text x="120" y="174" font-size="8.5" fill="#333" text-anchor="middle">Applies to Line, Wave, Arrow &amp; Double Arrow</text>
  </g>
"""
    return svg_wrap(560, 205, body)


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    diagrams = {
        "manta_vs_nomad.svg": diagram_manta_vs_nomad(),
        "gestures_multifinger.svg": diagram_gestures_multifinger(),
        "gestures_swipes.svg": diagram_gestures_swipes(),
        "pen_pressure_tilt.svg": diagram_pen_pressure_tilt(),
        "layer_stack_mask.svg": diagram_layer_stack_mask(),
        "medium_modes.svg": diagram_medium_modes(),
        "floating_handles.svg": diagram_floating_handles(),
    }
    for name, content in diagrams.items():
        (OUT / name).write_text(content, encoding="utf-8")
    print(f"Generated {len(diagrams)} SVG diagrams in {OUT}")


if __name__ == "__main__":
    main()
