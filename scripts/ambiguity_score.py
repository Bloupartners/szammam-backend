#!/usr/bin/env python3
"""Score spec vagueness; exit 1 if above threshold (blocks weak specs before design).

  ambiguity_score.py [spec.md] [--max 25]
Score 0 (crisp) .. 100 (vague). Heuristics only – a cheap gate, not a judge.
"""
import re, sys, pathlib, argparse

p = argparse.ArgumentParser()
p.add_argument("spec", nargs="?", default=".factory/artifacts/spec.md")
p.add_argument("--max", type=int, default=25)
a = p.parse_args()
t = pathlib.Path(a.spec).read_text()
low = t.lower()

VAGUE = ["etc", "and so on", "as needed", "appropriate", "user-friendly", "fast", "quickly",
         "easy", "robust", "flexible", "should be able", "some", "various", "if possible",
         "tbd", "maybe", "similar to", "handle errors", "properly", "efficient", "secure"]
hits = [w for w in VAGUE if re.search(rf"\b{re.escape(w)}\b", low)]

acs = re.findall(r"^\s*[-*]\s*(AC-\d+:.*)$", t, re.M)
no_gwt = [x for x in acs if not re.search(r"given.*when.*then", x, re.I)]
no_num = [x for x in acs if not re.search(r"\d|\"|'|`", x)]

m = re.search(r"open questions.*?\n(.*?)(?:\n## |\Z)", t, re.I | re.S)
open_q = len(re.findall(r"^\s*[-*]\s*Q\d+", m.group(1), re.M)) if m else 0

score = 0
score += min(30, 5 * len(hits))
score += 0 if acs else 40
score += min(20, 5 * len(no_gwt))
score += min(10, 3 * len(no_num))
score += min(20, 10 * open_q)
score = min(100, score)

print(f"ambiguity={score}/100 (max {a.max})")
if hits: print("vague words:", ", ".join(hits))
if not acs: print("no AC-n items found")
for x in no_gwt[:5]: print("not Given/When/Then:", x[:80])
for x in no_num[:5]: print("no concrete value:", x[:80])
if open_q: print(f"{open_q} open blocking question(s)")
sys.exit(1 if score > a.max else 0)
