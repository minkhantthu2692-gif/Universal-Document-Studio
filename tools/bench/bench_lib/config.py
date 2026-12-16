"""Configuration loading and complete configuration capture."""

from __future__ import annotations

import copy
import hashlib
import platform
import shutil
import subprocess
import sys
from typing import Any

from . import BenchError, HARNESS_VERSION, SCORING_RULES_VERSION
from .manifest import resolve_repo_path

VALID_RUN_MODES = {"host", "device"}
DEVICE_PROFILE_KEYS = ("model", "androidVersion", "apiLevel", "abi", "ramClass")


def _sha256_file(path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load_config(repo_root, path) -> dict[str, Any]:
    from .manifest import load_json

    config = load_json(path)
    validate_config(config)
    return config


def validate_config(config: dict[str, Any]) -> None:
    if not isinstance(config, dict):
        raise BenchError("config must be an object")
    if config.get("schemaVersion") != 1:
        raise BenchError("unsupported config schemaVersion")
    for key in (
        "id",
        "runner",
        "runMode",
        "engine",
        "preprocessing",
        "languageHints",
        "seed",
        "scoringRulesVersion",
    ):
        if key not in config:
            raise BenchError(f"config missing {key}")
    if not isinstance(config["id"], str) or not config["id"]:
        raise BenchError("config id required")
    if config["runMode"] not in VALID_RUN_MODES:
        raise BenchError(f"invalid config runMode {config['runMode']!r}")
    engine = config["engine"]
    if not isinstance(engine, dict) or not engine.get("id") or not engine.get("version"):
        raise BenchError("config.engine requires id and version")
    if not isinstance(config["runner"], dict) or not config["runner"].get("kind"):
        raise BenchError("config.runner requires kind")
    if config["scoringRulesVersion"] != SCORING_RULES_VERSION:
        raise BenchError(
            f"config scoringRulesVersion {config['scoringRulesVersion']!r} does not match harness "
            f"rules version {SCORING_RULES_VERSION}"
        )
    if not isinstance(config["seed"], int):
        raise BenchError("config.seed must be an integer")
    if not isinstance(config["languageHints"], list):
        raise BenchError("config.languageHints must be a list")
    if not isinstance(config["preprocessing"], dict) or "variant" not in config["preprocessing"]:
        raise BenchError("config.preprocessing requires variant")


def validate_device_profile(profile: Any) -> dict[str, Any]:
    if not isinstance(profile, dict):
        raise BenchError("device profile must be an object")
    missing = [key for key in DEVICE_PROFILE_KEYS if key not in profile or profile[key] in (None, "")]
    if missing:
        raise BenchError(f"device profile missing required fields: {', '.join(missing)}")
    return dict(profile)


def git_commit(repo_root) -> str:
    try:
        result = subprocess.run(
            ["git", "rev-parse", "HEAD"],
            cwd=str(repo_root),
            capture_output=True,
            text=True,
            timeout=30,
        )
    except (OSError, subprocess.SubprocessError) as error:
        raise BenchError(f"cannot read git commit: {error}") from error
    commit = result.stdout.strip()
    if result.returncode != 0 or len(commit) < 7:
        raise BenchError(f"cannot read git commit: {result.stderr.strip()}")
    return commit


def host_profile() -> dict[str, Any]:
    node_version = None
    node = shutil.which("node")
    if node:
        try:
            probe = subprocess.run(
                [node, "--version"], capture_output=True, text=True, timeout=15
            )
            if probe.returncode == 0:
                node_version = probe.stdout.strip()
        except (OSError, subprocess.SubprocessError):
            node_version = None
    return {
        "system": platform.system(),
        "machine": platform.machine(),
        "python": platform.python_version(),
        "node": node_version,
        "logicalCpus": __import__("os").cpu_count(),
        "hostOnly": True,
    }


def _capture_model(repo_root, model: Any) -> dict[str, Any] | None:
    if model is None:
        return None
    if not isinstance(model, dict):
        raise BenchError("config.model must be an object or null")
    captured = copy.deepcopy(model)
    files = []
    for entry in model.get("files", []):
        if not isinstance(entry, dict) or not entry.get("path") or not entry.get("sha256"):
            raise BenchError("model.files entries require path and sha256")
        path = resolve_repo_path(repo_root, entry["path"])
        if not path.is_file():
            raise BenchError(
                f"model file unavailable: {entry['path']} (copy it into the git-ignored .local/ "
                "directory as described in tools/bench/README.md)"
            )
        actual = _sha256_file(path)
        if actual != entry["sha256"]:
            raise BenchError(
                f"model sha256 mismatch for {entry['path']}: expected {entry['sha256']}, got {actual}"
            )
        enriched = dict(entry)
        enriched["bytes"] = path.stat().st_size
        files.append(enriched)
    captured["files"] = files
    return captured


def _capture_packs(repo_root, packs: Any) -> list[dict[str, Any]]:
    if packs is None:
        return []
    if not isinstance(packs, list):
        raise BenchError("config.packs must be a list")
    captured = []
    for pack in packs:
        if not isinstance(pack, dict):
            raise BenchError("pack entries must be objects")
        entry = copy.deepcopy(pack)
        if pack.get("path"):
            path = resolve_repo_path(repo_root, pack["path"])
            if not path.is_file():
                raise BenchError(f"pack file unavailable: {pack['path']}")
            actual = _sha256_file(path)
            if pack.get("sha256") and actual != pack["sha256"]:
                raise BenchError(f"pack sha256 mismatch for {pack['path']}")
            entry["sha256"] = actual
            entry["bytes"] = path.stat().st_size
        captured.append(entry)
    return captured


def capture_config(
    repo_root,
    config: dict[str, Any],
    manifest_digest: str,
    device_profile: dict[str, Any] | None = None,
) -> dict[str, Any]:
    """Return a complete, validated configuration block; fail closed on gaps."""
    validate_config(config)
    if config["runMode"] == "device":
        device = validate_device_profile(device_profile)
    else:
        device = None
        if device_profile is not None:
            raise BenchError("device profile supplied for a host configuration")
    captured = {
        "schemaVersion": 1,
        "harnessVersion": HARNESS_VERSION,
        "scoringRulesVersion": config["scoringRulesVersion"],
        "gitCommit": git_commit(repo_root),
        "corpusManifestSha256": manifest_digest,
        "id": config["id"],
        "description": config.get("description", ""),
        "runMode": config["runMode"],
        "engine": copy.deepcopy(config["engine"]),
        "model": _capture_model(repo_root, config.get("model")),
        "packs": _capture_packs(repo_root, config.get("packs")),
        "preprocessing": copy.deepcopy(config["preprocessing"]),
        "languageHints": list(config["languageHints"]),
        "parameters": copy.deepcopy(config.get("parameters", {})),
        "tracks": copy.deepcopy(config.get("tracks")),
        "seed": config["seed"],
        "runner": {
            "kind": config["runner"].get("kind"),
            "script": config["runner"].get("script"),
            "moduleRoot": config["runner"].get("moduleRoot"),
            "instrumentation": config["runner"].get("instrumentation"),
        },
    }
    if config["runMode"] == "host":
        captured["hostProfile"] = host_profile()
        captured["deviceProfile"] = None
    else:
        captured["hostProfile"] = None
        captured["deviceProfile"] = device
    return captured
