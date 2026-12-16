"""Manifest loading and validation for the extraction benchmark (schema v1)."""

from __future__ import annotations

import hashlib
import json
import pathlib
import re
from typing import Any

from . import STRUCTURE_TRACKS, SUPPORTED_TRACKS, TEXT_TRACKS

ID_PATTERN = re.compile(r"^[a-z0-9]+(-[a-z0-9]+)*(\.[a-z0-9]+(-[a-z0-9]+)*)+$")
SHA_PATTERN = re.compile(r"^[a-f0-9]{64}$")
DATE_PATTERN = re.compile(r"^[0-9]{4}-[0-9]{2}-[0-9]{2}$")
VALID_SCRIPTS = {"Latn", "Mymr", "mixed", "symbol", "und"}
VALID_DEGRADATIONS = {
    "none",
    "blur",
    "motion_blur",
    "noise",
    "jpeg",
    "low_res",
    "low_contrast",
    "shadow",
    "glare",
    "rotate",
    "perspective",
    "curved",
    "partial",
}
VALID_LAYOUTS = {"single_column", "multi_column", "irregular", "borderless", "merged_cells"}
VALID_DIFFICULTIES = {"clean", "typical", "hard"}
VALID_EXPECTATIONS = {"supported_candidate", "known_unsupported"}
VALID_STYLES = {"print", "cursive", "mixed", "und", None}
VALID_TRUTH_KINDS = {
    "generator_text",
    "ink_derived",
    "human_transcribed",
    "published",
    "expected_error",
}
VALID_PROVENANCE_KINDS = {"synthetic", "licensed", "consented"}


class ManifestError(RuntimeError):
    """Raised when a manifest or corpus file fails validation."""


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: pathlib.Path) -> str:
    return sha256_bytes(path.read_bytes())


def repo_relative(repo_root: pathlib.Path, path: pathlib.Path) -> pathlib.Path:
    resolved_root = repo_root.resolve()
    resolved = path.resolve()
    try:
        resolved.relative_to(resolved_root)
    except ValueError as error:
        raise ManifestError(f"path escapes the repository root: {path}") from error
    return resolved


def resolve_repo_path(repo_root: pathlib.Path, relative: str) -> pathlib.Path:
    if not relative or pathlib.PurePath(relative).is_absolute() or ".." in pathlib.PurePath(relative).parts:
        raise ManifestError(f"path must be repository-relative without '..': {relative!r}")
    path = (repo_root / relative)
    return repo_relative(repo_root, path)


def _require(condition: bool, message: str) -> None:
    if not condition:
        raise ManifestError(message)


def _validate_truth_ref(repo_root: pathlib.Path, label: str, ref: Any, sample_track: str) -> None:
    _require(isinstance(ref, dict), f"{label}: truth reference must be an object")
    for key in ("kind", "ref", "format", "sha256"):
        _require(key in ref, f"{label}: truth reference missing {key}")
    _require(ref["kind"] in VALID_TRUTH_KINDS, f"{label}: invalid truth kind {ref['kind']!r}")
    _require(isinstance(ref["format"], str) and ref["format"], f"{label}: truth format missing")
    _require(
        isinstance(ref["sha256"], str) and SHA_PATTERN.match(ref["sha256"]) is not None,
        f"{label}: truth sha256 malformed",
    )
    path = resolve_repo_path(repo_root, ref["ref"])
    _require(path.is_file(), f"{label}: truth file not found: {ref['ref']}")
    _require(
        sha256_file(path) == ref["sha256"],
        f"{label}: truth sha256 mismatch for {ref['ref']}",
    )
    if sample_track == "malformed":
        _require(
            ref["kind"] == "expected_error",
            f"{label}: malformed samples require expected_error ground truth",
        )
        payload = json.loads(path.read_text(encoding="utf-8"))
        codes = payload.get("acceptedCodes")
        _require(
            isinstance(codes, list) and codes and all(isinstance(c, str) and c for c in codes),
            f"{label}: expected_error requires non-empty acceptedCodes",
        )
        _require(
            isinstance(payload.get("mustNotEmit"), list),
            f"{label}: expected_error requires mustNotEmit list",
        )
    elif sample_track in TEXT_TRACKS:
        _require(
            ref["kind"] in {"generator_text", "human_transcribed", "published"},
            f"{label}: text track requires a text ground-truth kind",
        )
        _require(ref["format"] == "text/nfc", f"{label}: text ground truth must be text/nfc")
    elif sample_track in STRUCTURE_TRACKS:
        _require(
            ref["kind"] == "ink_derived",
            f"{label}: structure track requires ink_derived ground truth",
        )
        _require(
            ref["format"] == "application/json",
            f"{label}: structure ground truth must be application/json",
        )


def validate_manifest(repo_root: pathlib.Path, manifest: dict[str, Any]) -> None:
    """Validate the committed smoke/golden manifest; fail closed on any violation."""
    _require(isinstance(manifest, dict), "manifest must be an object")
    _require(manifest.get("schemaVersion") == 1, "unsupported manifest schemaVersion")
    for key in ("corpusId", "created", "description", "pathBase", "samples"):
        _require(key in manifest, f"manifest missing {key}")
    _require(manifest["pathBase"] == "repo-root", "manifest pathBase must be repo-root")
    _require(
        isinstance(manifest["created"], str) and DATE_PATTERN.match(manifest["created"]),
        "manifest created must be YYYY-MM-DD",
    )
    samples = manifest["samples"]
    _require(isinstance(samples, list) and samples, "manifest samples must be a non-empty list")

    seen_ids: set[str] = set()
    for index, sample in enumerate(samples):
        _require(isinstance(sample, dict), f"sample {index} must be an object")
        label = f"sample {sample.get('id', index)}"
        for key in (
            "id",
            "track",
            "file",
            "sha256",
            "media",
            "provenance",
            "labels",
            "groundTruth",
            "structure",
            "notes",
        ):
            _require(key in sample, f"{label}: missing {key}")
        sample_id = sample["id"]
        _require(
            isinstance(sample_id, str) and ID_PATTERN.match(sample_id) is not None,
            f"{label}: invalid id",
        )
        _require(sample_id not in seen_ids, f"duplicate sample id: {sample_id}")
        seen_ids.add(sample_id)

        track = sample["track"]
        _require(track in SUPPORTED_TRACKS, f"{label}: invalid track {track!r}")

        file_path = resolve_repo_path(repo_root, sample["file"])
        _require(file_path.is_file(), f"{label}: corpus file not found: {sample['file']}")
        _require(
            isinstance(sample["sha256"], str) and SHA_PATTERN.match(sample["sha256"]) is not None,
            f"{label}: sha256 malformed",
        )
        _require(
            sha256_file(file_path) == sample["sha256"],
            f"{label}: sha256 mismatch for {sample['file']}",
        )

        media = sample["media"]
        _require(isinstance(media, dict), f"{label}: media must be an object")
        _require(
            isinstance(media.get("mime"), str) and media["mime"],
            f"{label}: media.mime missing",
        )
        for dim in ("width", "height"):
            value = media.get(dim)
            _require(
                value is None or (isinstance(value, int) and value > 0),
                f"{label}: media.{dim} must be a positive integer or null",
            )

        provenance = sample["provenance"]
        _require(isinstance(provenance, dict), f"{label}: provenance must be an object")
        kind = provenance.get("kind")
        _require(kind in VALID_PROVENANCE_KINDS, f"{label}: invalid provenance kind {kind!r}")
        _require(
            isinstance(provenance.get("license"), str) and provenance["license"],
            f"{label}: provenance license required",
        )
        _require("consent" in provenance, f"{label}: provenance consent key required")
        if kind == "synthetic":
            _require(
                isinstance(provenance.get("generator"), str) and provenance["generator"],
                f"{label}: synthetic provenance requires generator",
            )
        elif kind == "licensed":
            for key in ("dataset", "revision", "fetcher"):
                _require(
                    isinstance(provenance.get(key), str) and provenance[key],
                    f"{label}: licensed provenance requires {key}",
                )
        else:
            _require(
                isinstance(provenance.get("consent"), str) and provenance["consent"],
                f"{label}: consented provenance requires a consent record",
            )

        labels = sample["labels"]
        _require(isinstance(labels, dict), f"{label}: labels must be an object")
        scripts = labels.get("script")
        _require(
            isinstance(scripts, list) and scripts and all(item in VALID_SCRIPTS for item in scripts),
            f"{label}: invalid script labels",
        )
        degradations = labels.get("degradation")
        _require(
            isinstance(degradations, list)
            and degradations
            and all(item in VALID_DEGRADATIONS for item in degradations),
            f"{label}: invalid degradation labels",
        )
        _require(labels.get("layout") in VALID_LAYOUTS, f"{label}: invalid layout label")
        _require(labels.get("difficulty") in VALID_DIFFICULTIES, f"{label}: invalid difficulty label")
        _require(
            labels.get("expectation") in VALID_EXPECTATIONS,
            f"{label}: invalid expectation label",
        )
        _require(
            labels.get("handwritingStyle", None) in VALID_STYLES,
            f"{label}: invalid handwritingStyle label",
        )

        ground_truth = sample["groundTruth"]
        structure = sample["structure"]
        _require(
            ground_truth is not None or structure is not None,
            f"{label}: groundTruth or structure required",
        )
        if ground_truth is not None:
            _validate_truth_ref(repo_root, f"{label}.groundTruth", ground_truth, track)
        if structure is not None:
            _validate_truth_ref(repo_root, f"{label}.structure", structure, track)
        if track in TEXT_TRACKS:
            _require(ground_truth is not None, f"{label}: text track requires groundTruth")
        if track in ("layout", "table", "math"):
            _require(structure is not None, f"{label}: structure track requires structure truth")
        _require(isinstance(sample["notes"], str), f"{label}: notes must be a string")


def validate_external_manifest(repo_root: pathlib.Path, manifest: dict[str, Any]) -> None:
    _require(isinstance(manifest, dict), "external manifest must be an object")
    _require(manifest.get("schemaVersion") == 1, "unsupported external manifest schemaVersion")
    for key in ("corpusId", "created", "description", "samples"):
        _require(key in manifest, f"external manifest missing {key}")
    samples = manifest["samples"]
    _require(isinstance(samples, list) and samples, "external manifest samples required")
    seen: set[str] = set()
    for sample in samples:
        sample_id = sample.get("id")
        _require(
            isinstance(sample_id, str) and ID_PATTERN.match(sample_id) is not None,
            f"external sample id invalid: {sample_id!r}",
        )
        _require(sample_id not in seen, f"duplicate external sample id: {sample_id}")
        seen.add(sample_id)
        _require(sample.get("track") in SUPPORTED_TRACKS, f"{sample_id}: invalid track")
        _require(
            isinstance(sample.get("sha256"), str) and SHA_PATTERN.match(sample["sha256"]) is not None,
            f"{sample_id}: sha256 malformed",
        )
        metadata = resolve_repo_path(repo_root, sample.get("localMetadata", ""))
        _require(
            str(sample.get("localMetadata", "")).replace("\\", "/").startswith("tools/"),
            f"{sample_id}: localMetadata must point under tools/",
        )
        _require(
            metadata.name == "metadata.json" and ".local" in metadata.parts,
            f"{sample_id}: localMetadata must be a git-ignored local metadata.json",
        )
        provenance = sample.get("provenance", {})
        _require(provenance.get("kind") == "licensed", f"{sample_id}: external provenance must be licensed")
        for key in ("dataset", "revision", "license"):
            _require(
                isinstance(provenance.get(key), str) and provenance[key],
                f"{sample_id}: external provenance requires {key}",
            )
        _require(provenance.get("consent") is None, f"{sample_id}: licensed corpus must not claim consent")
        _require(isinstance(sample.get("sourceSampleId"), str) and sample["sourceSampleId"], f"{sample_id}: sourceSampleId required")
        labels = sample.get("labels", {})
        _require(isinstance(labels, dict), f"{sample_id}: labels required")
        _require(
            isinstance(labels.get("script"), list)
            and labels["script"]
            and all(item in VALID_SCRIPTS for item in labels["script"]),
            f"{sample_id}: invalid script labels",
        )


def load_json(path: pathlib.Path) -> dict[str, Any]:
    return json.loads(path.read_text(encoding="utf-8"))


def load_manifest(repo_root: pathlib.Path, path: pathlib.Path | None = None) -> dict[str, Any]:
    manifest_path = path or (repo_root / "tools" / "bench" / "manifest.json")
    manifest = load_json(manifest_path)
    validate_manifest(repo_root, manifest)
    return manifest


def load_external_manifest(
    repo_root: pathlib.Path, path: pathlib.Path | None = None
) -> dict[str, Any]:
    external_path = path or (repo_root / "tools" / "bench" / "manifest.external.json")
    external = load_json(external_path)
    validate_external_manifest(repo_root, external)
    return external


def manifest_hash(repo_root: pathlib.Path, manifest_path: pathlib.Path, include_external: bool = False) -> str:
    digest = hashlib.sha256()
    digest.update(manifest_path.read_bytes())
    if include_external:
        external_path = repo_root / "tools" / "bench" / "manifest.external.json"
        if external_path.is_file():
            digest.update(b"\0external\0")
            digest.update(external_path.read_bytes())
    return digest.hexdigest()


def resolve_external_samples(
    repo_root: pathlib.Path, external: dict[str, Any]
) -> tuple[list[dict[str, Any]], list[dict[str, str]]]:
    """Resolve external samples from local fetcher output; unresolved samples are reported."""
    resolved: list[dict[str, Any]] = []
    unresolved: list[dict[str, str]] = []
    metadata_cache: dict[str, dict[str, Any] | None] = {}
    for sample in external["samples"]:
        metadata_rel = sample["localMetadata"]
        if metadata_rel not in metadata_cache:
            path = repo_root / metadata_rel
            metadata_cache[metadata_rel] = (
                json.loads(path.read_text(encoding="utf-8"))
                if path.is_file()
                else None
            )
        metadata = metadata_cache[metadata_rel]
        fetcher = sample["provenance"].get("fetcher", "the pinned fetcher")
        if metadata is None:
            unresolved.append(
                {
                    "id": sample["id"],
                    "reason": f"local metadata missing; run node {fetcher}",
                }
            )
            continue
        entry = next(
            (item for item in metadata.get("samples", []) if item.get("id") == sample["sourceSampleId"]),
            None,
        )
        if entry is None or not entry.get("image") or not entry.get("text"):
            unresolved.append({"id": sample["id"], "reason": "local metadata entry incomplete"})
            continue
        file_path = repo_root / "tools" / "handwriting_spike" / entry["image"]
        file_path = repo_relative(repo_root, file_path)
        if not file_path.is_file():
            unresolved.append(
                {
                    "id": sample["id"],
                    "reason": f"local image missing; run node {fetcher}",
                }
            )
            continue
        actual = sha256_file(file_path)
        if actual != sample["sha256"]:
            raise ManifestError(
                f"{sample['id']}: local image sha256 mismatch (expected {sample['sha256']}, got {actual})"
            )
        resolved.append(
            {
                **sample,
                "file": file_path.relative_to(repo_root.resolve()).as_posix(),
                "_groundTruthText": entry["text"],
                "_resolvedExternal": True,
            }
        )
    return resolved, unresolved
