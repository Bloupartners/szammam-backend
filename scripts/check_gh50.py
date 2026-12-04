#!/usr/bin/env python3
"""GH-50 static acceptance checks (qa_plan.md). Run AFTER the full suite: also folds target/surefire-reports
into .factory/artifacts/automation_result.json. Exit 1 on any failure."""
import glob, json, os, pathlib, re, subprocess, sys
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parent.parent
os.chdir(ROOT)
NEW = "src/test/resources/application-test.yml"
OLD = "src/test/resources/config/application.yml"
SKIP = ("review", ".factory", "target", ".git")  # untracked/runtime dirs
checks = []


def files(*roots):
    for r in roots:
        p = ROOT / r
        for f in ([p] if p.is_file() else p.rglob("*") if p.exists() else []):
            if f.is_file() and not any(s in f.relative_to(ROOT).parts for s in SKIP):
                yield f


def hits(pattern, *roots):
    out = []
    for f in files(*roots):
        try:
            for i, l in enumerate(f.read_text(encoding="utf-8").splitlines(), 1):
                if re.search(pattern, l):
                    out.append(f"{f.relative_to(ROOT)}:{i}")
        except UnicodeDecodeError:
            pass
    return out


def keys(text):
    return sorted(re.findall(r"^\s*([\w.-]+):", text, re.M))


def check(name, fn):
    try:
        ok, detail = fn()
    except Exception as e:
        ok, detail = False, f"{type(e).__name__}: {e}"
    checks.append((name, ok, detail))


def ac1():
    ymls = [str(f.relative_to(ROOT)).replace("\\", "/") for f in files("src/test/resources") if f.suffix == ".yml"]
    return ymls == [NEW] and not (ROOT / "src/test/resources/config").exists(), ymls


def same_keys():
    old = subprocess.run(["git", "show", "main:" + OLD], capture_output=True, text=True, encoding="utf-8").stdout
    return bool(old) and keys(old) == keys((ROOT / NEW).read_text(encoding="utf-8")), "keys differ from main"


def profiles():
    h = hits(r'@ActiveProfiles\("test"\)', "src/test")
    return len(h) == 3, h


def runner():
    return bool(hits(r'withAdditionalProfiles\("test"\)', "src/test")), "missing"


def empty(pattern, *roots):
    return lambda: (not (h := hits(pattern, *roots)), h)


def header():
    first = (ROOT / NEW).read_text(encoding="utf-8").splitlines()[0]
    return "profile `test`" in first and "classpath:/config" not in first, first


check("AC-1 only application-test.yml, config/ gone", ac1)
check("AC-1 same keys as main", same_keys)
check("AC-2 @ActiveProfiles(\"test\") count == 3", profiles)
check("AC-6 withAdditionalProfiles(test) in runner", runner)
check("AC-5 no config/application.yml refs", empty(r"config/application\.yml", "README.md", "docs", "src"))
check("AC-5 no classpath:/config refs", empty(r"classpath:/config", "README.md", "docs", "src"))
check("SEC-1 test secret absent from src/main", empty(r"dGVzdC1vbmx5", "src/main"))
check("AC-7 header comment", header)

tests = len(checks)
failed = [{"name": n, "detail": str(d)[:300]} for n, ok, d in checks if not ok]
suite = dict(tests=0, failures=0, errors=0, skipped=0)
bad = []
for x in glob.glob("target/surefire-reports/TEST-*.xml"):
    r = ET.parse(x).getroot()
    for k in suite:
        suite[k] += int(r.get(k, 0))
    for tc in r.iter("testcase"):
        for f in list(tc.findall("failure")) + list(tc.findall("error")):
            bad.append({"name": f"{tc.get('classname')}.{tc.get('name')}", "detail": (f.get("message") or "")[:300]})
tests += suite["tests"]
failed += bad
res = {"exit_code": 1 if failed or not suite["tests"] else 0, "tests": tests,
       "passed": tests - len(failed) - suite["skipped"], "failed": len(failed), "skipped": suite["skipped"],
       "failures": failed}
(ROOT / ".factory/artifacts/automation_result.json").write_text(json.dumps(res, indent=2), encoding="utf-8")
print(json.dumps({k: v for k, v in res.items() if k != "failures"}), *[f["name"] for f in failed], sep="\n")
sys.exit(res["exit_code"])
