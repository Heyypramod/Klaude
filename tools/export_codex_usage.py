"""Export Codex CLI rate limits for Klaude.

The Codex CLI records the rate-limit snapshot it receives from the server in its session logs
(~/.codex/sessions/**/rollout-*.jsonl, "token_count" events). This script reads the newest
snapshot and writes only the quota fields:

    {"captured_at": <epoch s>, "rate_limits": {"primary": {"used_percent", "window_minutes",
     "resets_at"}, "secondary": {...}}}

Nothing else from the log (prompts, paths, account data) is copied. Usage:

    python3 tools/export_codex_usage.py ~/klaude-codex.json [--codex-home ~/.codex]

The log format belongs to the Codex CLI and can change between versions; if no snapshot is found
the script exits with an error instead of writing guessed numbers.
"""
import argparse
import json
import os
from datetime import datetime
from pathlib import Path
import sys
import tempfile


def epoch(stamp):
    try:
        return int(datetime.fromisoformat(str(stamp).replace("Z", "+00:00")).timestamp())
    except ValueError:
        return None


def window(raw, captured):
    if not isinstance(raw, dict) or "used_percent" not in raw or not raw.get("window_minutes"):
        return None
    reset = raw.get("resets_at")
    if reset is None and raw.get("resets_in_seconds") is not None:
        reset = captured + int(raw["resets_in_seconds"])
    if reset is None:
        return None
    return {"used_percent": float(raw["used_percent"]), "window_minutes": int(raw["window_minutes"]),
            "resets_at": int(reset)}


def newest_snapshot(home):
    logs = sorted(Path(home, "sessions").rglob("rollout-*.jsonl"), key=lambda p: p.stat().st_mtime, reverse=True)
    for log in logs[:20]:
        found = None
        with open(log, encoding="utf-8", errors="replace") as lines:
            for line in lines:
                if '"rate_limits"' not in line:
                    continue
                try:
                    event = json.loads(line)
                except json.JSONDecodeError:
                    continue
                payload = event.get("payload") if isinstance(event.get("payload"), dict) else event
                limits = payload.get("rate_limits") if isinstance(payload, dict) else None
                captured = epoch(event.get("timestamp")) or int(log.stat().st_mtime)
                if isinstance(limits, dict):
                    found = (captured, limits)
        if found:
            return found
    return None


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("output")
    parser.add_argument("--codex-home", default=os.environ.get("CODEX_HOME", "~/.codex"))
    args = parser.parse_args()
    snapshot = newest_snapshot(Path(args.codex_home).expanduser())
    if snapshot is None:
        sys.exit("No Codex rate-limit snapshot found. Run a Codex CLI session first.")
    captured, limits = snapshot
    windows = {name: w for name in ("primary", "secondary") if (w := window(limits.get(name), captured))}
    if not windows:
        sys.exit("The newest Codex snapshot has no usable windows.")
    destination = Path(args.output).expanduser()
    with tempfile.NamedTemporaryFile(mode="w", dir=destination.parent, delete=False) as output:
        json.dump({"captured_at": captured, "rate_limits": windows}, output)
    try:
        os.replace(output.name, destination)
    finally:
        Path(output.name).unlink(missing_ok=True)
    print(" · ".join(f"{name} {w['used_percent']:.0f}%" for name, w in windows.items()))


if __name__ == "__main__":
    main()
