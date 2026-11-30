#!/usr/bin/env python3
"""Convert a JaCoCo XML report to .factory/artifacts/coverage.json {"percent": x} (line coverage).

  jacoco_to_json.py target/site/jacoco/jacoco.xml
"""
import sys, json, pathlib
import xml.etree.ElementTree as ET

root = ET.parse(sys.argv[1]).getroot()
c = next((x for x in root.findall("counter") if x.get("type") == "LINE"), None)
if c is None:
    sys.exit("no LINE counter in report")
miss, cov = int(c.get("missed")), int(c.get("covered"))
pct = round(100 * cov / (miss + cov), 2) if miss + cov else 0.0
out = pathlib.Path(".factory/artifacts/coverage.json")
out.parent.mkdir(parents=True, exist_ok=True)
out.write_text(json.dumps({"percent": pct, "covered": cov, "missed": miss}))
print(pct)
