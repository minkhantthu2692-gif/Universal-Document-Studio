"""Generate the small, synthetic PDF corpus used by the P0.5 feasibility probe.

The generated files contain no personal data. They are committed so the
instrumented probe is reproducible without network access or extra tooling on
the device.

Requirements: Python 3 and PyMuPDF (`pip install pymupdf`).
Usage: python tools/pdf_spike/generate_corpus.py
"""

from pathlib import Path

import pymupdf as fitz

OUT_DIR = Path(__file__).resolve().parents[2] / "app" / "src" / "androidTest" / "assets" / "pdf"
FIXED_METADATA = {
    "title": "Universal Document Studio P0.5 PDF spike corpus",
    "author": "Universal Document Studio",
    "subject": "Synthetic PDF feasibility corpus",
    "keywords": "pdf, spike, synthetic",
    "creator": "generate_corpus.py",
    "producer": "PyMuPDF",
    "creationDate": "D:20261213000000Z",
    "modDate": "D:20261213000000Z",
}


def new_document() -> fitz.Document:
    document = fitz.open()
    document.set_metadata(FIXED_METADATA)
    return document


def write_text_sample() -> None:
    document = new_document()

    page = document.new_page(width=595, height=842)
    page.insert_text((72, 90), "Universal Document Studio", fontsize=22, fontname="helv")
    page.insert_text((72, 120), "PDF feasibility spike corpus", fontsize=14, fontname="helv")
    lines = [
        "Sentence one: The quick brown fox jumps over the lazy dog.",
        "Numbers: 0123456789",
        "Latin accents: Cafe - naive - Grosse",
        "Repeated line for extraction-order checks.",
        "Repeated line for extraction-order checks.",
        "Repeated line for extraction-order checks.",
        "End of page one.",
    ]
    y = 160
    for line in lines:
        page.insert_text((72, y), line, fontsize=12, fontname="helv")
        y += 20

    page = document.new_page(width=842, height=595)
    page.insert_text((72, 90), "Landscape page two", fontsize=18, fontname="helv")
    page.insert_text((72, 120), "Landscape content for size and rotation coverage.", fontsize=12, fontname="helv")
    page.draw_rect(fitz.Rect(72, 150, 500, 250), color=(0.2, 0.2, 0.2), width=1)
    page.insert_text((82, 172), "Text inside a drawn rectangle", fontsize=12, fontname="helv")
    page.insert_text((82, 194), "Synthetic table-like content", fontsize=12, fontname="helv")

    document.save(OUT_DIR / "spike_text.pdf", garbage=4, deflate=True)
    document.close()


def write_link_sample() -> None:
    document = new_document()
    page = document.new_page(width=595, height=842)
    page.insert_text((72, 90), "Link and annotation sample", fontsize=18, fontname="helv")
    text_rect = fitz.Rect(72, 110, 260, 128)
    page.insert_text((72, 124), "Open the example website", fontsize=12, fontname="helv")
    page.insert_link(
        {
            "kind": fitz.LINK_URI,
            "from": text_rect,
            "uri": "https://example.com/",
        }
    )
    page.insert_text((72, 160), "Internal navigation target on page two.", fontsize=12, fontname="helv")
    document.new_page(width=595, height=842).insert_text(
        (72, 90), "Page two target", fontsize=18, fontname="helv"
    )
    document.save(OUT_DIR / "spike_links.pdf", garbage=4, deflate=True)
    document.close()


def write_image_only_sample() -> None:
    document = new_document()
    width, height = 320, 240
    block = 16
    samples = bytearray(width * height * 3)
    for y in range(height):
        for x in range(width):
            offset = (y * width + x) * 3
            cell = ((x // block) + (y // block)) % 2
            samples[offset] = 240 if cell else 32
            samples[offset + 1] = 240 if cell else 32
            samples[offset + 2] = 240 if cell else 32
    pixmap = fitz.Pixmap(fitz.csRGB, width, height, bytes(samples), False)

    page = document.new_page(width=595, height=842)
    page.insert_image(fitz.Rect(72, 72, 522, 409), pixmap=pixmap)
    document.save(OUT_DIR / "spike_image_only.pdf", garbage=4, deflate=True)
    document.close()


def write_encrypted_sample() -> None:
    document = new_document()
    page = document.new_page(width=595, height=842)
    page.insert_text((72, 90), "Encrypted PDF spike", fontsize=18, fontname="helv")
    page.insert_text((72, 120), "User password: spike", fontsize=12, fontname="helv")
    document.save(
        OUT_DIR / "spike_encrypted.pdf",
        encryption=fitz.PDF_ENCRYPT_AES_256,
        owner_pw="spike-owner",
        user_pw="spike",
        garbage=4,
        deflate=True,
    )
    document.close()


def main() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    write_text_sample()
    write_link_sample()
    write_image_only_sample()
    write_encrypted_sample()
    for path in sorted(OUT_DIR.glob("*.pdf")):
        print(f"{path.name}: {path.stat().st_size} bytes")


if __name__ == "__main__":
    main()
