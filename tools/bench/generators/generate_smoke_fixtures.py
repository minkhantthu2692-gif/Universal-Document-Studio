#!/usr/bin/env python3
"""Generate the deterministic P2.16 smoke fixtures that are not imported from Phase 0 spikes.

Writes small synthetic inputs under `tools/bench/corpora/`:

  digital_text/digital_text_pdf.pdf   minimal valid one-page PDF with two text lines
  digital_text/digital_text_docx.docx minimal valid DOCX with two paragraphs
  figure_chart/figure_chart_bar.png   simple bar-chart PNG (structural summary truth only)
  malformed/malformed_truncated.png   PNG cut mid-stream
  malformed/malformed_wrong_sig.pdf   ZIP bytes saved with a `.pdf` name
  malformed/malformed_traversal.docx  ZIP containing a `../` entry

No private documents are used and no real-world accuracy is claimed. Output is byte-stable
for the pinned Python/Pillow versions; run from the repository root:

    python tools/bench/generators/generate_smoke_fixtures.py
"""

from __future__ import annotations

import io
import pathlib
import zipfile

from PIL import Image, ImageDraw

ROOT = pathlib.Path(__file__).resolve().parents[3]
CORPORA = ROOT / "tools" / "bench" / "corpora"

FIXED_ZIP_TIME = (1980, 1, 1, 0, 0, 0)

PDF_LINES = [
    "Universal Document Studio benchmark fixture",
    "Digital text sample for P2.16",
]

DOCX_PARAGRAPHS = [
    "Universal Document Studio benchmark fixture",
    "Digital text sample for P2.16",
]


def build_pdf(lines: list[str]) -> bytes:
    content = ["BT", "/F1 16 Tf", "40 150 Td"]
    for index, line in enumerate(lines):
        if index:
            content.append("0 -26 Td")
        escaped = line.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
        content.append(f"({escaped}) Tj")
    content.append("ET")
    stream = "\n".join(content).encode("ascii")

    objects = [
        b"<< /Type /Catalog /Pages 2 0 R >>",
        b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 420 200] "
        b"/Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>",
        b"<< /Length " + str(len(stream)).encode("ascii") + b" >>\nstream\n" + stream + b"\nendstream",
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
    ]

    output = bytearray(b"%PDF-1.4\n%\xe2\xe3\xcf\xd3\n")
    offsets = [0]
    for number, body in enumerate(objects, start=1):
        offsets.append(len(output))
        output += f"{number} 0 obj\n".encode("ascii") + body + b"\nendobj\n"
    xref_start = len(output)
    output += f"xref\n0 {len(objects) + 1}\n".encode("ascii")
    output += b"0000000000 65535 f \n"
    for offset in offsets[1:]:
        output += f"{offset:010d} 00000 n \n".encode("ascii")
    output += (
        f"trailer\n<< /Size {len(objects) + 1} /Root 1 0 R >>\nstartxref\n{xref_start}\n%%EOF\n"
    ).encode("ascii")
    return bytes(output)


def write_zip(path: pathlib.Path, entries: list[tuple[str, bytes]]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", zipfile.ZIP_DEFLATED) as archive:
        for name, data in entries:
            info = zipfile.ZipInfo(name, date_time=FIXED_ZIP_TIME)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o600 << 16
            archive.writestr(info, data)
    path.write_bytes(buffer.getvalue())


def build_docx(paragraphs: list[str]) -> bytes:
    content_types = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n'
        '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
        '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
        '<Default Extension="xml" ContentType="application/xml"/>'
        '<Override PartName="/word/document.xml" '
        'ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>'
        "</Types>"
    )
    rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" '
        'Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" '
        'Target="word/document.xml"/>'
        "</Relationships>"
    )
    body = "".join(
        f'<w:p><w:r><w:t xml:space="preserve">{text}</w:t></w:r></w:p>' for text in paragraphs
    )
    document = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n'
        '<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">'
        f"<w:body>{body}</w:body></w:document>"
    )
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", zipfile.ZIP_DEFLATED) as archive:
        for name, text in [
            ("[Content_Types].xml", content_types),
            ("_rels/.rels", rels),
            ("word/document.xml", document),
        ]:
            info = zipfile.ZipInfo(name, date_time=FIXED_ZIP_TIME)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o600 << 16
            archive.writestr(info, text.encode("utf-8"))
    return buffer.getvalue()


def build_chart() -> bytes:
    image = Image.new("RGB", (640, 400), (255, 255, 255))
    draw = ImageDraw.Draw(image)
    draw.text((24, 16), "Synthetic bar chart fixture", fill=(27, 27, 27))
    draw.line((70, 60, 70, 330), fill=(27, 27, 27), width=2)
    draw.line((70, 330, 600, 330), fill=(27, 27, 27), width=2)
    bars = [("Q1", 120, 120), ("Q2", 250, 170), ("Q3", 380, 220)]
    for label, x, value in bars:
        top = 330 - value
        draw.rectangle((x, top, x + 80, 329), fill=(33, 93, 148))
        draw.text((x + 28, 334), label, fill=(27, 27, 27))
        draw.text((x + 24, top - 16), str(value), fill=(27, 27, 27))
    stream = io.BytesIO()
    image.save(stream, format="PNG", optimize=False)
    return stream.getvalue()


def main() -> None:
    digital = CORPORA / "digital_text"
    figure = CORPORA / "figure_chart"
    malformed = CORPORA / "malformed"
    for directory in (digital, figure, malformed):
        directory.mkdir(parents=True, exist_ok=True)

    (digital / "digital_text_pdf.pdf").write_bytes(build_pdf(PDF_LINES))
    (digital / "digital_text_docx.docx").write_bytes(build_docx(DOCX_PARAGRAPHS))
    (figure / "figure_chart_bar.png").write_bytes(build_chart())

    small = Image.new("RGB", (32, 32), (255, 255, 255))
    small_draw = ImageDraw.Draw(small)
    small_draw.line((2, 2, 29, 29), fill=(0, 0, 0), width=2)
    stream = io.BytesIO()
    small.save(stream, format="PNG", optimize=False)
    valid_png = stream.getvalue()
    (malformed / "malformed_truncated.png").write_bytes(valid_png[:48])

    zip_buffer = io.BytesIO()
    with zipfile.ZipFile(zip_buffer, "w", zipfile.ZIP_STORED) as archive:
        archive.writestr("not-a-pdf.txt", b"ZIP bytes with a misleading .pdf name")
    (malformed / "malformed_wrong_sig.pdf").write_bytes(zip_buffer.getvalue())

    write_zip(
        malformed / "malformed_traversal.docx",
        [
            ("[Content_Types].xml", b"<Types/>"),
            ("../evil.xml", b"<evil/>"),
            ("word/document.xml", b"<w:document xmlns:w=\"x\"><w:body/></w:document>"),
        ],
    )
    print(f"wrote synthetic smoke fixtures under {CORPORA}")


if __name__ == "__main__":
    main()
