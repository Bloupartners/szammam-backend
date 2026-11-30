#!/usr/bin/env python3
"""Idempotent pipeline state. Crash => resume from state file (stage 8 lever).

  state.py init <ticket>
  state.py next                 # prints next stage not done
  state.py start <stage>
  state.py done <stage> [--artifact PATH]
  state.py show
"""
import json, sys, time, pathlib

STAGES = ["requirements", "design", "tdd", "review", "qa_plan",
          "automation", "report", "release"]
F = pathlib.Path(".factory/state/pipeline.json")


def load():
    return json.loads(F.read_text()) if F.exists() else None


def save(s):
    F.parent.mkdir(parents=True, exist_ok=True)
    tmp = F.with_suffix(".tmp")
    tmp.write_text(json.dumps(s, indent=2))
    tmp.replace(F)  # atomic


def main(a):
    cmd = a[0] if a else "show"
    s = load()
    if cmd == "init":
        s = {"ticket": a[1], "created": time.time(),
             "stages": {k: {"status": "pending", "artifacts": []} for k in STAGES}}
        save(s); print("initialised", a[1]); return
    if s is None:
        sys.exit("no state; run: state.py init <ticket>")
    if cmd == "next":
        for k in STAGES:
            if s["stages"][k]["status"] != "done":
                print(k); return
        print("COMPLETE")
    elif cmd == "start":
        s["stages"][a[1]]["status"] = "running"
        s["stages"][a[1]]["started"] = time.time(); save(s)
    elif cmd == "done":
        st = s["stages"][a[1]]
        st["status"] = "done"; st["finished"] = time.time()
        if "--artifact" in a:
            st["artifacts"].append(a[a.index("--artifact") + 1])
        save(s)
    elif cmd == "show":
        for k in STAGES:
            st = s["stages"][k]
            print(f"{k:13} {st['status']:8} {', '.join(st['artifacts'])}")
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main(sys.argv[1:])
