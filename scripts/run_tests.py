#!/usr/bin/env python3
"""Run tests, parse JUnit XML, print ONLY a compact JSON summary (stage 3 & 6 lever).
The LLM never sees raw logs; full output goes to .factory/logs/last.log.

  run_tests.py --cmd "pytest --junitxml=.factory/junit.xml" [--junit .factory/junit.xml] [--max-fail 10]
  (jest: --cmd "npx jest --reporters=jest-junit" --junit junit.xml)
"""
import argparse, subprocess, json, hashlib, pathlib, re, glob
import xml.etree.ElementTree as ET

p = argparse.ArgumentParser()
p.add_argument("--cmd", required=True)
p.add_argument("--junit", default=".factory/junit.xml")
p.add_argument("--max-fail", type=int, default=10)
p.add_argument("--timeout", type=int, default=1800)
a = p.parse_args()

pathlib.Path(".factory/logs").mkdir(parents=True, exist_ok=True)
try:
    r = subprocess.run(a.cmd, shell=True, capture_output=True, text=True, timeout=a.timeout)
    out, rc = r.stdout + "\n" + r.stderr, r.returncode
except subprocess.TimeoutExpired:
    out, rc = "TIMEOUT", 124
pathlib.Path(".factory/logs/last.log").write_text(out)

res = {"exit_code": rc, "tests": 0, "passed": 0, "failed": 0, "skipped": 0, "failures": []}
files = sorted(glob.glob(a.junit))  # supports globs, e.g. target/surefire-reports/TEST-*.xml
if files:
    roots = [ET.parse(f).getroot() for f in files]
    for tc in (t for r in roots for t in r.iter("testcase")):
        res["tests"] += 1
        bad = tc.find("failure") if tc.find("failure") is not None else tc.find("error")
        if bad is not None:
            res["failed"] += 1
            msg = (bad.get("message") or bad.text or "").strip().splitlines()
            res["failures"].append({
                "test": f"{tc.get('classname','')}::{tc.get('name','')}",
                "msg": re.sub(r"\s+", " ", msg[0] if msg else "")[:200]})
        elif tc.find("skipped") is not None:
            res["skipped"] += 1
        else:
            res["passed"] += 1
else:
    res["note"] = "no junit file; tail of log below"
    res["log_tail"] = out.strip().splitlines()[-15:]

if rc != 0 and res["failed"] == 0:  # build/setup errors the XML missed must still fail the gate
    res["failed"] = 1
    res["failures"].append({"test": "<build>", "msg": f"command exited {rc}; see .factory/logs/last.log"})
res["failures"] = res["failures"][: a.max_fail]
sig = "|".join(sorted(f["test"] + f["msg"] for f in res["failures"]))
res["signature"] = hashlib.sha1(sig.encode()).hexdigest()[:12] if sig else ""
pathlib.Path(".factory/artifacts").mkdir(parents=True, exist_ok=True)
pathlib.Path(".factory/artifacts/test_result.json").write_text(json.dumps(res, indent=2))
print(json.dumps(res))
