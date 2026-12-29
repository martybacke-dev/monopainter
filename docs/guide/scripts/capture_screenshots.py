#!/usr/bin/env python3
"""Capture crisp grayscale UI screenshots from the isolated Monopainter app
running on a connected Supernote Manta via ADB."""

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
    res = subprocess.run(["adb", *args], capture_output=True, check=check)
    return res.stdout


def tap(x: int, y: int, wait: float = 0.8) -> None:
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(wait)


def key_back(wait: float = 0.7) -> None:
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(wait)


def dump_ui() -> ET.Element:
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    xml_bytes = adb("exec-out", "cat", "/sdcard/ui.xml")
    return ET.fromstring(xml_bytes)


def parse_bounds(b: str) -> tuple[int, int, int, int]:
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", b)
    if not m:
        return (0, 0, 0, 0)
    return tuple(int(g) for g in m.groups())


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
        print(f"  WARN: could not find text={text!r} desc={desc!r}")
        return False
    cx, cy = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
    tap(cx, cy, wait)
    return True


def screencap(name: str, crop: tuple[int, int, int, int] | None = None, max_w: int = 1200) -> Path:
    OUT.mkdir(parents=True, exist_ok=True)
    raw = adb("exec-out", "screencap", "-p")
    img = Image.open(io.BytesIO(raw)).convert("L")
    if crop:
        img = img.crop(crop)
    if img.width > max_w:
        new_h = round(img.height * max_w / img.width)
        img = img.resize((max_w, new_h), Image.Resampling.LANCZOS)
    dest = OUT / name
    img.save(dest, format="PNG", optimize=True)
    print(f"Saved {name} ({img.width}x{img.height}, {dest.stat().st_size // 1024} KB)")
    return dest


def main() -> None:
    # Ensure isolated app is in foreground cleanly
    adb("shell", "am", "start", "-n", f"{PKG}/io.github.mpdairy.monopaint.PaintActivity")
    time.sleep(1.5)
    # Dismiss any open popup/dialog
    root = dump_ui()
    if find_node(root, text="Not now"):
        tap_match(text="Not now")

    # 1. Full main workspace
    screencap("01_workspace_full.png", max_w=1080)

    # 2. Brush slot 1 chevron popover
    tap(105, 150, 0.9)
    screencap("02_brush_slot_popover.png", crop=(0, 80, 780, 1080), max_w=780)

    # 3. Browse All Brushes catalog
    if tap_match(text="Browse All Brushes", contains=True, wait=1.3):
        screencap("03_brush_catalog.png", crop=(160, 140, 1760, 2420), max_w=1000)
        key_back()
    else:
        key_back()

    # 4. Brush Attributes panel (slot 1 is already active -> tap center to open)
    tap(50, 150, 0.9)
    screencap("04_brush_attributes.png", crop=(0, 80, 900, 1760), max_w=820)
    key_back()

    # 5. Shapes panel (36 shapes + 7 line styles)
    tap(55, 997, 1.0)
    # Pick Star or Cube so active highlight + header name show nicely
    if tap_match(desc="Cube shape", wait=0.8):
        pass
    screencap("06_shapes_panel.png", crop=(0, 700, 1080, 2320), max_w=900)
    key_back()

    # 6. Layers panel (add a second layer first so stack looks rich)
    tap(55, 1481, 0.9)
    tap_match(desc="Add layer", contains=True, wait=0.7)
    screencap("07_layers_panel.png", crop=(0, 960, 940, 2120), max_w=840)

    # 7. Paper Texture dialog from Layers panel
    if tap_match(text="Paper", contains=True, wait=1.0):
        screencap("08_paper_texture.png", crop=(240, 380, 1680, 2180), max_w=960)
        key_back()
    key_back()

    # 8. Palette Editor
    tap(55, 1708, 0.9)
    screencap("09_palette_editor.png", crop=(0, 1280, 960, 2240), max_w=840)
    key_back()

    # 9. File Menu
    tap(45, 45, 0.8)
    screencap("10_file_menu.png", crop=(0, 0, 720, 1100), max_w=680)

    # 10. Export dialog
    if tap_match(text="Export", contains=True, wait=1.0):
        screencap("11_export_dialog.png", crop=(280, 420, 1640, 2140), max_w=920)
        key_back()

    # 11. Fullscreen layout chooser
    tap(45, 45, 0.7)
    if tap_match(text="Fullscreen", contains=True, wait=0.9):
        screencap("12_fullscreen_dialog.png", crop=(280, 700, 1640, 1860), max_w=920)
        key_back()

    # 12. Supernote Note pen panel (switch slot 1 to Needle-point Pen via Browse All Brushes)
    tap(105, 150, 0.8)
    if tap_match(text="Browse All Brushes", contains=True, wait=1.2):
        # Scroll down to Supernote Note category
        for _ in range(5):
            adb("shell", "input", "swipe", "960", "1900", "960", "500", "250")
            time.sleep(0.4)
            if tap_match(text="Needle-point Pen", contains=True, wait=0.9):
                break
        tap(50, 150, 0.9)
        screencap("05_note_pen_panel.png", crop=(0, 80, 900, 1460), max_w=820)
        key_back()

    print("Screenshot capture complete!")


if __name__ == "__main__":
    main()
