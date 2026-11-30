#!/usr/bin/env python3
"""Offline evals via the Message Batches API (-50%) – stage 7 lever.
Requires `pip install anthropic` and ANTHROPIC_API_KEY. Not for interactive stages.

  batch_eval.py submit evals.jsonl      # lines: {"id":"e1","prompt":"..."}
  batch_eval.py fetch <batch_id>
Use the shared system prompt with cache_control so all requests hit the same cached prefix.
"""
import sys, json, anthropic

MODEL = "claude-haiku-5-5"
SYSTEM = open(".factory/eval_system.md").read() if __import__("os").path.exists(".factory/eval_system.md") else "You are an evaluator. Answer tersely in JSON."
c = anthropic.Anthropic()

if sys.argv[1] == "submit":
    reqs = []
    for line in open(sys.argv[2]):
        e = json.loads(line)
        reqs.append({"custom_id": e["id"], "params": {
            "model": MODEL, "max_tokens": 512,
            "system": [{"type": "text", "text": SYSTEM, "cache_control": {"type": "ephemeral"}}],
            "messages": [{"role": "user", "content": e["prompt"]}]}})
    b = c.messages.batches.create(requests=reqs)
    print(b.id)
elif sys.argv[1] == "fetch":
    b = c.messages.batches.retrieve(sys.argv[2])
    if b.processing_status != "ended":
        print("status:", b.processing_status); sys.exit(0)
    for r in c.messages.batches.results(sys.argv[2]):
        print(json.dumps({"id": r.custom_id, "result": r.result.message.content[0].text
                          if r.result.type == "succeeded" else r.result.type}))
