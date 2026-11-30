# Boundary / equivalence / negative cases
- **Equivalence partitioning:** one case per partition (valid, each invalid class).
- **Boundary value analysis:** min-1, min, min+1, max-1, max, max+1 for every numeric/length/date range.
- **Decision table:** for rules with ≥3 conditions, enumerate combinations; mark impossible ones.
- **State transitions:** every valid transition, plus an invalid transition from each state.
- **Negative catalogue per input:** null, empty, whitespace, too long, wrong type, special chars/injection strings, duplicate, stale (optimistic lock), unauthorised, forbidden, not found.
- **Pairwise** when >4 independent parameters (avoid full cartesian).
- Each generated case gets the AC id and expected result with concrete values.
