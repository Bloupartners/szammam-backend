# Report: GH-50 — Align Testcontainers test config with Jira SZAM-406

Source: https://github.com/Bloupartners/szammam-backend/issues/50 · Branch `docs/gh-50-test-config-alignment`

**Verdict: PASS** (`scripts/verdict.py`; all five checks true).

## Change
Human decision: rename in repo. `src/test/resources/config/application.yml` → `src/test/resources/application-test.yml` (git mv, header comment only). `@ActiveProfiles("test")` on the three Spring test roots (AbstractApiTest, SzammamBackendApplicationTests, IdentityRepositoryTest); `TestSzammamBackendApplication` adds the `test` profile. README names the new file. No production code changed.

## Gates
| check | result |
|---|---|
| Tests | 352/352 (`mvnw test`); `OpenApiDocsTest` alone exit 0 |
| Automation | 360/360 (8 static checks in `scripts/check_gh50.py` + full suite) |
| Review | 0 blockers, 0 majors (1 minor, 3 nit) |
| Coverage | no production lines changed (test-only diff) |

## AC coverage
| AC | check |
|---|---|
| AC-1 old file gone, new file same keys | check_gh50.py |
| AC-2 profile `test` + test secret active | `SzammamBackendApplicationTests.contextLoads` |
| AC-3 OpenApiDocsTest passes alone | `mvnw test -Dtest=OpenApiDocsTest` |
| AC-4 full suite + formatter | `mvnw test` 352/352 |
| AC-5 README path, no old-path refs | check_gh50.py greps |
| AC-6 local runner uses `test` | review (withAdditionalProfiles) + check_gh50.py |
| AC-7 header comment | check_gh50.py |

## Open minors / nits (not fixed)
- `"test"` literal in 4 places (optional meta-annotation).
- `contextLoads` hard-codes the test JWT secret; breaks if rotated.
- Local runner started with `dev` gets `dev`+`test`; test values win (intended per AC-6).

## Known risks / not done
- Jira SZAM-406 itself was not edited (repo now matches it).
- A new Spring test that neither extends `AbstractApiTest` nor carries `@ActiveProfiles("test")` won't start (no JWT secret); README states the rule.
- Not run: env-override cases (`SPRING_PROFILES_ACTIVE=dev`, `JWT_SECRET` set). Project-wide JaCoCo `verify` gate still fails (pre-existing).
