#!/usr/bin/env python3
"""Failure-only summary of test_result.json / logs (stage 6 lever: full logs -> failure-only).
Prints grouped failures so a Haiku triage agent can classify them cheaply.

  failure_summary.py [--json .factory/artifacts/test_result.json] [--log .factory/logs/last.log]
"""
import json, argparse, collections, re, pathlib

p = argparse.ArgumentParser()
p.add_argument("--json", default=".factory/artifacts/test_result.json")
p.add_argument("--log", default=".factory/logs/last.log")
a = p.parse_args()

d = json.loads(pathlib.Path(a.json).read_text())
groups = collections.defaultdict(list)
for f in d["failures"]:
    key = re.sub(r"[0-9a-f]{6,}|\d+", "N", f["msg"])[:80]  # normalise ids/numbers
    groups[key].append(f["test"])
print(f"{d['failed']} failed / {d['tests']} total; {len(groups)} distinct causes")
for k, tests in sorted(groups.items(), key=lambda x: -len(x[1])):
    print(f"- [{len(tests)}x] {k}\n    e.g. {tests[0]}")
