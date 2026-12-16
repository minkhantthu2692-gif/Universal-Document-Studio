"""Runner invocation and strict result contract validation."""

from __future__ import annotations

import json
import pathlib
import shutil
import subprocess
import sys
from typing import Any

from . import BenchError

RESULT_KEYS = {
    "sampleId",
    "configId",
    "text",
    "regions",
    "table",
    "math",
    "elements",
    "confidence",
    "timing",
    "failures",
}
PAYLOAD_KEYS = {"schemaVersion", "configId", "results"}


def build_request(
    repo_root: pathlib.Path,
    config: dict[str, Any],
    manifest_digest: str,
    samples: list[dict[str, Any]],
) -> dict[str, Any]:
    """Build a runner request. Ground truth and structure truth are never passed to runners."""
    request_samples = []
    for sample in samples:
        request_samples.append(
            {
                "id": sample["id"],
                "track": sample["track"],
                "file": sample["file"],
                "media": sample.get("media"),
                "labels": sample.get("labels"),
            }
        )
    return {
        "schemaVersion": 1,
        "configId": config["id"],
        "config": config,
        "manifestSha256": manifest_digest,
        "samples": request_samples,
    }


def validate_result_payload(
    payload: Any, expected_config_id: str, requested_ids: list[str]
) -> list[dict[str, Any]]:
    if not isinstance(payload, dict):
        raise BenchError("runner result must be a JSON object")
    extra = set(payload) - PAYLOAD_KEYS
    if extra:
        raise BenchError(f"runner result has unknown keys: {sorted(extra)}")
    if payload.get("schemaVersion") != 1:
        raise BenchError("runner result schemaVersion must be 1")
    if payload.get("configId") != expected_config_id:
        raise BenchError(
            f"runner result configId mismatch: expected {expected_config_id!r}, "
            f"got {payload.get('configId')!r}"
        )
    results = payload.get("results")
    if not isinstance(results, list):
        raise BenchError("runner result results must be a list")
    requested = set(requested_ids)
    seen: set[str] = set()
    validated = []
    for result in results:
        if not isinstance(result, dict):
            raise BenchError("runner result entry must be an object")
        extra_keys = set(result) - RESULT_KEYS
        if extra_keys:
            raise BenchError(f"result entry has unknown keys: {sorted(extra_keys)}")
        sample_id = result.get("sampleId")
        if not isinstance(sample_id, str) or not sample_id:
            raise BenchError("result entry missing sampleId")
        if sample_id not in requested:
            raise BenchError(f"result entry for unrequested sampleId: {sample_id}")
        if sample_id in seen:
            raise BenchError(f"duplicate result entry for sampleId: {sample_id}")
        seen.add(sample_id)
        if result.get("configId") != expected_config_id:
            raise BenchError(f"{sample_id}: result configId mismatch")
        _validate_entry(result, sample_id)
        validated.append(result)
    return validated


def _validate_entry(result: dict[str, Any], sample_id: str) -> None:
    text = result.get("text")
    if text is not None:
        if not isinstance(text, dict) or set(text) - {"raw", "nfc", "methodHint"}:
            raise BenchError(f"{sample_id}: text must be null or {raw,nfc,methodHint}")
        if not isinstance(text.get("raw"), str):
            raise BenchError(f"{sample_id}: text.raw must be a string")
        for key in ("nfc", "methodHint"):
            if text.get(key) is not None and not isinstance(text[key], str):
                raise BenchError(f"{sample_id}: text.{key} must be a string or null")
    regions = result.get("regions")
    if regions is not None:
        if not isinstance(regions, list):
            raise BenchError(f"{sample_id}: regions must be a list or null")
        for region in regions:
            if (
                not isinstance(region, dict)
                or set(region) - {"id", "box", "readingIndex", "class"}
                or not isinstance(region.get("box"), list)
                or len(region["box"]) != 4
                or not all(isinstance(v, (int, float)) for v in region["box"])
                or not isinstance(region.get("readingIndex"), int)
                or region["readingIndex"] < 0
                or not isinstance(region.get("class"), str)
            ):
                raise BenchError(f"{sample_id}: invalid region entry")
    table = result.get("table")
    if table is not None:
        if (
            not isinstance(table, dict)
            or set(table) - {"rows", "columns", "cells"}
            or not isinstance(table.get("rows"), int)
            or not isinstance(table.get("columns"), int)
            or not isinstance(table.get("cells"), list)
        ):
            raise BenchError(f"{sample_id}: invalid table")
        for cell in table["cells"]:
            if (
                not isinstance(cell, dict)
                or set(cell) - {"row", "col", "rowSpan", "colSpan", "text", "box"}
                or not isinstance(cell.get("row"), int)
                or not isinstance(cell.get("col"), int)
                or not isinstance(cell.get("text"), str)
            ):
                raise BenchError(f"{sample_id}: invalid table cell")
            for span_key in ("rowSpan", "colSpan"):
                if span_key in cell and (not isinstance(cell[span_key], int) or cell[span_key] < 1):
                    raise BenchError(f"{sample_id}: invalid {span_key}")
    math_value = result.get("math")
    if math_value is not None:
        if (
            not isinstance(math_value, dict)
            or set(math_value) - {"latex", "normalized"}
            or not isinstance(math_value.get("latex"), str)
            or (math_value.get("normalized") is not None and not isinstance(math_value["normalized"], str))
        ):
            raise BenchError(f"{sample_id}: invalid math")
    elements = result.get("elements")
    if elements is not None:
        if not isinstance(elements, list):
            raise BenchError(f"{sample_id}: elements must be a list or null")
        for element in elements:
            if (
                not isinstance(element, dict)
                or set(element) - {"kind", "supported", "reasonCode"}
                or not isinstance(element.get("kind"), str)
                or not isinstance(element.get("supported"), bool)
            ):
                raise BenchError(f"{sample_id}: invalid element entry")
    confidence = result.get("confidence")
    if confidence is not None:
        if not isinstance(confidence, list):
            raise BenchError(f"{sample_id}: confidence must be a list or null")
        for item in confidence:
            if (
                not isinstance(item, dict)
                or set(item) - {"scope", "value", "scale"}
                or not isinstance(item.get("scope"), str)
                or not isinstance(item.get("value"), (int, float))
                or item.get("scale")
                not in {"PROBABILITY_0_1", "PERCENT_0_100", "LOGIT_UNBOUNDED"}
            ):
                raise BenchError(f"{sample_id}: invalid confidence entry")
    timing = result.get("timing")
    if timing is not None:
        allowed = {"coldMs", "warmMs", "p50Ms", "p95Ms", "peakPssKb", "modelLoadMs", "cancelMs"}
        if not isinstance(timing, dict) or set(timing) - allowed:
            raise BenchError(f"{sample_id}: invalid timing")
        for key, value in timing.items():
            if key == "warmMs":
                if not isinstance(value, list) or not all(
                    isinstance(item, (int, float)) and item >= 0 for item in value
                ):
                    raise BenchError(f"{sample_id}: invalid timing.warmMs")
            elif not isinstance(value, (int, float)) or value < 0:
                raise BenchError(f"{sample_id}: invalid timing.{key}")
    failures = result.get("failures")
    if failures is not None:
        if not isinstance(failures, list):
            raise BenchError(f"{sample_id}: failures must be a list or null")
        for failure in failures:
            if (
                not isinstance(failure, dict)
                or set(failure) - {"code", "message"}
                or not isinstance(failure.get("code"), str)
                or not failure["code"]
            ):
                raise BenchError(f"{sample_id}: invalid failure entry")


def run_host_runner(
    repo_root: pathlib.Path,
    config: dict[str, Any],
    manifest_digest: str,
    samples: list[dict[str, Any]],
    work_dir: pathlib.Path,
    timeout_seconds: int = 900,
) -> list[dict[str, Any]]:
    runner = config["runner"]
    kind = runner.get("kind")
    script = runner.get("script")
    if kind not in {"python", "node"} or not script:
        raise BenchError(f"host runner requires kind python/node and script: {runner!r}")
    script_path = (repo_root / script).resolve()
    if not script_path.is_file():
        raise BenchError(f"runner script not found: {script}")
    request = build_request(repo_root, config, manifest_digest, samples)
    work_dir.mkdir(parents=True, exist_ok=True)
    request_path = work_dir / "request.json"
    response_path = work_dir / "response.json"
    request_path.write_text(
        json.dumps(request, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    if kind == "python":
        command = [sys.executable, str(script_path)]
    else:
        node = shutil.which("node")
        if not node:
            raise BenchError("node executable not found; install Node.js for the Tesseract.js adapter")
        command = [node, str(script_path)]
    command += ["--request", str(request_path), "--response", str(response_path)]
    try:
        completed = subprocess.run(
            command,
            cwd=str(repo_root),
            capture_output=True,
            text=True,
            timeout=timeout_seconds,
            encoding="utf-8",
            errors="replace",
        )
    except subprocess.TimeoutExpired as error:
        raise BenchError(f"runner timed out after {timeout_seconds}s") from error
    if completed.returncode != 0:
        detail = (completed.stderr or completed.stdout or "").strip()[-2000:]
        raise BenchError(f"runner failed with exit code {completed.returncode}: {detail}")
    if not response_path.is_file():
        raise BenchError("runner did not write a response file")
    payload = json.loads(response_path.read_text(encoding="utf-8"))
    return validate_result_payload(payload, config["id"], [sample["id"] for sample in samples])


def load_result_file(
    path: pathlib.Path, config_id: str, samples: list[dict[str, Any]]
) -> list[dict[str, Any]]:
    if not path.is_file():
        raise BenchError(f"device result file not found: {path}")
    payload = json.loads(path.read_text(encoding="utf-8"))
    return validate_result_payload(payload, config_id, [sample["id"] for sample in samples])
