# Root-cause bug ticket draft → `.factory/artifacts/bug_<n>.md`
(Draft only. Do not file it in the tracker without user approval.)

**Title:** <component>: <symptom> (<AC id>)
**Severity:** blocker | major | minor
**Class:** product_bug
**Failing test(s):** `Class::method` (+ count of similar)
**Expected (AC):** <quote the AC id and text>
**Actual:** <error message first line, 1 sentence>
**Suspected cause:** <file:line from diff/Grep, hypothesis, confidence>
**Repro:** exact command, e.g. `./mvnw -q -B test -Dtest=OrderServiceTest#create_x`
**Commit:** <sha>
**Proposed fix / next step:** ...
