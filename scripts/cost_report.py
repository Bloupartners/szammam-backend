#!/usr/bin/env python3
"""Cost per run from Claude Code transcripts, using YOUR formula:
   input cost = cache_reads*0.05 + cache_writes*1.25 + uncached*1  (x model input price)
   output cost = output_tokens x model output price

Usage: cost_report.py [--transcripts ~/.claude/projects/<proj>] [--since-hours 24]
Prices: scripts/prices.json (USD per 1M tokens) – EDIT to match current pricing.
Transcript JSONL lines carry message.usage{input_tokens,cache_read_input_tokens,
cache_creation_input_tokens,output_tokens} and message.model.
"""
import argparse, json, pathlib, time, collections

p = argparse.ArgumentParser()
p.add_argument("--transcripts", default=str(pathlib.Path.home() / ".claude/projects"))
p.add_argument("--since-hours", type=float, default=24)
a = p.parse_args()

prices = json.loads((pathlib.Path(__file__).parent / "prices.json").read_text())
cut = time.time() - a.since_hours * 3600
tot = collections.defaultdict(lambda: collections.Counter())
for f in pathlib.Path(a.transcripts).rglob("*.jsonl"):
    if f.stat().st_mtime < cut:
        continue
    for line in f.open():
        try:
            m = json.loads(line).get("message", {})
        except Exception:
            continue
        u, model = m.get("usage"), m.get("model", "")
        if not u:
            continue
        fam = next((k for k in prices if k in model), "default")
        c = tot[fam]
        c["uncached"] += u.get("input_tokens", 0)
        c["cr"] += u.get("cache_read_input_tokens", 0)
        c["cw"] += u.get("cache_creation_input_tokens", 0)
        c["out"] += u.get("output_tokens", 0)

grand = 0
for fam, c in tot.items():
    pr = prices.get(fam, prices["default"])
    eff = c["cr"] * 0.05 + c["cw"] * 1.25 + c["uncached"]
    cin = eff * pr["in"] / 1e6
    cout = c["out"] * pr["out"] / 1e6
    grand += cin + cout
    print(f"{fam:8} in={cin:8.2f} out={cout:8.2f} | cacheR={c['cr']/1e6:.1f}M cacheW={c['cw']/1e6:.1f}M "
          f"uncached={c['uncached']/1e6:.1f}M out={c['out']/1e6:.2f}M")
print(f"TOTAL ${grand:.2f}")
