# Threat model (STRIDE) – keep to ≤ 1 page in design.md "Security"
1. List assets and trust boundaries touched (client → API, API → DB, API → 3rd party, queue).
2. For each boundary, one line per STRIDE category, or "n/a":
   - **S**poofing – identity/authN
   - **T**ampering – integrity of data in transit/at rest
   - **R**epudiation – audit trail
   - **I**nformation disclosure – PII, error messages, logs
   - **D**enial of service – rate limits, unbounded input, expensive queries
   - **E**levation of privilege – authZ checks per endpoint/resource owner
3. Each threat → mitigation → which test proves it (feeds the security lens and QA plan).
