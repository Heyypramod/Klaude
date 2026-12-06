"""Claude Code statusLine command. Pass an output path as the first argument."""
import json
import os
from pathlib import Path
import sys
import tempfile
import time

limits = json.load(sys.stdin).get("rate_limits", {})
windows = {name: {key: limits[name][key] for key in ("used_percentage", "resets_at")}
           for name in ("five_hour", "seven_day") if isinstance(limits.get(name), dict)
           and all(key in limits[name] for key in ("used_percentage", "resets_at"))}
destination = Path(sys.argv[1]).expanduser()
with tempfile.NamedTemporaryFile(mode="w", dir=destination.parent, delete=False) as output:
    json.dump({"captured_at": int(time.time()), "rate_limits": windows}, output)
try:
    os.replace(output.name, destination)
finally:
    Path(output.name).unlink(missing_ok=True)
print(" � ".join(f"{label} {windows[name]['used_percentage']}%" for name, label in
                 (("five_hour", "5h"), ("seven_day", "7d")) if name in windows))
