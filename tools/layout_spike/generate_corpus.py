#!/usr/bin/env python3
"""Generate the committed P0.12 synthetic layout/table/math corpus.

The corpus targets exactly the structures P0.12 has to evaluate: multi-column text, borderless
tables, merged cells and equations. Pages are composed with absolutely positioned HTML so every
element has a known logical rectangle, rendered by headless Chrome with Noto Sans Myanmar, and the
ground-truth boxes are then derived from the rendered ink so they match what an analyzer can see.

Equations are rendered as HTML/CSS (fractions, superscripts, roots) and carry LaTeX ground truth;
they are recognition targets, not recognised by this script. No private documents are used.

Usage:
    python tools/layout_spike/generate_corpus.py

Prerequisites (git-ignored, shared with tools/ocr_bench):
    tools/ocr_bench/.local/fonts/NotoSansMyanmar.ttf
    Chrome installed at the path below

Outputs:
    tools/layout_spike/corpus/*.png
    tools/layout_spike/corpus/metadata.json
"""

from __future__ import annotations

import base64
import html
import json
import pathlib
import subprocess

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent
OCR_LOCAL = ROOT.parent / "ocr_bench" / ".local"
FONT = OCR_LOCAL / "fonts" / "NotoSansMyanmar.ttf"
CHROME = pathlib.Path("C:/Program Files/Google/Chrome/Application/chrome.exe")
LOCAL = ROOT / ".local"
CORPUS = ROOT / "corpus"

PAGE_W = 1000
PAGE_H = 1400

MYANMAR_LINES = [
    "မြန်မာစာသားသည် ဘယ်မှ ညာသို့ ဖတ်ရသည်။",
    "စာမျက်နှာ လက်ရာနှင့် ပုံစံကို ထိန်းသိမ်းသည်။",
    "ကျောင်းသားများသည် စာကြည့်တိုက်တွင် စာဖတ်ကြသည်။",
    "ရွှေကြက်သွန် နှင့် ကြွက်သား ဟင်းလျာ",
    "မြန်မာစာ စာလုံးပေါင်း နှင့် သင်္ကေတများ",
    "ဤစာမျက်နှာကို စက်ဖြင့် ဖန်တီးထားသည်။",
    "စာပိုဒ်တစ်ခုစီတွင် စာကြောင်းများ ပါဝင်သည်။",
    "ဖတ်ရှုရန် အစီအစဉ်ကို ထိန်းသိမ်းထားသည်။",
    "ဇယားကွက်များကို မျဉ်းမပါဘဲ ခွဲခြားသည်။",
    "သီးခြားစီ ဖော်ပြထားသော ညီမျှခြင်းများ",
    "မူရင်းရုပ်ပုံကို ဘယ်သောအခါမှ မပြောင်းလဲပါ။",
    "စက်ဖြင့် ဖန်တီးထားသော စမ်းသပ်ဒေတာ",
    "မြန်မာနှင့် အင်္ဂလိပ် ရောနှောထားသည်။",
    "စာမျက်နှာ အညွှန်းနှင့် ခေါင်းစဉ်များ",
]

ENGLISH_LINES = [
    "Layout analysis recovers structure and reading order.",
    "Borderless tables need column and row projection.",
    "Merged cells break a naive grid reconstruction.",
    "Equations are routed to a separate recognizer.",
    "The original source image is never modified.",
    "Synthetic corpus, no private documents used.",
    "Each paragraph keeps its own line geometry.",
    "Reading order is preserved during analysis.",
    "Tables are separated without grid lines.",
    "Display equations are marked as separate regions.",
    "The source image is never overwritten in place.",
    "Generated data is deterministic and reproducible.",
    "Burmese and English text are mixed on purpose.",
    "Page headers and footers are kept distinct.",
]

TEXT_LINES = [line for pair in zip(MYANMAR_LINES, ENGLISH_LINES) for line in pair]


def font_css() -> str:
    payload = base64.b64encode(FONT.read_bytes()).decode("ascii")
    return (
        "@font-face { font-family: 'NotoMyanmar'; "
        f"src: url(data:font/ttf;base64,{payload}) format('truetype'); }}"
    )


def el(rect, inner: str, css: str = "") -> str:
    x, y, w, h = rect
    return (
        f'<div style="position:absolute;left:{x}px;top:{y}px;width:{w}px;height:{h}px;'
        f'{css}">{inner}</div>'
    )


def lines_block(lines, font_size: int, line_height: int, color: str = "#1b1b1b") -> str:
    return "".join(
        f'<div style="font-size:{font_size}px;line-height:{line_height}px;color:{color};">'
        f'{html.escape(line)}</div>'
        for line in lines
    )


def page_html(elements: list[str]) -> str:
    return f"""<!doctype html>
<html><head><meta charset="utf-8"><style>
{font_css()}
html, body {{ margin: 0; padding: 0; background: #ffffff; width: {PAGE_W}px; height: {PAGE_H}px;
        overflow: hidden; }}
body {{ position: relative; font-family: 'NotoMyanmar', 'Segoe UI', sans-serif;
        -webkit-font-smoothing: antialiased; }}
.math {{ font-family: 'Cambria Math', 'Times New Roman', serif; font-style: italic; }}
.frac {{ display: inline-block; vertical-align: middle; text-align: center; }}
.num {{ display: block; padding: 0 6px; border-bottom: 2px solid #111; }}
.den {{ display: block; padding: 0 6px; }}
</style></head><body>{''.join(elements)}</body></html>"""


def render(filename: str, elements: list[str]) -> Image.Image:
    LOCAL.mkdir(parents=True, exist_ok=True)
    page = LOCAL / f"{filename}.html"
    shot = LOCAL / f"{filename}.png"
    page.write_text(page_html(elements), encoding="utf-8")
    command = [
        str(CHROME),
        "--headless=new",
        "--disable-gpu",
        "--hide-scrollbars",
        "--no-first-run",
        "--no-default-browser-check",
        f"--user-data-dir={LOCAL / 'chrome-profile'}",
        f"--window-size={PAGE_W},{PAGE_H}",
        "--force-device-scale-factor=1",
        "--run-all-compositor-stages-before-draw",
        "--virtual-time-budget=3000",
        f"--screenshot={shot}",
        page.as_uri(),
    ]
    subprocess.run(command, check=True, capture_output=True, timeout=120)
    image = Image.open(shot).convert("RGB")
    if image.size != (PAGE_W, PAGE_H):
        image = image.resize((PAGE_W, PAGE_H), Image.Resampling.NEAREST)
    return image


def ink_bbox(image: Image.Image, rect) -> list[int]:
    x, y, w, h = rect
    crop = image.crop((x, y, x + w, y + h)).convert("L")
    mask = crop.point(lambda value: 255 if value < 140 else 0)
    box = mask.getbbox()
    if box is None:
        return [x, y, w, h]
    left, top, right, bottom = box
    return [x + left, y + top, right - left, bottom - top]


def region(region_id: str, kind: str, rect, image: Image.Image, reading_order: int,
           bbox=None) -> dict:
    return {
        "id": region_id,
        "kind": kind,
        "reading_order": reading_order,
        "bbox": bbox if bbox is not None else ink_bbox(image, rect),
    }


def table_ground_truth(table_id: str, origin, col_widths, row_heights, cells, image) -> dict:
    x0, y0 = origin
    rows, cols = len(row_heights), len(col_widths)
    col_edges = [x0]
    for width in col_widths:
        col_edges.append(col_edges[-1] + width)
    row_edges = [y0]
    for height in row_heights:
        row_edges.append(row_edges[-1] + height)

    pad = 14
    gt_cells = []
    for cell in cells:
        row, col = cell["row"], cell["col"]
        row_span = cell.get("row_span", 1)
        col_span = cell.get("col_span", 1)
        rect = (
            col_edges[col] + pad,
            row_edges[row] + pad,
            col_edges[col + col_span] - col_edges[col] - 2 * pad,
            row_edges[row + row_span] - row_edges[row] - 2 * pad,
        )
        gt_cells.append(
            {
                "row": row,
                "col": col,
                "row_span": row_span,
                "col_span": col_span,
                "bbox": ink_bbox(image, rect),
                "text": cell["text"],
            }
        )

    def column_extent(c: int):
        boxes = [cell["bbox"] for cell in gt_cells if cell["col"] == c]
        return min(b[0] for b in boxes), max(b[0] + b[2] for b in boxes)

    def row_extent(r: int):
        boxes = [cell["bbox"] for cell in gt_cells if cell["row"] == r]
        return min(b[1] for b in boxes), max(b[1] + b[3] for b in boxes)

    column_separators = []
    for c in range(cols - 1):
        _, left_max = column_extent(c)
        right_min, _ = column_extent(c + 1)
        column_separators.append(round((left_max + right_min) / 2, 1))
    row_separators = []
    for r in range(rows - 1):
        _, top_max = row_extent(r)
        bottom_min, _ = row_extent(r + 1)
        row_separators.append(round((top_max + bottom_min) / 2, 1))

    return {
        "id": table_id,
        "bbox": ink_bbox(image, (x0, y0, col_edges[-1] - x0, row_edges[-1] - y0)),
        "rows": rows,
        "columns": cols,
        "column_separators": column_separators,
        "row_separators": row_separators,
        "cells": gt_cells,
    }


def build_single_column():
    heading = (80, 60, 840, 70)
    body = (80, 170, 840, 1040)
    footer = (80, 1280, 840, 40)
    elements = [
        el(heading, '<div style="font-size:42px;line-height:64px;font-weight:700;">'
           "Universal Document Studio</div>"),
        el(body, lines_block(TEXT_LINES[:20], 24, 38)),
        el(footer, lines_block(["Synthetic layout corpus — single column — page 1"], 18, 26,
                               "#666666")),
    ]
    image = render("single_column", elements)
    return image, {
        "id": "single_column",
        "image": "single_column.png",
        "evaluation": "reading_order",
        "layout": "single_column",
        "notes": "control: one text column, no gutter",
        "regions": [
            region("heading", "HEADING", heading, image, 0),
            region("body", "COLUMN", body, image, 1),
            region("footer", "FOOTER", footer, image, 2),
        ],
        "tables": [],
        "equations": [],
    }


def build_two_column():
    heading = (60, 50, 880, 64)
    col1 = (60, 150, 410, 1080)
    col2 = (530, 150, 410, 1080)
    footer = (60, 1270, 880, 40)
    left_lines = TEXT_LINES[:14]
    right_lines = TEXT_LINES[14:]
    right_lines = (right_lines * 2)[:14]
    elements = [
        el(heading, '<div style="font-size:38px;line-height:56px;font-weight:700;">'
           "Two Column Report — နှစ်ကော်လံ</div>"),
        el(col1, lines_block(left_lines, 21, 42)),
        el(col2, lines_block(right_lines, 21, 42)),
        el(footer, lines_block(["Synthetic layout corpus — two column — page 1 of 1"], 18, 26,
                               "#666666")),
    ]
    image = render("two_column", elements)
    return image, {
        "id": "two_column",
        "image": "two_column.png",
        "evaluation": "reading_order",
        "layout": "two_column",
        "notes": "heading over a two-column body with a footer; reading order is column-major",
        "regions": [
            region("heading", "HEADING", heading, image, 0),
            region("col1", "COLUMN", col1, image, 1),
            region("col2", "COLUMN", col2, image, 2),
            region("footer", "FOOTER", footer, image, 3),
        ],
        "tables": [],
        "equations": [],
    }


def build_three_column():
    heading = (50, 40, 900, 60)
    body_top = 130
    body_height = 1100
    width = 270
    gutter = 45
    xs = [50, 50 + width + gutter, 50 + 2 * (width + gutter)]
    cols = [(x, body_top, width, body_height) for x in xs]
    footer = (50, 1270, 900, 40)
    elements = [
        el(heading, '<div style="font-size:36px;line-height:52px;font-weight:700;">'
           "Three Column Layout သုံးကော်လံ</div>"),
    ]
    for index, rect in enumerate(cols):
        lines = (TEXT_LINES[index:] + TEXT_LINES[:index])[:12]
        elements.append(el(rect, lines_block(lines, 19, 40)))
    elements.append(el(footer, lines_block(
        ["Synthetic layout corpus — three column — page 1 of 1"], 18, 26, "#666666")))
    image = render("three_column", elements)
    return image, {
        "id": "three_column",
        "image": "three_column.png",
        "evaluation": "reading_order",
        "layout": "three_column",
        "notes": "three equal columns with 45 px gutters; reading order is column-major",
        "regions": [
            region("heading", "HEADING", heading, image, 0),
            region("col1", "COLUMN", cols[0], image, 1),
            region("col2", "COLUMN", cols[1], image, 2),
            region("col3", "COLUMN", cols[2], image, 3),
            region("footer", "FOOTER", footer, image, 4),
        ],
        "tables": [],
        "equations": [],
    }


def build_table_borderless():
    heading = (60, 50, 880, 60)
    footer = (60, 1290, 880, 40)
    origin = (80, 170)
    col_widths = [210, 210, 210, 210]
    row_heights = [110, 110, 110, 110, 110]
    headers = ["Region", "Q1", "Q2", "Q3"]
    data = [
        ["North", "120", "135", "150"],
        ["South", "90", "105", "118"],
        ["East", "140", "138", "162"],
        ["West", "75", "88", "99"],
    ]
    cells = []
    elements = [
        el(heading, '<div style="font-size:36px;line-height:52px;font-weight:700;">'
           "Regional Sales Summary</div>"),
    ]
    pad = 14
    for c, text in enumerate(headers):
        x = origin[0] + sum(col_widths[:c]) + pad
        y = origin[1] + pad
        w = col_widths[c] - 2 * pad
        h = row_heights[0] - 2 * pad
        elements.append(el((x, y, w, h),
                           f'<div style="font-size:22px;line-height:30px;font-weight:700;'
                           f'white-space:nowrap;">{html.escape(text)}</div>'))
        cells.append({"row": 0, "col": c, "text": text})
    for r, row in enumerate(data, start=1):
        for c, text in enumerate(row):
            x = origin[0] + sum(col_widths[:c]) + pad
            y = origin[1] + sum(row_heights[:r]) + pad
            w = col_widths[c] - 2 * pad
            h = row_heights[r] - 2 * pad
            elements.append(el((x, y, w, h),
                               f'<div style="font-size:21px;line-height:30px;'
                               f'white-space:nowrap;">{html.escape(text)}</div>'))
            cells.append({"row": r, "col": c, "text": text})
    elements.append(el(footer, lines_block(
        ["Synthetic layout corpus — borderless table — no grid lines"], 18, 26, "#666666")))
    image = render("table_borderless", elements)
    table = table_ground_truth("sales", origin, col_widths, row_heights, cells, image)
    return image, {
        "id": "table_borderless",
        "image": "table_borderless.png",
        "evaluation": "table",
        "layout": "borderless_table",
        "notes": "4x5 borderless table, left-aligned cells, 28 px inter-column whitespace",
        "regions": [region("table", "TABLE", (origin[0], origin[1], sum(col_widths),
                                              sum(row_heights)), image, 0)],
        "tables": [table],
        "equations": [],
    }


def build_table_merged():
    heading = (60, 50, 880, 60)
    footer = (60, 1290, 880, 40)
    origin = (120, 180)
    col_widths = [240, 240, 240]
    row_heights = [120, 120, 120, 120]
    pad = 14
    # (row, col, row_span, col_span, text)
    cells = [
        (0, 0, 1, 2, "Quarterly Results"),
        (0, 2, 1, 1, "Total"),
        (1, 0, 2, 1, "North"),
        (1, 1, 1, 1, "Q1"),
        (1, 2, 1, 1, "120"),
        (2, 1, 1, 1, "Q2"),
        (2, 2, 1, 1, "140"),
        (3, 0, 1, 1, "South"),
        (3, 1, 1, 1, "Q3"),
        (3, 2, 1, 1, "160"),
    ]
    col_edges = [origin[0]]
    for width in col_widths:
        col_edges.append(col_edges[-1] + width)
    row_edges = [origin[1]]
    for height in row_heights:
        row_edges.append(row_edges[-1] + height)
    elements = [
        el(heading, '<div style="font-size:36px;line-height:52px;font-weight:700;">'
           "Merged Cell Table</div>"),
    ]
    gt_cells = []
    for row, col, row_span, col_span, text in cells:
        x = col_edges[col] + pad
        y = row_edges[row] + pad
        w = col_edges[col + col_span] - col_edges[col] - 2 * pad
        h = row_edges[row + row_span] - row_edges[row] - 2 * pad
        elements.append(el((x, y, w, h),
                           f'<div style="font-size:22px;line-height:30px;white-space:nowrap;">'
                           f'{html.escape(text)}</div>'))
        gt_cells.append({"row": row, "col": col, "row_span": row_span,
                         "col_span": col_span, "text": text})
    elements.append(el(footer, lines_block(
        ["Synthetic layout corpus — merged cells, no grid lines"], 18, 26, "#666666")))
    image = render("table_merged", elements)
    table = table_ground_truth("merged", origin, col_widths, row_heights, gt_cells, image)
    return image, {
        "id": "table_merged",
        "image": "table_merged.png",
        "evaluation": "table",
        "layout": "merged_table",
        "notes": "3x4 borderless table with a 2-column header span and a 2-row cell span",
        "regions": [region("table", "TABLE", (origin[0], origin[1], sum(col_widths),
                                              sum(row_heights)), image, 0)],
        "tables": [table],
        "equations": [],
    }


EQUATIONS = [
    ("eq_e_mc2", "E = mc<sup>2</sup>", "E = mc^{2}"),
    (
        "eq_quadratic",
        '<span class="frac"><span class="num">−b ± √(b<sup>2</sup>−4ac)</span>'
        '<span class="den">2a</span></span>',
        "\\frac{-b \\pm \\sqrt{b^{2}-4ac}}{2a}",
    ),
    (
        "eq_integral",
        "∫<sub>0</sub><sup>1</sup> x<sup>2</sup> dx = "
        '<span class="frac"><span class="num">1</span><span class="den">3</span></span>',
        "\\int_{0}^{1} x^{2}\\,dx = \\frac{1}{3}",
    ),
]


def eq_div(rect, body: str, font_size: int) -> str:
    return el(
        rect,
        f'<div style="font-size:{font_size}px;line-height:{int(font_size * 2.2)}px;'
        f'text-align:center;color:#111;white-space:nowrap;" class="math">{body}</div>',
    )


def union_bbox(boxes: list[list[int]]) -> list[int]:
    left = min(b[0] for b in boxes)
    top = min(b[1] for b in boxes)
    right = max(b[0] + b[2] for b in boxes)
    bottom = max(b[1] + b[3] for b in boxes)
    return [left, top, right - left, bottom - top]


def build_equation_block():
    heading = (80, 60, 840, 60)
    eq_rects = [(250, 270, 500, 100), (250, 400, 500, 180), (250, 620, 500, 150)]
    footer = (80, 1280, 840, 40)
    elements = [
        el(heading, '<div style="font-size:36px;line-height:52px;font-weight:700;">'
           "Equations</div>"),
    ]
    for (eq_id, body, _), rect in zip(EQUATIONS, eq_rects):
        elements.append(eq_div(rect, body, 34))
    elements.append(el(footer, lines_block(
        ["Synthetic layout corpus — equation block"], 18, 26, "#666666")))
    image = render("equation_block", elements)
    equations = [
        {"id": eq_id, "bbox": ink_bbox(image, rect), "latex": latex}
        for (eq_id, _, latex), rect in zip(EQUATIONS, eq_rects)
    ]
    return image, {
        "id": "equation_block",
        "image": "equation_block.png",
        "evaluation": "equation",
        "layout": "equation_block",
        "notes": "three centred display equations rendered with CSS, LaTeX ground truth",
        "regions": [region("equations", "EQUATION", eq_rects[0], image, 0,
                           bbox=union_bbox([e["bbox"] for e in equations]))],
        "tables": [],
        "equations": equations,
    }


def build_equation_mixed():
    heading = (60, 50, 880, 60)
    text1 = (60, 160, 880, 360)
    eq_rects = [(250, 600, 500, 100), (250, 730, 500, 170)]
    text2 = (60, 980, 880, 240)
    footer = (60, 1290, 880, 40)
    elements = [
        el(heading, '<div style="font-size:34px;line-height:50px;font-weight:700;">'
           "Mixed Paragraphs and Equations</div>"),
        el(text1, lines_block(TEXT_LINES[:8], 22, 44)),
    ]
    for (eq_id, body, _), rect in zip(EQUATIONS[:2], eq_rects):
        elements.append(eq_div(rect, body, 30))
    elements += [
        el(text2, lines_block(TEXT_LINES[8:13], 22, 44)),
        el(footer, lines_block(["Synthetic layout corpus — mixed text and equation"], 18, 26,
                               "#666666")),
    ]
    image = render("equation_mixed", elements)
    equations = [
        {"id": eq_id, "bbox": ink_bbox(image, rect), "latex": latex}
        for (eq_id, _, latex), rect in zip(EQUATIONS[:2], eq_rects)
    ]
    return image, {
        "id": "equation_mixed",
        "image": "equation_mixed.png",
        "evaluation": "equation",
        "layout": "mixed_text_equation",
        "notes": "text paragraph, display equations, then more text",
        "regions": [
            region("text1", "COLUMN", text1, image, 0),
            region("equations", "EQUATION", eq_rects[0], image, 1,
                   bbox=union_bbox([e["bbox"] for e in equations])),
            region("text2", "COLUMN", text2, image, 2),
        ],
        "tables": [],
        "equations": equations,
    }


def main() -> None:
    if not CHROME.exists():
        raise SystemExit(f"Chrome not found at {CHROME}")
    if not FONT.exists():
        raise SystemExit(
            f"Font not found at {FONT}; fetch Noto Sans Myanmar as described in "
            "tools/ocr_bench/BENCHMARK.md"
        )
    CORPUS.mkdir(parents=True, exist_ok=True)

    builders = [
        build_single_column,
        build_two_column,
        build_three_column,
        build_table_borderless,
        build_table_merged,
        build_equation_block,
        build_equation_mixed,
    ]
    samples = []
    for builder in builders:
        image, sample = builder()
        image.save(CORPUS / sample["image"], format="PNG", optimize=True)
        sample["width"] = image.width
        sample["height"] = image.height
        samples.append(sample)

    payload = {
        "corpus_version": 1,
        "created": "2026-12-13",
        "license": "synthetic; generated by tools/layout_spike/generate_corpus.py; "
        "no private documents",
        "font": "Noto Sans Myanmar (SIL Open Font License 1.1), rendered by headless Chrome",
        "coordinate_space": "pixels, origin top-left, bbox is [x, y, width, height], "
        "right/bottom exclusive",
        "samples": samples,
    }
    (CORPUS / "metadata.json").write_text(
        json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    total = sum((CORPUS / sample["image"]).stat().st_size for sample in samples)
    print(f"wrote {len(samples)} samples, {total} bytes, to {CORPUS}")


if __name__ == "__main__":
    main()
