#!/usr/bin/env python3
"""Generate the committed P0.8 synthetic Myanmar OCR feasibility corpus.

Rendering uses headless Chrome so Myanmar clusters are shaped with HarfBuzz; Pillow
alone does not bundle Raqm on this machine and would produce unrepresentative glyphs.
The generator also derives low-resolution, blur, JPEG/noise, rotation and low-contrast
variants from the clean render.

Usage:
    python tools/ocr_bench/generate_corpus.py

Outputs:
    tools/ocr_bench/corpus/*.png
    tools/ocr_bench/corpus/metadata.json
"""

from __future__ import annotations

import base64
import json
import pathlib
import subprocess
import tempfile

from PIL import Image, ImageFilter

ROOT = pathlib.Path(__file__).resolve().parent
LOCAL = ROOT / ".local"
CORPUS = ROOT / "corpus"
FONT = LOCAL / "fonts" / "NotoSansMyanmar.ttf"
CHROME = pathlib.Path("C:/Program Files/Google/Chrome/Application/chrome.exe")

CLEAN_MM = [
    "မြန်မာစာ စာသားဖတ်ခြင်း စမ်းသပ်မှု",
    "ကျောင်းသားများသည် စာကြည့်တိုက်တွင် စာဖတ်ကြသည်။",
    "ရွှေကြက်သွန် နှင့် ကြွက်သား ဟင်းလျာ",
]

MIXED_MM = [
    "Universal Document Studio မှ ကြိုဆိုပါသည်",
    "Myanmar OCR benchmark 2026 ခုနှစ်",
    "စာမျက်နှာ ၁၂၃ မှ ၁၂၅ အထိ",
]

STACKED_MM = [
    "ကြောင်းကြောင်း ကျွန်ုပ် ကြိုးစားသည်",
    "ရွှေရွှေနှင့် ငွေငွေ မြန်မာစာ",
    "မြန်မာ ကျောင်းသား ကျောင်းသူများ",
]

ENGLISH = [
    "Universal Document Studio OCR baseline",
    "Printed English control for character error rate",
]


def font_css() -> str:
    payload = base64.b64encode(FONT.read_bytes()).decode("ascii")
    return (
        "@font-face { font-family: 'NotoMyanmar'; "
        f"src: url(data:font/ttf;base64,{payload}) format('truetype'); }}"
    )


def html(lines: list[str], font_size: int, width: int) -> str:
    body = "\n".join(f"<div>{line}</div>" for line in lines)
    return f"""<!doctype html>
<html><head><meta charset="utf-8"><style>
{font_css()}
html, body {{ margin: 0; padding: 0; background: #ffffff; }}
body {{ width: {width}px; padding: 32px 40px; box-sizing: border-box;
        font-family: 'NotoMyanmar', 'Segoe UI', sans-serif;
        font-size: {font_size}px; line-height: 1.9; color: #1b1b1b;
        -webkit-font-smoothing: antialiased; }}
</style></head><body>{body}</body></html>"""


def render(name: str, lines: list[str], font_size: int = 48) -> pathlib.Path:
    raw = LOCAL / "render"
    raw.mkdir(parents=True, exist_ok=True)
    width = 1400
    height = 120 + len(lines) * int(font_size * 2.1)
    page = raw / f"{name}.html"
    shot = raw / f"{name}.png"
    page.write_text(html(lines, font_size, width), encoding="utf-8")
    profile = raw / "chrome-profile"
    command = [
        str(CHROME),
        "--headless=new",
        "--disable-gpu",
        "--hide-scrollbars",
        "--no-first-run",
        "--no-default-browser-check",
        f"--user-data-dir={profile}",
        f"--window-size={width},{height}",
        "--force-device-scale-factor=1",
        "--run-all-compositor-stages-before-draw",
        "--virtual-time-budget=3000",
        f"--screenshot={shot}",
        page.as_uri(),
    ]
    subprocess.run(command, check=True, capture_output=True, timeout=120)
    image = Image.open(shot).convert("RGB")
    image = trim_white(image)
    return image


def trim_white(image: Image.Image, margin: int = 24) -> Image.Image:
    gray = image.convert("L")
    mask = gray.point(lambda value: 255 if value < 245 else 0)
    box = mask.getbbox()
    if box is None:
        return image
    left, top, right, bottom = box
    return image.crop(
        (
            max(0, left - margin),
            max(0, top - margin),
            min(image.width, right + margin),
            min(image.height, bottom + margin),
        )
    )


def save(image: Image.Image, name: str) -> None:
    image.save(CORPUS / name, format="PNG", optimize=True)


def low_contrast(image: Image.Image) -> Image.Image:
    background = Image.new("RGB", image.size, (238, 238, 238))
    faded = Image.blend(image, background, 0.62)
    return faded


def compressed_noise(image: Image.Image) -> Image.Image:
    import random

    random.seed(7)
    jpeg = LOCAL / "render" / "compressed.jpg"
    image.save(jpeg, format="JPEG", quality=32)
    noisy = Image.open(jpeg).convert("RGB")
    pixels = noisy.load()
    for y in range(noisy.height):
        for x in range(noisy.width):
            if random.random() < 0.02:
                delta = random.randint(-18, 18)
                r, g, b = pixels[x, y]
                pixels[x, y] = (
                    max(0, min(255, r + delta)),
                    max(0, min(255, g + delta)),
                    max(0, min(255, b + delta)),
                )
    return noisy


def main() -> None:
    if not CHROME.exists():
        raise SystemExit(f"Chrome not found at {CHROME}")
    if not FONT.exists():
        raise SystemExit(f"Font not found at {FONT}; run the setup described in BENCHMARK.md")
    CORPUS.mkdir(parents=True, exist_ok=True)

    samples: list[dict] = []

    def add(
        sample_id: str,
        image: Image.Image,
        text: list[str],
        script: str,
        degradation: str,
        notes: str,
    ) -> None:
        filename = f"{sample_id}.png"
        save(image, filename)
        samples.append(
            {
                "id": sample_id,
                "image": filename,
                "ground_truth": "\n".join(text),
                "script": script,
                "degradation": degradation,
                "width": image.width,
                "height": image.height,
                "notes": notes,
            }
        )

    clean_my = render("clean_mm", CLEAN_MM)
    add(
        "clean_mm_large",
        clean_my,
        CLEAN_MM,
        "my",
        "clean",
        "48 px Noto Sans Myanmar on white, HarfBuzz shaping (large print, not 300 dpi)",
    )
    add(
        "clean_mixed",
        render("mixed", MIXED_MM),
        MIXED_MM,
        "my+en",
        "clean",
        "Burmese + English + Myanmar digits in the same lines",
    )
    add(
        "clean_stacked",
        render("stacked", STACKED_MM),
        STACKED_MM,
        "my",
        "clean",
        "stacked consonants, medials and vowel signs",
    )
    add(
        "clean_english_control",
        render("english", ENGLISH),
        ENGLISH,
        "en",
        "clean",
        "English control rendered with the same pipeline",
    )
    add(
        "small_text",
        render("small", CLEAN_MM, font_size=22),
        CLEAN_MM,
        "my",
        "small_text",
        "22 px render, approximately 150 dpi print scale",
    )
    add(
        "lowres_150dpi",
        clean_my.resize(
            (max(1, clean_my.width // 2), max(1, clean_my.height // 2)),
            Image.Resampling.LANCZOS,
        ),
        CLEAN_MM,
        "my",
        "low_resolution",
        "50% downscale of the clean render",
    )
    add(
        "blur_motion",
        clean_my.filter(ImageFilter.GaussianBlur(radius=1.4)),
        CLEAN_MM,
        "my",
        "blur",
        "Gaussian blur radius 1.4",
    )
    add(
        "jpeg_noise",
        compressed_noise(clean_my),
        CLEAN_MM,
        "my",
        "compression_noise",
        "JPEG quality 32 plus 2% impulse noise",
    )
    add(
        "rotated_3deg",
        clean_my.rotate(3, expand=True, fillcolor=(255, 255, 255), resample=Image.BICUBIC),
        CLEAN_MM,
        "my",
        "rotation",
        "3 degree clockwise rotation with white fill",
    )
    add(
        "low_contrast",
        low_contrast(clean_my),
        CLEAN_MM,
        "my",
        "low_contrast",
        "text blended 62% toward a light grey background",
    )

    metadata = {
        "corpus_version": 1,
        "created": "2026-12-13",
        "license": "synthetic; generated by tools/ocr_bench/generate_corpus.py; no private documents",
        "font": "Noto Sans Myanmar (SIL Open Font License 1.1), rendered by headless Chrome",
        "normalization": "NFC, whitespace-collapsed for CER/WER scoring",
        "samples": samples,
    }
    (CORPUS / "metadata.json").write_text(
        json.dumps(metadata, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(f"wrote {len(samples)} samples to {CORPUS}")


if __name__ == "__main__":
    main()
