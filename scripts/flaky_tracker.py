#!/usr/bin/env python3
"""Detect flaky tests: failed in one run and passed in another at the SAME commit.

  flaky_tracker.py record --sha <git sha>   # reads .factory/artifacts/test_result.json after a run
  flaky_tracker.py list
Note: run_tests.py keeps only the first 10 failures; raise --max-fail for accurate tracking.
"""
import json, sys, pathlib

F = pathlib.Path(".factory/state/flaky.json")
R = pathlib.Path(".factory/artifacts/test_result.json")
db = json.loads(F.read_text()) if F.exists() else {}
a = sys.argv[1:]

if a and a[0] == "record":
    sha = a[a.index("--sha") + 1]
    r = json.loads(R.read_text())
    runs = db.setdefault(sha, [])
    runs.append(sorted(f["test"] for f in r["failures"]))
    F.parent.mkdir(parents=True, exist_ok=True)
    F.write_text(json.dumps(db))
    print(f"recorded run {len(runs)} at {sha[:8]}")
elif a and a[0] == "list":
    flaky = set()
    for sha, runs in db.items():
        if len(runs) < 2:
            continue
        ever = set().union(*map(set, runs))
        always = set(runs[0]).intersection(*map(set, runs[1:]))
        flaky |= ever - always
    print("\n".join(sorted(flaky)) or "none")
else:
    sys.exit(__doc__)
