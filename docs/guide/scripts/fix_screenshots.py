#!/usr/bin/env python3
"""Cleanly capture 05_note_pen_panel, 06_shapes_panel, 07_layers_panel, and 09_palette_editor
on the connected Manta using the isolated checks app."""

import io
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[3]
OUT = ROOT / "docs" / "guide" / "screenshots"
PKG = "io.github.mpdairy.monopainter.checks"


def adb(*args: str, check: bool = True) -> bytes:
    return subprocess.run(["adb", *args], capture_output=True, check=check).stdout


def tap(x: int, y: int, wait: float = 0.9) -> None:
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(wait)


def dump_ui() -> ET.Element:
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    return ET.fromstring(adb("exec-out", "cat", "/sdcard/ui.xml"))


def parse_bounds(b: str) -> tuple[int, int, int, int]:
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", b)
    return tuple(int(g) for g in m.groups()) if m else (0, 0, 0, 0)


def find_node(root: ET.Element, *, text: str | None = None, desc: str | None = None, contains: bool = False):
    for n in root.iter("node"):
        t = n.attrib.get("text", "")
        d = n.attrib.get("content-desc", "")
        if text is not None:
            if (text.lower() in t.lower()) if contains else (t.lower() == text.lower()):
                return parse_bounds(n.attrib.get("bounds", ""))
        if desc is not None:
            if (desc.lower() in d.lower()) if contains else (d.lower() == desc.lower()):
                return parse_bounds(n.attrib.get("bounds", ""))
    return None


def tap_match(*, text: str | None = None, desc: str | None = None, contains: bool = False, wait: float = 0.9) -> bool:
    root = dump_ui()
    b = find_node(root, text=text, desc=desc, contains=contains)
    if not b or b == (0, 0, 0, 0):
        print(f"  WARN: not found text={text!r} desc={desc!r}")
        return False
    tap((b[0] + b[2]) // 2, (b[1] + b[3]) // 2, wait)
    return True


def trim_white(img: Image.Image, pad: int = 20, thresh: int = 248) -> Image.Image:
    mask = img.point(lambda p: 255 if p < thresh else 0)
    bbox = mask.getbbox()
    if not bbox:
        return img
    return img.crop((
        max(0, bbox[0] - pad),
        max(0, bbox[1] - pad),
        min(img.width, bbox[2] + pad),
        min(img.height, bbox[3] + pad),
    ))


def capture_region(name: str, region: tuple[int, int, int, int], max_w: int = 1000) -> None:
    raw = adb("exec-out", "screencap", "-p")
    img = Image.open(io.BytesIO(raw)).convert("L").crop(region)
    img = trim_white(img, pad=18)
    if img.width > max_w:
        img = img.resize((max_w, round(img.height * max_w / img.width)), Image.Resampling.LANCZOS)
    dest = OUT / name
    img.save(dest, format="PNG", optimize=True)
    print(f"Saved {name} ({img.width}x{img.height}, {dest.stat().st_size // 1024} KB)")


def main() -> None:
    adb("shell", "am", "force-stop", PKG)
    time.sleep(0.6)
    adb("shell", "am", "start", "-n", f"{PKG}/io.github.mpdairy.monopaint.PaintActivity")
    time.sleep(1.6)
    root = dump_ui()
    if find_node(root, text="Not now"):
        tap_match(text="Not now")

    # 1. Shapes panel: tap Shapes (selects & opens if unchosen, or tap twice if chosen)
    tap_match(desc="Shapes", contains=True, wait=0.8)
    root = dump_ui()
    if not find_node(root, desc="Cube shape"):
        # Already chosen -> tap again to open panel
        tap_match(desc="Tap to select; tap again for settings", contains=False, wait=0.6)
        tap(55, 997, 0.9)
    tap_match(desc="Cube shape", wait=0.7)
    capture_region("06_shapes_panel.png", (0, 620, 1400, 2400), max_w=1050)
    tap_match(desc="Close shapes", wait=0.7)

    # 2. Layers panel: tap Layers, add a 2nd layer, capture full panel
    tap_match(desc="Layers", wait=0.9)
    tap_match(desc="Add layer", contains=True, wait=0.7)
    capture_region("07_layers_panel.png", (0, 600, 1200, 2450), max_w=920)
    tap_match(text="Done", wait=0.7)

    # 3. Palette editor: tap Palette settings
    tap_match(desc="Palette settings", wait=0.9)
    capture_region("09_palette_editor.png", (0, 1100, 1200, 2450), max_w=920)
    tap_match(desc="Close", contains=True, wait=0.7)

    # 4. Supernote Note pen panel: open Slot 1 chevron -> Browse All Brushes -> Supernote Note -> Needle-point Pen
    tap(105, 150, 0.9)
    if tap_match(text="Browse All Brushes", contains=True, wait=1.1):
        if tap_match(text="Supernote Note", contains=True, wait=0.8):
            if tap_match(text="Needle-point Pen", contains=True, wait=0.9):
                # Tap Slot 1 center to open Note pen panel
                tap(50, 150, 0.9)
                capture_region("05_note_pen_panel.png", (0, 94, 1150, 1850), max_w=900)
                tap_match(desc="Close brush", wait=0.7)

    print("Recapture complete!")


if __name__ == "__main__":
    main()
