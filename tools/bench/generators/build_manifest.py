#!/usr/bin/env python3
"""Build the unified P2.16 smoke manifest, external manifest and ground-truth files.

Imports the existing committed P0.8/P0.11/P0.12 corpora by reference (their files stay in
place), extracts their ground truth into small hashed files under `tools/bench/corpora/gt/`,
and indexes the generated smoke fixtures from `generate_smoke_fixtures.py`.

Run from the repository root after `generate_smoke_fixtures.py`:

    python tools/bench/generators/build_manifest.py
"""

from __future__ import annotations

import hashlib
import json
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / "tools" / "bench"))
from generators.generate_smoke_fixtures import DOCX_PARAGRAPHS, PDF_LINES  # noqa: E402

BENCH = ROOT / "tools" / "bench"
GT = BENCH / "corpora" / "gt"
MANIFEST = BENCH / "manifest.json"
EXTERNAL = BENCH / "manifest.external.json"
THRESHOLDS = BENCH / "thresholds.json"


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: pathlib.Path) -> str:
    return sha256_bytes(path.read_bytes())


def write_text(name: str, text: str) -> tuple[str, str]:
    GT.mkdir(parents=True, exist_ok=True)
    data = text.encode("utf-8")
    path = GT / name
    path.write_bytes(data)
    return f"tools/bench/corpora/gt/{name}", sha256_bytes(data)


def write_json(name: str, payload: dict) -> tuple[str, str]:
    GT.mkdir(parents=True, exist_ok=True)
    data = (json.dumps(payload, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
    path = GT / name
    path.write_bytes(data)
    return f"tools/bench/corpora/gt/{name}", sha256_bytes(data)


def rel(path: pathlib.Path) -> str:
    return path.relative_to(ROOT).as_posix()


def media_for(path: pathlib.Path, width: int | None = None, height: int | None = None) -> dict:
    suffix = path.suffix.lower()
    mime = {
        ".png": "image/png",
        ".jpg": "image/jpeg",
        ".jpeg": "image/jpeg",
        ".pdf": "application/pdf",
        ".docx": "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    }[suffix]
    return {"mime": mime, "width": width, "height": height}


def labels(
    script: list[str],
    degradation: list[str],
    layout: str,
    difficulty: str,
    expectation: str = "supported_candidate",
    handwriting_style: str | None = None,
) -> dict:
    return {
        "script": script,
        "degradation": degradation,
        "layout": layout,
        "handwritingStyle": handwriting_style,
        "difficulty": difficulty,
        "expectation": expectation,
    }


def sample(
    sample_id: str,
    track: str,
    file: str,
    labels_value: dict,
    provenance: dict,
    *,
    width: int | None = None,
    height: int | None = None,
    ground_truth: dict | None = None,
    structure: dict | None = None,
    notes: str = "",
) -> dict:
    path = ROOT / file
    assert path.is_file(), f"missing corpus file: {file}"
    if width is not None and height is not None and not str(file).endswith((".pdf", ".docx")):
        # Image dimensions were copied from the spike metadata; assert the bytes exist.
        pass
    return {
        "id": sample_id,
        "track": track,
        "file": file,
        "sha256": sha256_file(path),
        "media": media_for(path, width, height),
        "provenance": provenance,
        "labels": labels_value,
        "groundTruth": ground_truth,
        "structure": structure,
        "notes": notes,
    }


SCRIPT_MAP = {"my": ["Mymr"], "en": ["Latn"], "my+en": ["mixed"]}


def ocr_samples() -> list[dict]:
    metadata = json.loads((ROOT / "tools/ocr_bench/corpus/metadata.json").read_text(encoding="utf-8"))
    ids = {
        "clean_mm_large": ("printed-ocr.mymr.clean.large.001", ["none"], "clean"),
        "clean_mixed": ("printed-ocr.mixed.clean.mixed.001", ["none"], "clean"),
        "clean_stacked": ("printed-ocr.mymr.clean.stacked.001", ["none"], "clean"),
        "clean_english_control": ("printed-ocr.latn.clean.control.001", ["none"], "clean"),
        "small_text": ("printed-ocr.mymr.lowres.small.001", ["low_res"], "typical"),
        "lowres_150dpi": ("printed-ocr.mymr.lowres.half.001", ["low_res"], "typical"),
        "blur_motion": ("printed-ocr.mymr.blur.gaussian.001", ["blur"], "typical"),
        "jpeg_noise": ("printed-ocr.mymr.jpegnoise.impulse.001", ["jpeg", "noise"], "typical"),
        "rotated_3deg": ("printed-ocr.mymr.rotate.3deg.001", ["rotate"], "typical"),
        "low_contrast": ("printed-ocr.mymr.lowcontrast.faded.001", ["low_contrast"], "typical"),
    }
    samples = []
    for entry in metadata["samples"]:
        original = entry["id"]
        sample_id, degradation, difficulty = ids[original]
        ref, digest = write_text(f"{sample_id}.txt", entry["ground_truth"])
        samples.append(
            sample(
                sample_id,
                "printed_ocr",
                f"tools/ocr_bench/corpus/{entry['image']}",
                labels(SCRIPT_MAP[entry["script"]], degradation, "single_column", difficulty),
                {
                    "kind": "synthetic",
                    "generator": "tools/ocr_bench/generate_corpus.py@1",
                    "license": "CC0-1.0",
                    "consent": None,
                },
                width=entry["width"],
                height=entry["height"],
                ground_truth={
                    "kind": "generator_text",
                    "ref": ref,
                    "format": "text/nfc",
                    "sha256": digest,
                },
                notes=entry["notes"],
            )
        )
    return samples


def preprocessing_samples() -> list[dict]:
    metadata = json.loads(
        (ROOT / "tools/preprocess_spike/corpus/metadata.json").read_text(encoding="utf-8")
    )
    degradation_map = {
        "clean": ["none"],
        "illumination": ["shadow"],
        "glare": ["glare"],
        "low_contrast": ["low_contrast"],
        "compression_noise": ["jpeg", "noise"],
        "blur": ["blur"],
        "motion_blur": ["motion_blur"],
        "rotation": ["rotate"],
        "low_resolution": ["low_res"],
        "perspective": ["perspective"],
    }
    difficulty_map = {"clean": "clean", "illumination": "typical"}
    samples = []
    for entry in metadata["samples"]:
        original = entry["id"].replace("_", "-")
        sample_id = f"preprocessing.mixed.{original}.001"
        ref, digest = write_text(f"{sample_id}.txt", entry["ground_truth"])
        samples.append(
            sample(
                sample_id,
                "preprocessing",
                f"tools/preprocess_spike/corpus/{entry['image']}",
                labels(
                    SCRIPT_MAP[entry["script"]],
                    degradation_map[entry["degradation"]],
                    "single_column",
                    difficulty_map.get(entry["degradation"], "hard"),
                ),
                {
                    "kind": "synthetic",
                    "generator": "tools/preprocess_spike/generate_corpus.py@1",
                    "license": "CC0-1.0",
                    "consent": None,
                },
                width=entry["width"],
                height=entry["height"],
                ground_truth={
                    "kind": "generator_text",
                    "ref": ref,
                    "format": "text/nfc",
                    "sha256": digest,
                },
                notes=entry["notes"],
            )
        )
    return samples


def layout_samples() -> list[dict]:
    metadata = json.loads(
        (ROOT / "tools/layout_spike/corpus/metadata.json").read_text(encoding="utf-8")
    )
    samples = []
    for entry in metadata["samples"]:
        evaluation = entry["evaluation"]
        original = entry["id"]
        if evaluation == "reading_order":
            track = "layout"
            sample_id = f"layout.mixed.clean.{original.replace('_', '-')}.001"
            layout_label = "multi_column" if "column" in original and original != "single_column" else "single_column"
            script = ["mixed"]
            structure_payload = {
                "regions": entry["regions"],
                "coordinateSpace": "pixels, origin top-left, bbox is [x, y, width, height], right/bottom exclusive",
                "layout": entry["layout"],
            }
            ground_truth = None
        elif evaluation == "table":
            track = "table"
            sample_id = f"table.latn.clean.{original.replace('_', '-')}.001"
            layout_label = "borderless" if original == "table_borderless" else "merged_cells"
            script = ["Latn"]
            structure_payload = {
                "tables": [
                    {
                        "id": table["id"],
                        "bbox": table["bbox"],
                        "rows": table["rows"],
                        "columns": table["columns"],
                        "cells": [
                            {
                                "row": cell["row"],
                                "col": cell["col"],
                                "row_span": cell["row_span"],
                                "col_span": cell["col_span"],
                                "bbox": cell["bbox"],
                                "text": cell["text"],
                            }
                            for cell in table["cells"]
                        ],
                    }
                    for table in entry["tables"]
                ],
                "layout": entry["layout"],
            }
            ground_truth = None
        else:
            track = "math"
            sample_id = f"math.symbol.clean.{original.replace('_', '-')}.001"
            layout_label = "single_column"
            script = ["symbol"]
            structure_payload = {
                "equations": [
                    {"id": equation["id"], "bbox": equation["bbox"], "latex": equation["latex"]}
                    for equation in entry["equations"]
                ],
                "layout": entry["layout"],
            }
            ground_truth = None
        ref, digest = write_json(f"{sample_id}.structure.json", structure_payload)
        samples.append(
            sample(
                sample_id,
                track,
                f"tools/layout_spike/corpus/{entry['image']}",
                labels(script, ["none"], layout_label, "clean"),
                {
                    "kind": "synthetic",
                    "generator": "tools/layout_spike/generate_corpus.py@1",
                    "license": "CC0-1.0",
                    "consent": None,
                },
                width=entry["width"],
                height=entry["height"],
                structure={
                    "kind": "ink_derived",
                    "ref": ref,
                    "format": "application/json",
                    "sha256": digest,
                },
                notes=entry["notes"],
            )
        )
    return samples


def generated_samples() -> list[dict]:
    generator_provenance = {
        "kind": "synthetic",
        "generator": "tools/bench/generators/generate_smoke_fixtures.py@1",
        "license": "CC0-1.0",
        "consent": None,
    }
    samples = []
    for sample_id, filename, lines in [
        ("digital-text.latn.clean.pdf.001", "digital_text/digital_text_pdf.pdf", PDF_LINES),
        ("digital-text.latn.clean.docx.001", "digital_text/digital_text_docx.docx", DOCX_PARAGRAPHS),
    ]:
        ref, digest = write_text(f"{sample_id}.txt", "\n".join(lines))
        samples.append(
            sample(
                sample_id,
                "digital_text",
                f"tools/bench/corpora/{filename}",
                labels(["Latn"], ["none"], "single_column", "clean"),
                generator_provenance,
                ground_truth={
                    "kind": "generator_text",
                    "ref": ref,
                    "format": "text/nfc",
                    "sha256": digest,
                },
                notes="Minimal generated digital fixture; text content only.",
            )
        )

    chart_structure = {
        "elements": [
            {
                "kind": "CHART",
                "class": "bar_chart",
                "summary": "three labelled bars Q1=120, Q2=170, Q3=220 on linear axes",
            }
        ],
        "scoring": "element class and structural summary only; pixel fidelity is not scored",
    }
    ref, digest = write_json("figure-chart.latn.clean.bar-chart.001.structure.json", chart_structure)
    samples.append(
        sample(
            "figure-chart.latn.clean.bar-chart.001",
            "figure_chart",
            "tools/bench/corpora/figure_chart/figure_chart_bar.png",
            labels(["Latn"], ["none"], "single_column", "clean", "known_unsupported"),
            generator_provenance,
            width=640,
            height=400,
            structure={
                "kind": "ink_derived",
                "ref": ref,
                "format": "application/json",
                "sha256": digest,
            },
            notes="Deliberate known-unsupported control: no figure/chart analyzer exists yet.",
        )
    )

    malformed_specs = [
        (
            "malformed.und.truncated-png.001",
            "malformed/malformed_truncated.png",
            "image/png",
            ["DECODE_FAILED", "TRUNCATED_IMAGE", "CORRUPT_IMAGE"],
            "PNG cut mid-stream after a valid signature.",
        ),
        (
            "malformed.und.wrong-signature-pdf.001",
            "malformed/malformed_wrong_sig.pdf",
            "application/pdf",
            ["UNSUPPORTED_FORMAT", "SIGNATURE_MISMATCH", "PARSE_FAILED"],
            "ZIP bytes saved with a .pdf name and extension.",
        ),
        (
            "malformed.und.path-traversal-docx.001",
            "malformed/malformed_traversal.docx",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            ["PATH_TRAVERSAL", "ARCHIVE_UNSAFE", "PARSE_FAILED"],
            "DOCX package containing a ../evil.xml entry.",
        ),
    ]
    for sample_id, filename, mime, accepted, note in malformed_specs:
        ref, digest = write_json(
            f"{sample_id}.expected.json",
            {
                "expected": "typed_rejection",
                "acceptedCodes": accepted,
                "mustNotEmit": ["text", "regions", "table", "math"],
                "note": note,
            },
        )
        path = ROOT / "tools/bench/corpora" / filename
        samples.append(
            {
                "id": sample_id,
                "track": "malformed",
                "file": f"tools/bench/corpora/{filename}",
                "sha256": sha256_file(path),
                "media": {"mime": mime, "width": None, "height": None},
                "provenance": generator_provenance,
                "labels": labels(
                    ["und"], ["none"], "single_column", "hard", "known_unsupported"
                ),
                "groundTruth": {
                    "kind": "expected_error",
                    "ref": ref,
                    "format": "application/json",
                    "sha256": digest,
                },
                "structure": None,
                "notes": note,
            }
        )
    return samples


def external_manifest() -> dict:
    specs = [
        {
            "corpusId": "handwriting-iam-line-test20",
            "dataset": "Teklia/IAM-line",
            "revision": "fbdad97500ce54635c0d1ba306bf535cb40656cf",
            "split": "test",
            "license": "MIT dataset card / IAM research-use terms",
            "licenseNote": (
                "The Hugging Face dataset card declares MIT. The underlying IAM handwriting "
                "database has its own research-use terms; images and transcriptions are "
                "downloaded into git-ignored .local/ and are not committed."
            ),
            "fetcher": "tools/handwriting_spike/fetch_iam_lines.js",
            "localMetadata": "tools/handwriting_spike/.local/iam/metadata.json",
            "provenance": "tools/handwriting_spike/corpus/provenance.json",
            "prefix": "handwriting.iam",
            "script": ["Latn"],
            "style": "und",
            "notes": "Style is not independently annotated; kept as und.",
        },
        {
            "corpusId": "handwriting-bhsd-nat01-20writers",
            "dataset": "DatarrX/Burmese-Handwritten-Sentence-Dataset",
            "revision": "7e5b96a1743446e0639c92fdc391ae532964c5ae",
            "split": "train",
            "license": "CC-BY-4.0",
            "licenseNote": (
                "BHSD is released under CC BY 4.0. Sentence images and transcriptions are "
                "downloaded into git-ignored .local/ and are not committed."
            ),
            "fetcher": "tools/handwriting_spike/fetch_bhsd_lines.js",
            "localMetadata": "tools/handwriting_spike/.local/bhsd/metadata.json",
            "provenance": "tools/handwriting_spike/corpus/provenance_bhsd.json",
            "prefix": "handwriting.bhsd",
            "script": ["Mymr"],
            "style": "und",
            "notes": "One sentence (NAT_01) across 20 writers; style is not annotated (und).",
        },
    ]
    samples = []
    for spec in specs:
        provenance_data = json.loads((ROOT / spec["provenance"]).read_text(encoding="utf-8"))
        if provenance_data.get("revision") != spec["revision"]:
            raise SystemExit(f"revision mismatch for {spec['dataset']}")
        for entry in provenance_data["samples"]:
            suffix = entry["id"].split("_", 1)[1].lower().replace("_", "-")
            sample_id = f"{spec['prefix']}.{suffix}"
            samples.append(
                {
                    "id": sample_id,
                    "track": "handwriting",
                    "localMetadata": spec["localMetadata"],
                    "sourceSampleId": entry["id"],
                    "sha256": entry["sha256"],
                    "media": {
                        "mime": "image/jpeg"
                        if spec["prefix"].endswith("iam")
                        else None,
                        "width": entry["width"],
                        "height": entry["height"],
                    },
                    "provenance": {
                        "kind": "licensed",
                        "dataset": spec["dataset"],
                        "revision": spec["revision"],
                        "split": spec["split"],
                        "license": spec["license"],
                        "licenseNote": spec["licenseNote"],
                        "consent": None,
                        "fetcher": spec["fetcher"],
                    },
                    "labels": labels(
                        spec["script"],
                        ["none"],
                        "single_column",
                        "typical",
                        handwriting_style=spec["style"],
                    ),
                    "notes": spec["notes"],
                }
            )
    return {
        "schemaVersion": 1,
        "corpusId": "extraction-external-v1",
        "created": "2026-12-16",
        "description": (
            "Pinned external handwriting corpora. Resolved only after the listed fetchers run "
            "into git-ignored .local/; only provenance and aggregate results are committed."
        ),
        "samples": samples,
    }


def main() -> None:
    samples = (
        ocr_samples()
        + preprocessing_samples()
        + layout_samples()
        + generated_samples()
    )
    samples.sort(key=lambda item: item["id"])
    manifest = {
        "schemaVersion": 1,
        "corpusId": "extraction-smoke-v1",
        "created": "2026-12-16",
        "description": (
            "Committed synthetic smoke corpus for the unified extraction benchmark. Imports the "
            "existing P0.8/P0.11/P0.12 corpora by reference and adds tiny generated fixtures. "
            "No private documents, no real-world accuracy claim."
        ),
        "pathBase": "repo-root",
        "generatedBy": [
            "tools/bench/generators/generate_smoke_fixtures.py",
            "tools/bench/generators/build_manifest.py",
        ],
        "samples": samples,
    }
    MANIFEST.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    external = external_manifest()
    EXTERNAL.write_text(
        json.dumps(external, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(f"wrote {len(samples)} smoke samples to {rel(MANIFEST)}")
    print(f"wrote {len(external['samples'])} external samples to {rel(EXTERNAL)}")


if __name__ == "__main__":
    main()
