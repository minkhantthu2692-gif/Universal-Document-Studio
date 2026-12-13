#!/usr/bin/env python3
"""Generate the committed P0.11 degraded document-image corpus.

The clean page is rendered by headless Chrome with Noto Sans Myanmar so Myanmar clusters are
shaped by HarfBuzz. Degradations are then derived with Pillow and NumPy: shadow/illumination
gradient, specular glare, low contrast, JPEG plus impulse noise, Gaussian blur, motion blur,
rotation, low resolution and perspective distortion.

Usage:
    python tools/preprocess_spike/generate_corpus.py

Prerequisites (git-ignored, shared with tools/ocr_bench):
    tools/ocr_bench/.local/fonts/NotoSansMyanmar.ttf
    Chrome installed at the path below

Outputs:
    tools/preprocess_spike/corpus/*.png
    tools/preprocess_spike/corpus/metadata.json
"""

from __future__ import annotations

import base64
import json
import pathlib
import subprocess

import numpy as np
from PIL import Image, ImageFilter

ROOT = pathlib.Path(__file__).resolve().parent
OCR_LOCAL = ROOT.parent / "ocr_bench" / ".local"
FONT = OCR_LOCAL / "fonts" / "NotoSansMyanmar.ttf"
CHROME = pathlib.Path("C:/Program Files/Google/Chrome/Application/chrome.exe")
LOCAL = ROOT / ".local"
CORPUS = ROOT / "corpus"

LINES = [
    "Universal Document Studio မှ ကြိုဆိုပါသည်",
    "Myanmar OCR benchmark 2026 ခုနှစ်",
    "စာမျက်နှာ ၁၂၃ မှ ၁၂၅ အထိ",
    "Printed document quality and adaptive preprocessing",
    "ကျောင်းသားများသည် စာကြည့်တိုက်တွင် စာဖတ်ကြသည်။",
    "ရွှေကြက်သွန် နှင့် ကြွက်သား ဟင်းလျာ",
]
GROUND_TRUTH = "\n".join(LINES)


def font_css() -> str:
    payload = base64.b64encode(FONT.read_bytes()).decode("ascii")
    return (
        "@font-face { font-family: 'NotoMyanmar'; "
        f"src: url(data:font/ttf;base64,{payload}) format('truetype'); }}"
    )


def html(font_size: int, width: int) -> str:
    body = "\n".join(f"<div>{line}</div>" for line in LINES)
    return f"""<!doctype html>
<html><head><meta charset="utf-8"><style>
{font_css()}
html, body {{ margin: 0; padding: 0; background: #ffffff; }}
body {{ width: {width}px; padding: 32px 40px; box-sizing: border-box;
        font-family: 'NotoMyanmar', 'Segoe UI', sans-serif;
        font-size: {font_size}px; line-height: 1.9; color: #1b1b1b;
        -webkit-font-smoothing: antialiased; }}
</style></head><body>{body}</body></html>"""


def render_clean() -> Image.Image:
    raw = LOCAL / "render"
    raw.mkdir(parents=True, exist_ok=True)
    width = 1200
    font_size = 40
    height = 120 + len(LINES) * int(font_size * 2.1)
    page = raw / "page.html"
    shot = raw / "page.png"
    page.write_text(html(font_size, width), encoding="utf-8")
    command = [
        str(CHROME),
        "--headless=new",
        "--disable-gpu",
        "--hide-scrollbars",
        "--no-first-run",
        "--no-default-browser-check",
        f"--user-data-dir={raw / 'chrome-profile'}",
        f"--window-size={width},{height}",
        "--force-device-scale-factor=1",
        "--run-all-compositor-stages-before-draw",
        "--virtual-time-budget=3000",
        f"--screenshot={shot}",
        page.as_uri(),
    ]
    subprocess.run(command, check=True, capture_output=True, timeout=120)
    image = Image.open(shot).convert("RGB")
    return trim_white(image)


def trim_white(image: Image.Image, margin: int = 28) -> Image.Image:
    gray = image.convert("L")
    box = gray.point(lambda value: 255 if value < 245 else 0).getbbox()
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


def multiply(image: Image.Image, field: np.ndarray) -> Image.Image:
    pixels = np.asarray(image, dtype=np.float32)
    shaded = np.clip(pixels * field[..., None], 0, 255)
    return Image.fromarray(shaded.astype(np.uint8), "RGB")


def shadow(image: Image.Image) -> Image.Image:
    width, height = image.size
    x = np.linspace(0.32, 1.0, width, dtype=np.float32)
    y = np.linspace(0.55, 1.0, height, dtype=np.float32)
    field = np.outer(y, x)
    # Warm the shadowed side slightly, as a phone capture under indoor light would.
    pixels = multiply(image, field)
    tint = np.asarray(pixels, dtype=np.float32)
    tint[..., 0] *= 1.04
    tint[..., 1] *= 1.00
    tint[..., 2] *= 0.90
    return Image.fromarray(np.clip(tint, 0, 255).astype(np.uint8), "RGB")


def glare(image: Image.Image) -> Image.Image:
    width, height = image.size
    yy, xx = np.mgrid[0:height, 0:width].astype(np.float32)
    cx, cy = width * 0.72, height * 0.18
    radius = min(width, height) * 0.45
    distance = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2)
    field = np.clip(1.0 - (distance / radius) ** 2, 0.0, 1.0) * 0.75
    pixels = np.asarray(image, dtype=np.float32)
    washed = pixels + (255.0 - pixels) * field[..., None]
    return Image.fromarray(np.clip(washed, 0, 255).astype(np.uint8), "RGB")


def low_contrast(image: Image.Image) -> Image.Image:
    return Image.blend(image, Image.new("RGB", image.size, (232, 232, 232)), 0.58)


def compression_noise(image: Image.Image) -> Image.Image:
    rng = np.random.default_rng(11)
    jpeg = LOCAL / "render" / "compressed.jpg"
    jpeg.parent.mkdir(parents=True, exist_ok=True)
    image.save(jpeg, format="JPEG", quality=28)
    pixels = np.asarray(Image.open(jpeg).convert("RGB"), dtype=np.int16)
    impulse = rng.random(pixels.shape[:2])
    salt = impulse < 0.015
    pepper = impulse > 0.985
    pixels[salt] = 255
    pixels[pepper] = 0
    return Image.fromarray(np.clip(pixels, 0, 255).astype(np.uint8), "RGB")


def motion_blur(image: Image.Image) -> Image.Image:
    # Pillow's Kernel accepts only 3x3 and 5x5; a 5 px horizontal box is its longest motion blur.
    length = 5
    kernel = [0.0] * (length * length)
    for offset in range(length):
        kernel[(length // 2) * length + offset] = 1.0 / length
    return image.filter(ImageFilter.Kernel((length, length), kernel, scale=1.0))


def perspective(image: Image.Image) -> Image.Image:
    width, height = image.size
    inset_x, inset_y = width * 0.06, height * 0.09
    quad = (
        inset_x,
        inset_y,
        inset_x * 0.4,
        height - inset_y * 0.4,
        width - inset_x * 0.4,
        height - inset_y,
        width - inset_x,
        inset_y * 0.4,
    )
    warped = image.transform(
        (width, height), Image.Transform.QUAD, quad, resample=Image.Resampling.BICUBIC
    )
    # The transform fills the outside with black; document captures show page white instead.
    return Image.composite(
        warped, Image.new("RGB", (width, height), (246, 246, 246)), warped.convert("L").point(
            lambda value: 0 if value < 4 else 255
        )
    )


def main() -> None:
    if not CHROME.exists():
        raise SystemExit(f"Chrome not found at {CHROME}")
    if not FONT.exists():
        raise SystemExit(
            f"Font not found at {FONT}; fetch Noto Sans Myanmar as described in "
            "tools/ocr_bench/BENCHMARK.md"
        )
    CORPUS.mkdir(parents=True, exist_ok=True)

    clean = render_clean()
    small = clean.resize(
        (max(1, clean.width // 2), max(1, clean.height // 2)), Image.Resampling.LANCZOS
    )

    samples = [
        ("clean", clean, "clean", "control page, no degradation"),
        ("shadow", shadow(clean), "illumination", "diagonal shadow gradient, warm cast"),
        ("glare", glare(clean), "glare", "radial specular reflection washing out the top right"),
        ("low_contrast", low_contrast(clean), "low_contrast", "text blended 58% toward grey"),
        (
            "noise_jpeg",
            compression_noise(clean),
            "compression_noise",
            "JPEG quality 28 plus 1.5% salt and 1.5% pepper pixels",
        ),
        (
            "blur_gauss",
            clean.filter(ImageFilter.GaussianBlur(radius=1.3)),
            "blur",
            "Gaussian blur radius 1.3",
        ),
        ("blur_motion", motion_blur(clean), "motion_blur", "horizontal 5 px box blur"),
        (
            "rotated_4deg",
            clean.rotate(4, expand=True, fillcolor=(255, 255, 255), resample=Image.BICUBIC),
            "rotation",
            "4 degree rotation with white fill",
        ),
        ("lowres", small, "low_resolution", "50% downscale, roughly 20 px text height"),
        ("perspective", perspective(clean), "perspective", "trapezoidal keystone distortion"),
    ]

    metadata = []
    for sample_id, image, degradation, notes in samples:
        filename = f"{sample_id}.png"
        image.save(CORPUS / filename, format="PNG", optimize=True)
        metadata.append(
            {
                "id": sample_id,
                "image": filename,
                "ground_truth": GROUND_TRUTH,
                "script": "my+en",
                "degradation": degradation,
                "width": image.width,
                "height": image.height,
                "notes": notes,
            }
        )

    payload = {
        "corpus_version": 1,
        "created": "2026-12-13",
        "license": "synthetic; generated by tools/preprocess_spike/generate_corpus.py; "
        "no private documents",
        "font": "Noto Sans Myanmar (SIL Open Font License 1.1), rendered by headless Chrome",
        "normalization": "NFC, whitespace-collapsed for CER scoring",
        "samples": metadata,
    }
    (CORPUS / "metadata.json").write_text(
        json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    total = sum((CORPUS / sample["image"]).stat().st_size for sample in metadata)
    print(f"wrote {len(metadata)} samples, {total} bytes, to {CORPUS}")


if __name__ == "__main__":
    main()
