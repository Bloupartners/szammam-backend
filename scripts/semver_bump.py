#!/usr/bin/env python3
"""Semver bump + changelog from Conventional Commits since the last vX.Y.Z tag.

  semver_bump.py            # prints next version, writes .factory/artifacts/changelog.md
  semver_bump.py --json
Rules: `type!:` or 'BREAKING CHANGE' => major; feat => minor; fix/perf/refactor/other => patch.
Does not tag or push (08-release does, idempotently).
"""
import subprocess, re, sys, json, pathlib


def sh(*a):
    return subprocess.run(a, capture_output=True, text=True).stdout.strip()


tags = [t for t in sh("git", "tag", "--list", "v*.*.*", "--sort=-v:refname").splitlines()
        if re.fullmatch(r"v\d+\.\d+\.\d+", t)]
last = tags[0] if tags else None
maj, mnr, pat = map(int, last[1:].split(".")) if last else (0, 0, 0)
rng = f"{last}..HEAD" if last else "HEAD"
log = sh("git", "log", rng, "--pretty=%H%x1f%s%x1f%b%x1e")

groups = {"feat": [], "fix": [], "perf": [], "refactor": [], "other": []}
bump = None
for rec in filter(None, log.split("\x1e")):
    h, subj, body = (rec.strip("\n").split("\x1f") + ["", ""])[:3]
    m = re.match(r"(\w+)(\([^)]*\))?(!)?:\s*(.+)", subj)
    typ, bang, text = (m.group(1), m.group(3), m.group(4)) if m else ("other", None, subj)
    if bang or "BREAKING CHANGE" in body:
        bump = "major"
    elif typ == "feat" and bump != "major":
        bump = "minor"
    elif bump is None:
        bump = "patch"
    groups[typ if typ in groups else "other"].append(f"{text} ({h[:7]})")

if not any(groups.values()):
    sys.exit("no commits since last tag")
if bump == "major":
    maj, mnr, pat = maj + 1, 0, 0
elif bump == "minor":
    mnr, pat = mnr + 1, 0
else:
    pat += 1
ver = f"v{maj}.{mnr}.{pat}"

titles = {"feat": "Features", "fix": "Fixes", "perf": "Performance", "refactor": "Refactoring", "other": "Other"}
md = f"## {ver}\n" + "".join(
    f"\n### {titles[k]}\n" + "".join(f"- {i}\n" for i in v) for k, v in groups.items() if v)
out = pathlib.Path(".factory/artifacts/changelog.md")
out.parent.mkdir(parents=True, exist_ok=True)
out.write_text(md)
print(json.dumps({"version": ver, "bump": bump, "previous": last}) if "--json" in sys.argv else ver)
