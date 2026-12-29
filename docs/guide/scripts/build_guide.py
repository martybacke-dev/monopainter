#!/usr/bin/env python3
"""Compile docs/guide/monopainter_guide.typ to app/src/main/assets/Monopainter_Users_Guide.pdf,
extract clickable hyperlink rects + outline bookmarks to Monopainter_Users_Guide.links.json,
and mirror the PDF to dist/Monopainter_Users_Guide.pdf."""

import json
import shutil
import sys
from pathlib import Path
import typst
import pymupdf

ROOT = Path(__file__).resolve().parents[3]
GUIDE_SRC = ROOT / "docs" / "guide" / "monopainter_guide.typ"
ASSET_PDF = ROOT / "app" / "src" / "main" / "assets" / "Monopainter_Users_Guide.pdf"
ASSET_LINKS = ROOT / "app" / "src" / "main" / "assets" / "Monopainter_Users_Guide.links.json"
DIST_PDF = ROOT / "dist" / "Monopainter_Users_Guide.pdf"


def build() -> None:
    ASSET_PDF.parent.mkdir(parents=True, exist_ok=True)
    DIST_PDF.parent.mkdir(parents=True, exist_ok=True)

    print(f"Compiling {GUIDE_SRC.relative_to(ROOT)} ...")
    typst.compile(str(GUIDE_SRC), output=str(ASSET_PDF), root=str(ROOT / "docs" / "guide"))

    # Inspect with PyMuPDF and extract exact normalized link boxes + outline bookmarks
    doc = pymupdf.open(str(ASSET_PDF))
    toc = doc.get_toc()
    outline = []
    for level, title, page_1based in toc:
        clean_title = " ".join(title.split())
        outline.append({
            "level": int(level),
            "title": clean_title,
            "page": max(0, int(page_1based) - 1),
        })

    links_by_page = {}
    total_links = 0
    for pno in range(doc.page_count):
        page = doc[pno]
        pw, ph = page.rect.width, page.rect.height
        page_links = []
        for lk in page.get_links():
            if lk.get("kind") == pymupdf.LINK_GOTO and "page" in lk and lk["page"] >= 0:
                r = lk["from"]
                page_links.append({
                    "l": round(r.x0 / pw, 4),
                    "t": round(r.y0 / ph, 4),
                    "r": round(r.x1 / pw, 4),
                    "b": round(r.y1 / ph, 4),
                    "page": int(lk["page"]),
                })
                total_links += 1
        if page_links:
            links_by_page[str(pno)] = page_links

    meta = {
        "pages": doc.page_count,
        "outline": outline,
        "links": links_by_page,
    }
    ASSET_LINKS.write_text(json.dumps(meta, separators=(",", ":")), encoding="utf-8")
    shutil.copy2(ASSET_PDF, DIST_PDF)

    size_kb = ASSET_PDF.stat().st_size / 1024
    print(f"Built {ASSET_PDF.relative_to(ROOT)}: {doc.page_count} pages, {size_kb:.1f} KB")
    print(f"Extracted {len(outline)} outline bookmarks and {total_links} clickable internal hyperlinks -> {ASSET_LINKS.name}")
    print(f"Mirrored to {DIST_PDF.relative_to(ROOT)}")
    doc.close()


if __name__ == "__main__":
    build()
