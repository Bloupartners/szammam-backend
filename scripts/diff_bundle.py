#!/usr/bin/env python3
"""Build ONE shared diff bundle for all reviewers (stage 4 lever: no cold-start repo re-reads).
Incremental: after a fix, only the changes since the last reviewed commit are bundled.

  diff_bundle.py [--base main] [--max-chars 60000]
"""
import argparse, subprocess, pathlib, json

p = argparse.ArgumentParser()
p.add_argument("--base", default="main")
p.add_argument("--max-chars", type=int, default=60000)
a = p.parse_args()

S = pathlib.Path(".factory/state/review.json")
last = json.loads(S.read_text()).get("last_sha") if S.exists() else None
head = subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip()
rng = f"{last}..HEAD" if last else f"{a.base}...HEAD"


def git(*args):
    return subprocess.check_output(["git", *args], text=True)


files = git("diff", "--name-status", rng)
diff = git("diff", "-U5", rng)
mode = "INCREMENTAL" if last else "FULL"
body = f"# Review bundle ({mode}) {rng}\n\n## Files\n```\n{files}```\n\n## Diff\n```diff\n{diff[:a.max_chars]}\n```\n"
if len(diff) > a.max_chars:
    body += "\n> TRUNCATED. Read remaining files by path with offset/limit.\n"
out = pathlib.Path(".factory/bundle.md")
out.parent.mkdir(parents=True, exist_ok=True)
out.write_text(body)
S.parent.mkdir(parents=True, exist_ok=True)
S.write_text(json.dumps({"last_sha": head}))
print(f"{out} ({len(body)} chars, {mode})")
