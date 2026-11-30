#!/usr/bin/env python3
"""Cap fix loops: max N attempts, stop on 2 identical consecutive failures (stage 3 lever).

  loop_guard.py reset
  loop_guard.py record <signature>   # exit 0 = continue, exit 3 = STOP and escalate
Typical: python scripts/run_tests.py ... | python scripts/loop_guard.py record --from-json
"""
import json, sys, pathlib

F = pathlib.Path(".factory/state/loop.json")
MAX = 5


def main():
    a = sys.argv[1:]
    if a and a[0] == "reset":
        F.unlink(missing_ok=True); print("reset"); return
    if a and a[0] == "record":
        if a[1:2] == ["--from-json"]:
            d = json.loads(sys.stdin.read())
            if d.get("failed", 0) == 0 and d.get("exit_code", 1) == 0:
                F.unlink(missing_ok=True); print("GREEN"); return
            sig = d.get("signature", "") or "nosig"
        else:
            sig = a[1]
        s = json.loads(F.read_text()) if F.exists() else {"attempts": 0, "sigs": []}
        s["attempts"] += 1; s["sigs"].append(sig)
        F.parent.mkdir(parents=True, exist_ok=True); F.write_text(json.dumps(s))
        if s["attempts"] >= MAX:
            print(f"STOP: {MAX} attempts reached. Escalate to human."); sys.exit(3)
        if len(s["sigs"]) >= 2 and s["sigs"][-1] == s["sigs"][-2]:
            print("STOP: identical failure twice. Change approach or escalate."); sys.exit(3)
        print(f"CONTINUE attempt {s['attempts']}/{MAX}"); return
    sys.exit(__doc__)


main()
