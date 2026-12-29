#!/usr/bin/env python3
"""Convert Android VectorDrawable XML files in app/src/main/res/drawable/ic_*.xml
into pure grayscale SVG files under docs/guide/icons/ for Typst."""

import os
import re
import xml.etree.ElementTree as ET
from pathlib import Path

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
ROOT = Path(__file__).resolve().parents[3]
SRC_DIR = ROOT / "app" / "src" / "main" / "res" / "drawable"
OUT_DIR = ROOT / "docs" / "guide" / "icons"


def android_color_to_svg(val: str | None) -> str | None:
    if not val:
        return None
    val = val.strip()
    if val in ("#00000000", "@android:color/transparent", "none"):
        return "none"
    # Strip leading alpha if #AARRGGBB
    m = re.match(r"^#([0-9a-fA-F]{2})([0-9a-fA-F]{6})$", val)
    if m:
        alpha = int(m.group(1), 16)
        if alpha == 0:
            return "none"
        return "#" + m.group(2).lower()
    return val.lower()


def convert_one(xml_path: Path, svg_path: Path) -> None:
    tree = ET.parse(xml_path)
    root = tree.getroot()
    if root.tag != "vector":
        return
    vw = root.attrib.get(ANDROID_NS + "viewportWidth", "24")
    vh = root.attrib.get(ANDROID_NS + "viewportHeight", "24")

    parts = [
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {vw} {vh}" width="24" height="24">'
    ]

    def emit_children(parent):
        for child in parent:
            if child.tag == "group":
                transforms = []
                tx = float(child.attrib.get(ANDROID_NS + "translateX", "0"))
                ty = float(child.attrib.get(ANDROID_NS + "translateY", "0"))
                rot = float(child.attrib.get(ANDROID_NS + "rotation", "0"))
                px = float(child.attrib.get(ANDROID_NS + "pivotX", "0"))
                py = float(child.attrib.get(ANDROID_NS + "pivotY", "0"))
                sx = float(child.attrib.get(ANDROID_NS + "scaleX", "1"))
                sy = float(child.attrib.get(ANDROID_NS + "scaleY", "1"))
                if tx != 0 or ty != 0:
                    transforms.append(f"translate({tx},{ty})")
                if rot != 0:
                    transforms.append(f"rotate({rot},{px},{py})")
                if sx != 1 or sy != 1:
                    transforms.append(f"translate({px},{py}) scale({sx},{sy}) translate({-px},{-py})")
                t_attr = f' transform="{" ".join(transforms)}"' if transforms else ""
                parts.append(f"  <g{t_attr}>")
                emit_children(child)
                parts.append("  </g>")
            elif child.tag == "path":
                d = child.attrib.get(ANDROID_NS + "pathData", "")
                fill = android_color_to_svg(child.attrib.get(ANDROID_NS + "fillColor")) or "none"
                stroke = android_color_to_svg(child.attrib.get(ANDROID_NS + "strokeColor"))
                sw = child.attrib.get(ANDROID_NS + "strokeWidth")
                cap = child.attrib.get(ANDROID_NS + "strokeLineCap")
                join = child.attrib.get(ANDROID_NS + "strokeLineJoin")
                fill_type = child.attrib.get(ANDROID_NS + "fillType")
                attrs = [f'd="{d}"', f'fill="{fill}"']
                if fill_type and fill_type.lower() == "evenodd":
                    attrs.append('fill-rule="evenodd"')
                if stroke and stroke != "none":
                    attrs.append(f'stroke="{stroke}"')
                if sw:
                    attrs.append(f'stroke-width="{sw}"')
                if cap:
                    attrs.append(f'stroke-linecap="{cap}"')
                if join:
                    attrs.append(f'stroke-linejoin="{join}"')
                parts.append(f'  <path {" ".join(attrs)}/>')

    emit_children(root)
    parts.append("</svg>\n")
    svg_path.write_text("\n".join(parts), encoding="utf-8")


def main() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    count = 0
    for xml_path in sorted(SRC_DIR.glob("ic_*.xml")):
        svg_path = OUT_DIR / (xml_path.stem + ".svg")
        convert_one(xml_path, svg_path)
        count += 1
    print(f"Converted {count} icons to {OUT_DIR}")


if __name__ == "__main__":
    main()
