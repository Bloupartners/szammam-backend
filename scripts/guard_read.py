#!/usr/bin/env python3
"""PreToolUse hook for Read: block whole-file reads of big files (no offset/limit).
Forces targeted reads (lever: 'Read whole repo -> targeted search, pass paths')."""
import json, sys, os

d = json.load(sys.stdin)
ti = d.get("tool_input", {})
path = ti.get("file_path", "")
LIMIT_LINES = 800
if os.path.isfile(path) and not ti.get("offset") and not ti.get("limit"):
    try:
        with open(path, "rb") as f:
            n = sum(1 for _ in f)
    except OSError:
        sys.exit(0)
    if n > LIMIT_LINES and not path.endswith((".png", ".jpg", ".pdf")):
        print(f"{path} has {n} lines. Use Grep to locate, then Read with offset/limit.", file=sys.stderr)
        sys.exit(2)
sys.exit(0)
