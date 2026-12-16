#!/usr/bin/env python3
"""Unified extraction benchmark orchestrator (P2.16).

Modes:
  validate  Validate manifest, external manifest, thresholds and schemas.
  smoke     Run the committed smoke corpus with a host configuration and score it.
  full      Run committed + resolved external samples; unresolved external samples are reported.
  device    Score on-device results produced by the opt-in Android probe, or emit its request.
  verify    Compare a candidate summary against a recorded baseline; fail on regression.
  record    Copy a run's summary/config into tools/bench/baselines/<id>/.

No mode ratifies an accuracy threshold and no mode reports a single headline score.
"""

from __future__ import annotations

import argparse
import datetime
import json
import pathlib
import re
import sys
import tempfile
from typing import Any

BENCH_DIR = pathlib.Path(__file__).resolve().parent
REPO_ROOT = BENCH_DIR.parents[1]
sys.path.insert(0, str(BENCH_DIR))

from bench_lib import BenchError, SCORING_RULES_VERSION  # noqa: E402
from bench_lib.config import capture_config, git_commit, load_config  # noqa: E402
from bench_lib.manifest import (  # noqa: E402
    ManifestError,
    load_external_manifest,
    load_json,
    load_manifest,
    manifest_hash,
    resolve_external_samples,
)
from bench_lib.report import build_summary, render_markdown, write_result_dir  # noqa: E402
from bench_lib.runners import build_request, load_result_file, run_host_runner  # noqa: E402
from bench_lib.verify import verify_summary  # noqa: E402

SAFE_ID = re.compile(r"^[a-z0-9][a-z0-9._-]*$")


def validate_thresholds(thresholds: dict[str, Any]) -> None:
    if not isinstance(thresholds, dict) or thresholds.get("schemaVersion") != 1:
        raise BenchError("unsupported thresholds schemaVersion")
    for key in ("minAggregateSamples", "regressionTolerance", "rules"):
        if key not in thresholds:
            raise BenchError(f"thresholds missing {key}")
    if not isinstance(thresholds["rules"], list):
        raise BenchError("thresholds.rules must be a list")
    seen = set()
    for rule in thresholds["rules"]:
        for key in ("id", "track", "slice", "metric", "operator", "value", "minSamples", "ci", "status", "note"):
            if key not in rule:
                raise BenchError(f"threshold rule missing {key}: {rule}")
        if rule["id"] in seen:
            raise BenchError(f"duplicate threshold id: {rule['id']}")
        seen.add(rule["id"])
        if rule["status"] not in {"proposed", "ratified"}:
            raise BenchError(f"invalid threshold status for {rule['id']}")
        if rule["status"] == "proposed" and rule["value"] is not None:
            raise BenchError(f"proposed threshold {rule['id']} must not carry a value")
        if rule["operator"] not in {"<=", ">="}:
            raise BenchError(f"invalid operator for {rule['id']}")
        if not isinstance(rule["minSamples"], int) or rule["minSamples"] < 1:
            raise BenchError(f"invalid minSamples for {rule['id']}")
        if rule["ci"] not in {"none", "bootstrap-95-upper", "bootstrap-95-lower"}:
            raise BenchError(f"invalid ci rule for {rule['id']}")


def load_thresholds(repo_root: pathlib.Path) -> dict[str, Any]:
    thresholds = load_json(repo_root / "tools" / "bench" / "thresholds.json")
    validate_thresholds(thresholds)
    return thresholds


def rel_config(repo_root: pathlib.Path, path: pathlib.Path) -> str:
    try:
        return path.resolve().relative_to(repo_root.resolve()).as_posix()
    except ValueError:
        return str(path)


def command_validate(args: argparse.Namespace) -> int:
    repo_root = args.repo_root
    manifest = load_manifest(repo_root)
    external = load_external_manifest(repo_root)
    thresholds = load_thresholds(repo_root)
    for schema in sorted((repo_root / "tools" / "bench" / "schema").glob("*.json")):
        load_json(schema)
    print(
        f"manifest ok: {len(manifest['samples'])} smoke samples; "
        f"external ok: {len(external['samples'])} samples; "
        f"thresholds ok: {len(thresholds['rules'])} proposed rules; schemas parse"
    )
    return 0


def _filter_samples(samples: list[dict[str, Any]], config: dict[str, Any]) -> list[dict[str, Any]]:
    tracks = config.get("tracks")
    if tracks is None:
        return list(samples)
    return [sample for sample in samples if sample["track"] in tracks]


def _run_and_score(
    args: argparse.Namespace,
    mode: str,
    use_external: bool,
    config_path: pathlib.Path,
    out_dir: pathlib.Path,
) -> int:
    repo_root = args.repo_root
    manifest_path = repo_root / "tools" / "bench" / "manifest.json"
    manifest = load_manifest(repo_root, manifest_path)
    thresholds = load_thresholds(repo_root)
    config = load_config(repo_root, config_path)
    samples = list(manifest["samples"])
    unresolved: list[dict[str, str]] = []
    digest = manifest_hash(repo_root, manifest_path, include_external=use_external)
    if use_external:
        external = load_external_manifest(repo_root)
        resolved, unresolved = resolve_external_samples(repo_root, external)
        samples.extend(resolved)
    excluded_tracks = sorted(
        {sample["track"] for sample in samples if sample not in _filter_samples([sample], config)}
    )
    selected = _filter_samples(samples, config)

    date = datetime.date.today().isoformat()
    commit = git_commit(repo_root)
    config_id = re.sub(r"[^a-zA-Z0-9._-]", "-", config["id"])
    run_id = f"{date}-{config_id}-{digest[:8]}-{commit[:7]}"
    config_rel = rel_config(repo_root, config_path)
    try:
        out_rel = out_dir.resolve().relative_to(repo_root.resolve()).as_posix()
    except ValueError:
        out_rel = "<out-dir>"
    reproduce = [
        f"python tools/bench/bench.py {mode} --config {config_rel} --out {out_rel}"
    ]

    if mode == "device":
        if args.emit_request:
            request = build_request(repo_root, config, digest, selected)
            emit_path = pathlib.Path(args.emit_request)
            emit_path.write_text(
                json.dumps(request, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
            )
            print(f"wrote device probe request with {len(selected)} samples to {emit_path}")
            return 0
        if not args.results or not args.device_profile:
            raise BenchError("device mode requires --results <file> and --device-profile <file>")
        device_profile = load_json(pathlib.Path(args.device_profile))
        captured = capture_config(repo_root, config, digest, device_profile=device_profile)
        raw_results = load_result_file(pathlib.Path(args.results), config["id"], selected)
        reproduce = [
            "python tools/bench/bench.py device --config "
            f"{config_rel} --results <device-results.json> --device-profile <profile.json> "
            f"--out {out_rel}"
        ]
    else:
        if getattr(args, "results", None):
            raise BenchError("--results is only valid in device mode")
        captured = capture_config(repo_root, config, digest)
        with tempfile.TemporaryDirectory(prefix="uds-bench-") as temporary:
            raw_results = run_host_runner(
                repo_root,
                config,
                digest,
                selected,
                pathlib.Path(temporary),
                timeout_seconds=int(config.get("timeoutSeconds", 900)),
            )

    summary = build_summary(
        repo_root,
        selected,
        digest,
        captured,
        raw_results,
        thresholds,
        run_id,
        date,
        reproduce,
        unresolved_external=unresolved,
    )
    if excluded_tracks:
        summary["corpus"]["excludedByConfigTracks"] = excluded_tracks
        summary["limitations"].append(
            "Samples in tracks omitted by config.tracks were not run by this configuration: "
            + ", ".join(excluded_tracks)
        )
    result_dir = out_dir / run_id
    write_result_dir(result_dir, captured, raw_results, summary, write_raw=True)
    print(f"run {run_id}")
    print(f"summary: {result_dir / 'summary.md'}")
    track_counts = ", ".join(f"{key}={value['n']}" for key, value in summary["tracks"].items())
    print(f"tracks: {track_counts}")
    print(f"sample failures: {summary['robustness']['failedSamples']}/{summary['robustness']['totalSamples']}")
    return 0


def command_smoke(args: argparse.Namespace) -> int:
    config_path = args.config or (args.repo_root / "tools" / "bench" / "configs" / "abstain-reference.smoke.json")
    out_dir = args.out or (args.repo_root / "tools" / "bench" / "results")
    return _run_and_score(args, "smoke", False, pathlib.Path(config_path), pathlib.Path(out_dir))


def command_full(args: argparse.Namespace) -> int:
    if not args.config:
        raise BenchError("full mode requires --config (a licensed-corpus configuration)")
    out_dir = args.out or (args.repo_root / "tools" / "bench" / "results")
    return _run_and_score(args, "full", True, pathlib.Path(args.config), pathlib.Path(out_dir))


def command_device(args: argparse.Namespace) -> int:
    if not args.config:
        raise BenchError("device mode requires --config")
    out_dir = args.out or (args.repo_root / "tools" / "bench" / "results")
    return _run_and_score(args, "device", False, pathlib.Path(args.config), pathlib.Path(out_dir))


def _summary_path(path: pathlib.Path) -> pathlib.Path:
    return path / "summary.json" if path.is_dir() else path


def command_verify(args: argparse.Namespace) -> int:
    candidate = load_json(_summary_path(pathlib.Path(args.candidate)))
    baseline = load_json(_summary_path(pathlib.Path(args.baseline)))
    tolerance = args.tolerance
    if tolerance is None:
        tolerance = float(load_thresholds(args.repo_root)["regressionTolerance"])
    result = verify_summary(baseline, candidate, tolerance)
    print(json.dumps(result, ensure_ascii=False, indent=2, sort_keys=True))
    return 0 if result["passed"] else 1


def command_record(args: argparse.Namespace) -> int:
    run_path = pathlib.Path(args.run)
    if not SAFE_ID.match(args.id):
        raise BenchError("baseline id must match [a-z0-9][a-z0-9._-]*")
    source = run_path if run_path.is_dir() else run_path.parent
    summary = load_json(_summary_path(run_path))
    for key in ("schemaVersion", "reportVersion", "runId", "scope", "config", "corpus", "tracks"):
        if key not in summary:
            raise BenchError(f"run summary missing {key}; refusing to record")
    out_root = pathlib.Path(args.out) if args.out else (args.repo_root / "tools" / "bench" / "baselines")
    target = out_root / args.id
    target.mkdir(parents=True, exist_ok=True)
    for name in ("summary.json", "summary.md", "config.json"):
        source_file = source / name
        if not source_file.is_file():
            raise BenchError(f"run directory missing {name}: {source}")
        (target / name).write_bytes(source_file.read_bytes())
    # Keep the markdown in sync with the recorded summary.
    (target / "summary.md").write_text(render_markdown(summary), encoding="utf-8")
    print(f"recorded baseline {args.id} at {target}")
    return 0


def build_parser(repo_root: pathlib.Path) -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="Unified extraction benchmark (P2.16)")
    parser.add_argument("--repo-root", type=pathlib.Path, default=REPO_ROOT, help=argparse.SUPPRESS)
    sub = parser.add_subparsers(dest="mode", required=True)

    validate = sub.add_parser("validate", help="validate manifests, thresholds and schemas")
    validate.set_defaults(func=command_validate)

    smoke = sub.add_parser("smoke", help="run the committed smoke corpus")
    smoke.add_argument("--config", default=None)
    smoke.add_argument("--out", default=None)
    smoke.set_defaults(func=command_smoke)

    full = sub.add_parser("full", help="run committed + resolved external samples")
    full.add_argument("--config", required=True)
    full.add_argument("--out", default=None)
    full.set_defaults(func=command_full)

    device = sub.add_parser("device", help="score device probe results or emit a probe request")
    device.add_argument("--config", required=True)
    device.add_argument("--results", default=None)
    device.add_argument("--device-profile", default=None)
    device.add_argument("--emit-request", default=None)
    device.add_argument("--out", default=None)
    device.set_defaults(func=command_device)

    verify = sub.add_parser("verify", help="verify a candidate summary against a baseline")
    verify.add_argument("--candidate", required=True)
    verify.add_argument("--baseline", required=True)
    verify.add_argument("--tolerance", type=float, default=None)
    verify.set_defaults(func=command_verify)

    record = sub.add_parser("record", help="record a run summary as a baseline")
    record.add_argument("--run", required=True)
    record.add_argument("--id", required=True)
    record.add_argument("--out", default=None)
    record.set_defaults(func=command_record)
    return parser


def main(argv: list[str] | None = None) -> int:
    parser = build_parser(REPO_ROOT)
    args = parser.parse_args(argv)
    args.repo_root = args.repo_root.resolve()
    try:
        return int(args.func(args))
    except (BenchError, ManifestError) as error:
        print(f"error: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
