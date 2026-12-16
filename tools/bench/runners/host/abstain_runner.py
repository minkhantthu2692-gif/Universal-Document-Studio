#!/usr/bin/env python3
"""Reference abstention runner for the extraction benchmark contract.

It reads a runner request JSON, writes a schema-v1 result JSON, and never invents text,
regions, tables, maths or confidence. Every sample receives a typed abstention failure.
This is a contract-check adapter, not an extraction engine.
"""

from __future__ import annotations

import argparse
import json
import pathlib


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--request", required=True)
    parser.add_argument("--response", required=True)
    args = parser.parse_args()

    request = json.loads(pathlib.Path(args.request).read_text(encoding="utf-8"))
    config_id = request["configId"]
    results = []
    for sample in request["samples"]:
        results.append(
            {
                "sampleId": sample["id"],
                "configId": config_id,
                "text": None,
                "regions": None,
                "table": None,
                "math": None,
                "elements": [
                    {
                        "kind": sample["track"],
                        "supported": False,
                        "reasonCode": "REFERENCE_ABSTAIN",
                    }
                ],
                "confidence": None,
                "timing": None,
                "failures": [
                    {
                        "code": "UNSUPPORTED_BY_REFERENCE_RUNNER",
                        "message": "Reference runner abstains and emits no content.",
                    }
                ],
            }
        )
    payload = {"schemaVersion": 1, "configId": config_id, "results": results}
    pathlib.Path(args.response).write_text(
        json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
