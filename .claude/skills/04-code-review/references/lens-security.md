# Lens: security (OWASP Top 10, JVM focus)
- A01 Broken access control: every endpoint checks authZ AND resource ownership (IDOR); no authZ in the client only.
- A02 Crypto: no custom crypto, no MD5/SHA1 for passwords (use bcrypt/argon2), TLS enforced, secrets not in code/config/logs.
- A03 Injection: SQL via string concat (use parameters/JPA bindings), JPQL/HQL concat, OS command, LDAP, SpEL/template injection, XXE in XML parsers, unsafe deserialization (ObjectInputStream, Jackson default typing).
- A04 Insecure design: missing rate limits, missing validation at trust boundary.
- A05 Misconfig: permissive CORS, actuator endpoints exposed, debug flags, verbose errors.
- A06 Vulnerable deps: new/changed dependencies and versions in the diff.
- A07 Auth failures: session/JWT validation (alg, exp, aud), brute-force protection.
- A08 Integrity: unsigned artifacts, unsafe `@JsonTypeInfo`.
- A09 Logging: PII/secrets/tokens in logs; missing audit of sensitive actions.
- A10 SSRF: server-side fetch of user-supplied URLs.
Report only issues evidenced in the bundle.
