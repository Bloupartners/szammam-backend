#!/usr/bin/env python3
"""Deterministic gate verdict (stage 7 lever: LLM writes prose, script derives verdict).

Inputs (all optional-but-gated): .factory/artifacts/{test_result.json, review.json, automation_result.json, coverage.json}
review.json: {"findings":[{"severity":"blocker|major|minor|nit","title":"..."}]}
coverage.json: {"percent": 83.2}
Gates in .factory/gates.json (defaults below). Writes .factory/artifacts/verdict.json, exit 0=PASS, 1=FAIL
"""
import json, pathlib, sys

A = pathlib.Path(".factory/artifacts")
G = {"min_coverage": 80, "max_blockers": 0, "max_majors": 0, "max_failed_tests": 0}
gp = pathlib.Path(".factory/gates.json")
if gp.exists():
    G.update(json.loads(gp.read_text()))


def load(n, default):
    f = A / n
    return json.loads(f.read_text()) if f.exists() else default


t = load("test_result.json", None)
au = load("automation_result.json", None)
rv = load("review.json", {"findings": []})
cov = load("coverage.json", None)
sev = lambda s: sum(1 for f in rv["findings"] if f.get("severity") == s)

checks = {
    "unit_tests": t is not None and t["failed"] <= G["max_failed_tests"] and t["exit_code"] == 0,
    "automation": au is None or au["failed"] <= G["max_failed_tests"],
    "blockers": sev("blocker") <= G["max_blockers"],
    "majors": sev("major") <= G["max_majors"],
    "coverage": cov is not None and cov["percent"] >= G["min_coverage"],
}
v = {"verdict": "PASS" if all(checks.values()) else "FAIL", "checks": checks, "gates": G}
A.mkdir(parents=True, exist_ok=True)
(A / "verdict.json").write_text(json.dumps(v, indent=2))
print(json.dumps(v))
sys.exit(0 if v["verdict"] == "PASS" else 1)
