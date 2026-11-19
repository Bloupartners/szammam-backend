# Szammam Backend

Spring Boot 4.1 · Java 25 · Maven · PostgreSQL 18 · Flyway.
Schema follows `Szammam_Data_Model_v0_Entities_and_Fields.md`. Tier 1 (Sprint 0) is implemented: `users`, `roles`, `user_roles`, `otp_codes`, `devices`, `refresh_tokens`, `audit_logs`.

The database schema is **not** created by this project. It is owned by the sibling project [`szammam-db`](../szammam-db) (bootstrap + numbered migrations, all objects in schema `app`). The API connects as `szammam_app`, which can read and write data but cannot change the schema; Hibernate only validates its mapping at startup.

## Run locally (profile `dev`)

1. Set up the local PostgreSQL once with `szammam-db` (see its README): `bootstrap/01_roles_and_database.sql`, then `scripts/migrate.sh`. Re-run `migrate.sh` whenever `szammam-db` gets new migrations.
2. Start the API with the `dev` profile ([application-dev.yml](src/main/resources/application-dev.yml)): `jdbc:postgresql://localhost:5432/szammam`, user `szammam_app`.

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev   # http://localhost:8080
```

In IntelliJ: Run configuration → Active profiles: `dev` (or env var `SPRING_PROFILES_ACTIVE=dev`).
`DB_URL`, `DB_USERNAME`, `DB_PASSWORD` override the dev values; without the `dev` profile they are required.
Health: `GET /actuator/health`. In development, OTP codes are written to the log (`[DEV] OTP for ...`).

## Tests

```bash
./mvnw test                   # needs Docker running (Testcontainers starts postgres:18)
```

Tests build their database from `../szammam-db` exactly like a real environment (bootstrap as superuser, migrations as `szammam_owner`) and connect as `szammam_app`. Point elsewhere with `-Dszammam.db.dir=/path/to/szammam-db`.

## Layout

```
com.szammam
├── common/      config (Clock, PasswordEncoder), persistence (lowercase enum converters), web (errors, paging)
├── identity/    domain · repository · service · web (+ dto) — users, roles, OTP, devices, sessions
└── audit/       domain · repository · service · web — append-only audit log
```

Hibernate runs with `ddl-auto: validate` and `default_schema: app`.
Enums are native PostgreSQL enum types with lowercase values (`user_status`, `otp_purpose`, `device_platform`); the API uses upper-case names (`PENDING`, `LOGIN`, `ANDROID`). The JDBC driver sends strings untyped (`stringtype=unspecified`) so PostgreSQL casts them to these types and to the `phone_e164` domain.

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
- `LoggingOtpSender` must be replaced by a real SMS gateway (https://textbee.dev/free-sms-api); OTP requests have no rate limit yet.
