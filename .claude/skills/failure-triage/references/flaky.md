# Flaky tests
- Definition: failed and passed at the SAME commit (`flaky_tracker.py list`).
- Common causes: `Thread.sleep`/timing, shared state/order dependence, time/random not controlled, async assertions without Awaitility, port or data collisions, container start races.
- Action: retry once; if it passes → record, add `@Tag("flaky")`/`@Disabled("TICKET-ID")` ONLY with a ticket reference and exclude the tag from the gate run; never silently delete.
- Quarantined tests are reported in report.md; more than 2% quarantined fails the gate in review.
