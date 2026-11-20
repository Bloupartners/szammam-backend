# Szammam Backend

Spring Boot 4.1 · Java 25 · Maven · Spring Security · PostgreSQL 18.

Three API surfaces for three clients. Who may read or write which field: [docs/access-matrix.md](docs/access-matrix.md). Frontend reference: [docs/api/README.md](docs/api/README.md).

| Surface | Base path | Client | Sign-in |
|---|---|---|---|
| Mobile | `/api/mobile/v1` | Android / iOS app, any active user | SMS code → JWT access token + rotating refresh token in the body |
| Partners panel | `/api/partners/v1` | `partners.szammam.pl`: `ADMIN`, `VENDOR`, `OWNER` | phone or e-mail + password → JWT, refresh token in an httpOnly cookie |
| Landing page | `/api/landing/v1` | `szammam.pl`: customer sign-up / sign-in | SMS code → JWT, refresh token in an httpOnly cookie |

## Database

The schema is **not** created here. It is owned by the szammam-db project (Flyway migrations in `db/migration`, all objects in schema `app`), currently at `C:\Users\andre\Downloads\szammam-db\szammam-db`. The API connects as `szammam_app`, which reads and writes data but cannot change the schema; Hibernate only validates its mapping at startup (`ddl-auto: validate`, `default_schema: app`).

Enums are native PostgreSQL types with lowercase values (`user_status`, `otp_purpose`, `client_type`, ...); the API uses upper-case names (`ACTIVE`, `LOGIN`, `MOBILE`). The JDBC driver sends strings untyped (`stringtype=unspecified`) so PostgreSQL casts them to these types and to the `phone_e164` domain.

## Run locally (profile `dev`)

1. In the szammam-db folder, start the database and apply all migrations (Docker DB on **localhost:5433**):
   ```bash
   docker compose run --rm flyway migrate
   ```
   Run it again whenever szammam-db gets new migrations.
2. Start the API with the `dev` profile ([application-dev.yml](src/main/resources/application-dev.yml)):
   ```bash
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev   # http://localhost:8080
   ```
   In IntelliJ: Run configuration → Active profiles: `dev` (or env var `SPRING_PROFILES_ACTIVE=dev`).

The `dev` profile:
- connects to `jdbc:postgresql://localhost:5433/szammam` as `szammam_app` / `app-local`;
- uses a development JWT secret;
- allows the local frontends `http://localhost:5173` (panel) and `http://localhost:5174` (landing) in CORS;
- writes SMS codes and e-mails to the log instead of sending them (`szammam.notifications.log-only`), e.g. `[DEV] OTP for +48500000101 (LOGIN): 123456`.

`GET /actuator/health` is public; everything outside the three APIs is denied.

## Configuration

| Setting (env var) | Default | Notes |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | – | required without the `dev` profile |
| `JWT_SECRET` | – | **required**: Base64 of at least 32 random bytes, e.g. `openssl rand -base64 48` |
| `PARTNERS_ORIGINS` | `https://partners.szammam.pl` | CORS origins of the panel (comma-separated) |
| `LANDING_ORIGINS` | `https://szammam.pl,https://www.szammam.pl` | CORS origins of the landing page |
| `PARTNERS_URL` / `LANDING_URL` | `https://partners.szammam.pl` / `https://szammam.pl` | redirect target of `/partners`; base of e-mail confirmation links |
| `SZAMMAM_OWNER_PHONE_NUMBER`, `SZAMMAM_OWNER_PASSWORD`, `SZAMMAM_OWNER_FULL_NAME`, `SZAMMAM_OWNER_EMAIL` | – | first OWNER, created on startup while no OWNER exists; leave unset afterwards |
| `szammam.notifications.log-only` | `false` | `true` only for local development. Off, the app **refuses to start** until real `OtpSender` (SMS) and `EmailSender` beans exist |
| `szammam.security.refresh-cookie.secure` | `true` | set `false` only for plain-http local testing |

Limits (in [application.yml](src/main/resources/application.yml)):

| What | Limit |
|---|---|
| Access token | 15 minutes |
| Refresh token | 30 days (mobile) / 7 days (cookie surfaces) |
| Reuse grace | 10 seconds |
| SMS codes | 6 digits, 5 minutes, 5 guesses each, 60 s apart, at most 5 per hour and 10 per day per number |
| Panel login | locked for 15 minutes after 5 wrong passwords |
| E-mail confirmation links | 24 hours |
| OWNER approvals | 7 days |

## Security model

- **One filter chain per surface.** Each accepts only access tokens with its own audience, so an SMS sign-in on mobile can never become a password-protected panel session. Refresh tokens are bound to their surface too.
- **Checked on every request.** The user and the session are loaded each time: a blocked or deleted user, or an ended session, is rejected at once. Roles always come from the database, never from the token.
- **Rotation with reuse detection.** Refresh tokens rotate on every use and are stored only as SHA-256 hashes. A replaced token presented again after the 10-second grace counts as stolen and ends every session of the user.
- **Cookie endpoints.** On the panel and landing page, `/auth/refresh` and `/auth/logout` also require the `X-Requested-With` header. A form or another `*.szammam.pl` page cannot send it, and CORS allows only the configured origins.
- **Guessing and races.** SMS codes and refresh tokens are checked under row locks, and code issuing and panel logins under per-number / per-account advisory locks. Parallel requests therefore cannot get past the limits.
- **No enumeration.** Unknown login, wrong password and "no password" give the same answer in the same time. Asking for a taken phone number or e-mail looks like any other request, but nothing is delivered.
- **Strict request bodies.** Unknown JSON fields are rejected (`400 malformed_request`). Each role has its own response type, so hidden fields are absent from the JSON.
- **Audit.** Every change, sign-in and failed panel login is written to `audit_logs`, with actor, IP address and user agent.

## Tests

```bash
./mvnw verify                 # needs Docker running (Testcontainers starts postgres:18)
```

- Tests build their database the way every environment is built: szammam-db's `db/bootstrap/bootstrap.sql` as superuser, then its Flyway migrations as `szammam_owner` (no dev seed). They connect as `szammam_app`.
- The szammam-db folder is found via, in order: `-Dszammam.db.dir`, env `SZAMMAM_DB_DIR`, `../szammam-db` (if it has `db/migration`), `~/Downloads/szammam-db/szammam-db`.
- Most tests are API tests through the full security stack (`AbstractApiTest`), with a controllable clock for expiry and limits. Every access-matrix cell has a test.
- JaCoCo writes `target/site/jacoco/index.html`. `mvn verify` fails below **95 % line** or **90 % branch** coverage.

## Layout

```
com.szammam
├── api/
│   ├── common/    shared DTOs and views per role, refresh cookie, own sessions, profile-change confirmation
│   ├── mobile/    /api/mobile/v1 controllers
│   ├── partners/  /api/partners/v1 controllers
│   └── landing/   /api/landing/v1 controllers
├── security/      filter chains, JWT issuing and validation, AuthUser principal, 401/403 bodies
├── identity/      domain · repository · service (sign-in, sessions, OTP, users, devices, profile changes, owner bootstrap)
├── audit/         append-only audit log
└── common/        clock, password encoder, enum converters, advisory locks, error handling, paging
```

## Not yet in place

- **Notifications.** Real SMS and e-mail senders: implement `OtpSender` and `EmailSender` (e.g. https://textbee.dev/free-sms-api for SMS). Until then only the `dev` profile starts.
- **IP-based rate limiting.** There is none for unknown logins and for code requests across many numbers; put it in front of the app (reverse proxy).
- **Client IP behind a proxy.** Configure `server.forward-headers-strategy` so audit entries record the client and not the proxy.
- **Vendor business data** (`vendors`, `offers`, `menu_items`, ...): next iteration, with the same access-matrix approach.
