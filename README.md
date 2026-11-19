# Szammam Backend

Spring Boot 4.1 · Java 25 · Maven · PostgreSQL 18 · Flyway.
Schema follows `Szammam_Data_Model_v0_Entities_and_Fields.md`. Tier 1 (Sprint 0) is implemented: `users`, `roles`, `user_roles`, `otp_codes`, `devices`, `refresh_tokens`, `audit_logs`.

## Run locally

```bash
docker compose up -d          # PostgreSQL 18 on localhost:5433 (db/user/password: szammam)
./mvnw spring-boot:run        # http://localhost:8080 — Flyway migrates on startup
```

To use another PostgreSQL instead, set `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` (e.g. `DB_URL=jdbc:postgresql://localhost:5432/szammam`).
Health: `GET /actuator/health`. In development, OTP codes are written to the log (`[DEV] OTP for ...`).

## Tests

```bash
./mvnw test                   # needs Docker running (Testcontainers starts postgres:18)
```

## Layout

```
com.szammam
├── common/      config (Clock, PasswordEncoder), persistence (lowercase enum converters), web (errors, paging)
├── identity/    domain · repository · service · web (+ dto) — users, roles, OTP, devices, sessions
└── audit/       domain · repository · service · web — append-only audit log
src/main/resources/db/migration   Flyway: V1 schema, V2 role seed
```

The database owns the schema (Flyway); Hibernate runs with `ddl-auto: validate`.
Enums are stored as lowercase text with CHECK constraints; the API uses upper-case names (`PENDING`, `LOGIN`, `ANDROID`).

## REST API (`/api/v1`)

Full frontend reference (request/response JSON, TypeScript types, error codes, flows): [docs/api/README.md](docs/api/README.md).

| Method | Path | Purpose |
|---|---|---|
| POST | `/users` | Create user (defaults to role CUSTOMER) |
| GET | `/users?status=&page=&size=&sort=` | List users (paged) |
| GET / PATCH / DELETE | `/users/{id}` | Get, partial update, soft delete (revokes sessions) |
| GET | `/users/{id}/roles` | Roles of a user |
| PUT / DELETE | `/users/{id}/roles/{roleCode}` | Grant (body `{"grantedBy": uuid}` optional) / revoke role |
| GET | `/roles` | Role dictionary |
| POST / GET | `/users/{id}/devices` | Register device (re-registering a push token moves it) / list |
| GET / PATCH / DELETE | `/devices/{id}` | Get, update (also heartbeat), delete |
| POST | `/auth/otp/request` | Send code: `LOGIN`, `PHONE_VERIFICATION`, `PHONE_CHANGE` (needs `userId`) |
| POST | `/auth/otp/verify` | Verify code; `LOGIN` returns a refresh token (optional `deviceId`) |
| POST | `/auth/refresh` | Rotate refresh token |
| POST | `/auth/logout` | Revoke refresh token |
| GET | `/users/{id}/sessions` | Active sessions |
| DELETE | `/sessions/{id}` | Revoke a session |
| GET | `/audit-logs?entityType=&entityId=&actorUserId=` | Audit trail (paged, newest first) |

Errors are RFC 9457 problem responses with a `code` field (e.g. `phone_taken`, `otp_invalid`, `validation_failed`).

## Not yet in place

- No authentication/authorization: every endpoint is open and audit `actorUserId` is only set for role grants. Next step: Spring Security + short-lived access tokens (JWT) alongside the refresh tokens.
- `LoggingOtpSender` must be replaced by a real SMS gateway; OTP requests have no rate limit yet.
