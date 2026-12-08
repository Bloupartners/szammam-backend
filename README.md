# Szammam Backend

Spring Boot 4.1 · Java 25 · Maven · Spring Security · PostgreSQL 18.

AI-assisted SDLC pipeline: see [docs/AI_FACTORY.md](docs/AI_FACTORY.md).

Four API surfaces for four clients. Who may read or write which field: [docs/access-matrix.md](docs/access-matrix.md). Frontend reference: [docs/api/README.md](docs/api/README.md). OpenAPI specs (Postman, Swagger UI): [docs/openapi/](docs/openapi/), see [API docs and Postman](#api-docs-and-postman).

Architecture decisions ([docs/adr/](docs/adr/)): [0001 Kubernetes locally with kind](docs/adr/0001-kubernetes-locally.md) · [0002 Environments and the way to Kubernetes](docs/adr/0002-environments.md) · [0003 The database schema lives in szammam-db](docs/adr/0003-database-schema-ownership.md).

| Surface | Base path | Client | Sign-in |
|---|---|---|---|
| Mobile | `/api/mobile/v1` | Android / iOS app, any active user | SMS code → JWT access token + rotating refresh token in the body |
| Partners panel | `/api/partners/v1` | `partners.szammam.pl`: `VENDOR`, each on their own business (profile, locations, vehicles, schedule, couriers, menu, stock, offers, orders, analytics) | phone or e-mail + password → JWT, refresh token in an httpOnly cookie |
| Admin panel | `/api/admin/v1` | `admin.szammam.pl`: `ADMIN`, `OWNER` (users, vendors, food types, every vendor's data and orders, platform analytics, audit, approvals) | phone or e-mail + password → JWT, refresh token in an httpOnly cookie |
| Landing page | `/api/landing/v1` | `szammam.pl`: customer sign-up / sign-in | SMS code → JWT, refresh token in an httpOnly cookie |

## Prerequisites

- JDK 25.
- Docker with Compose v2, running.
- Git.
- The szammam-db repo cloned as a sibling `../szammam-db`, or at a path passed via `SZAMMAM_DB_DIR`.
- Maven is not required: use `./mvnw` (`mvnw.cmd` on Windows).

## Database

The schema is **not** created here ([ADR 0003](docs/adr/0003-database-schema-ownership.md)). It is owned by the szammam-db project (Flyway migrations in `db/migration`, all objects in schema `app`). The API connects as `szammam_app`, which reads and writes data but cannot change the schema; Hibernate only validates its mapping at startup (`ddl-auto: validate`, `default_schema: app`).

Enums are native PostgreSQL types with lowercase values (`user_status`, `otp_purpose`, `client_type`, ...); the API uses upper-case names (`ACTIVE`, `LOGIN`, `MOBILE`). The JDBC driver sends strings untyped (`stringtype=unspecified`) so PostgreSQL casts them to these types and to the `phone_e164` domain.

## Run locally (profile `dev`)

1. In the szammam-db folder, start the database and apply all migrations (Docker DB on **localhost:5433**):
   ```bash
   cp .env.example .env
   docker compose up -d
   docker compose run --rm flyway migrate
   ```
   Run `migrate` again whenever szammam-db gets new migrations. If you set a non-default `SZAMMAM_APP_PASSWORD` in szammam-db's `.env`, mirror it as `DB_PASSWORD` in this repo's `.env` (read by `docker compose`) and export it as an environment variable for `./mvnw spring-boot:run`, which does not read `.env` (see [compose.yaml](compose.yaml)).
2. Start the API with the `dev` profile ([application-dev.yml](src/main/resources/application-dev.yml)):
   ```bash
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev   # http://localhost:8080
   ```
   In IntelliJ: Run configuration → Active profiles: `dev` (or env var `SPRING_PROFILES_ACTIVE=dev`).

**Or run the API in Docker** (step 2 without a local JDK). After step 1:
```bash
docker compose up --build -d          # http://localhost:8080
docker compose logs -f app            # the log, including [DEV] SMS codes and e-mails
docker compose down                   # stop it (the database keeps running in szammam-db)
```
[compose.yaml](compose.yaml) builds the [Dockerfile](Dockerfile) (tests are not run in the build; run `./mvnw verify` first) and starts the app with the `dev` profile. It joins szammam-db's Docker network `szammam_default` and reaches the database as `db:5432`, so szammam-db must be up. `JWT_SECRET` is required (compose refuses to start without it, so the dev profile's public default secret never runs in a container). Settings such as `SZAMMAM_OWNER_PHONE_NUMBER`, `SZAMMAM_OWNER_PASSWORD` and `DB_PASSWORD` come from a git-ignored `.env` next to it (`KEY=value` lines). Port 8080 must be free, so stop an IntelliJ or `mvnw` run first.

The `dev` profile:
- connects to `jdbc:postgresql://localhost:5433/szammam` as `szammam_app` / `app-local`;
- uses a development JWT secret and a non-`Secure` refresh cookie (plain http);
- serves the OpenAPI specs and Swagger UI;
- allows the local frontends `http://localhost:5173` (panel) and `http://localhost:5174` (landing) in CORS;
- writes SMS codes and e-mails to the log instead of sending them (`szammam.notifications.log-only`), e.g. `[DEV] OTP for +48500000101 (LOGIN): 123456`.

`GET /actuator/health` is public; everything outside the three APIs and the API docs is denied.

### Run in local Kubernetes (kind)

Runs szammam-db's PostgreSQL, its migrations and the API in a local [kind](https://kind.sigs.k8s.io/) cluster, as a rehearsal for a real cluster ([ADR 0001](docs/adr/0001-kubernetes-locally.md)). Needs Docker running, `kind`, `kubectl`, this repo's `.env` (with `JWT_SECRET`) and szammam-db with its `.env` at `../szammam-db` (or set `SZAMMAM_DB_DIR`). On Windows run the scripts in Git Bash or WSL.

```bash
k8s/up.sh                                               # cluster, image, database, migrations, API
kubectl -n szammam-dev port-forward svc/api 8080:8080   # in another terminal: http://localhost:8080
k8s/down.sh                                             # delete the cluster and its data
```

`up.sh` is safe to re-run: it rebuilds and reloads the image, applies new migrations and restarts the API. Secrets and szammam-db's files are created from disk (`kubectl create ... --dry-run=client | kubectl apply`), never committed. The API runs with the `dev` profile like `compose.yaml`; the `postgres` Service stands in for szammam-db's `db`. Troubleshooting: `kubectl -n szammam-dev get pods`, `kubectl -n szammam-dev logs deployment/api` (add `--previous` after a crash), `kubectl -n szammam-dev logs job/flyway-migrate`.

## API docs and Postman

One OpenAPI 3.1 spec per surface, generated from the code. Each has summaries, request constraints, error codes per status and the auth scheme.

| Spec | Live (dev profile) | File |
|---|---|---|
| Mobile | `http://localhost:8080/v3/api-docs/mobile` | [docs/openapi/mobile.json](docs/openapi/mobile.json) |
| Partners panel | `http://localhost:8080/v3/api-docs/partners` | [docs/openapi/partners.json](docs/openapi/partners.json) |
| Admin panel | `http://localhost:8080/v3/api-docs/admin` | [docs/openapi/admin.json](docs/openapi/admin.json) |
| Landing page | `http://localhost:8080/v3/api-docs/landing` | [docs/openapi/landing.json](docs/openapi/landing.json) |

Outside the `dev` profile the docs and Swagger UI need an admin panel access token (ADMIN or OWNER) in the `Authorization: Bearer` header; anonymous requests get 401. In `dev` they are open (`szammam.docs.public: true`), because a browser cannot send that header to Swagger UI. `/actuator/info` is not public in any profile.

**Swagger UI**: http://localhost:8080/swagger-ui.html. Pick the spec at the top right, sign in with a request, then use **Authorize** and paste the `accessToken`.

The files are kept in step with the code by `OpenApiDocsTest`, which fails when an endpoint changes without them. After changing the API, regenerate them and commit:

```bash
./mvnw test -Dtest=OpenApiDocsTest -Dopenapi.update=true
```

Outside the `dev` profile the docs are off; set `OPENAPI_ENABLED=true` to serve them (e.g. on a staging server, with `OPENAPI_SERVER_URL`).

### Testing with Postman

1. **Start the app** with the `dev` profile on a database with szammam-db's dev seed (see above). The seed has an OWNER for the admin panel, **Olga Owner** (`+48500000109`, dev password `OwnerDev-2026!`, documented in szammam-db's `R__dev_seed.sql`), and a vendor, **Wiktor** (`+48500000102`), who has no password yet. Without the seed's OWNER, let the backend create one on startup with `SZAMMAM_OWNER_PHONE_NUMBER` and `SZAMMAM_OWNER_PASSWORD` (it runs only while no OWNER exists).
2. **Import** [postman/szammam.postman_collection.json](postman/szammam.postman_collection.json): Postman → **Import** → pick the file. It has one request for every endpoint, grouped as **Admin**, **Partners**, **Mobile** and **Landing**, in the order they make sense to run. Run **Admin** first: **Users › Set the seed vendor's password** gives Wiktor the password the **Partners** folder signs in with. **Partners › Couriers** adds a courier with the code their phone received: copy it from the app log into `courierCode`. The **Orders** folders read orders; to move one along, set `actionOrderId` (and `orderCourierId` / `pickupCode` for those requests), otherwise they skip. The collection variables already point at `http://localhost:8080` and the seed users (`ownerPhone`, `ownerPassword`, `vendorPhone`, `vendorPassword`, `customerPhone`, `landingPhone`); change them in the collection's **Variables** tab if yours differ.
3. **Sign in** with the first request of a folder; its script saves the tokens, and each folder sends its own bearer token:
   - Admin / Partners: **Auth › Log in**.
   - Mobile / Landing: **Auth › Request sign-in code**, copy the code from the app log (`[DEV] OTP for +48... (LOGIN): 123456`) into the `otpCode` (mobile) or `landingOtpCode` (landing) variable, then **Verify code and sign in**.
   Other codes and links go the same way: the request's description names the variable (`emailCode`, `phoneCode`, `confirmToken`).
4. **Refresh** when a request returns 401 (access tokens last 15 minutes): the folder's **Refresh** request. Mobile sends the saved refresh token in the body; the two panels and landing use the `szammam_refresh` cookie that Postman's cookie jar keeps, plus the `X-Requested-With` header the requests already have.

Requests that need an id or a code that is not there yet skip themselves (the reason is in the Postman console), so a whole folder or the whole collection can run in the **Collection Runner**. Requests that change a sign-in detail swap the variables on success (**Change my password**: `ownerPassword` ↔ `ownerNewPassword` and `vendorPassword` ↔ `vendorNewPassword`; **Change phone**: `customerPhone` ↔ `customerNewPhone`), so the next run changes it back. **Admin › Vendors** creates a vendor with a new account, approves, closes and deletes it, and the location / vehicle / schedule and menu / stock / offer folders add entries and delete them again, so repeated runs leave no clutter. **Remove device** signs the mobile session out (sessions on a removed device end). **Mobile › Danger zone › Delete my account** runs only with `allowDangerous` set to `true`.

The specs can be imported too (Import → `http://localhost:8080/v3/api-docs/partners`, or a file from `docs/openapi/`), but they come without the sign-in scripts.

Limits apply in Postman too:
- **SMS codes**: one per number every 60 s, 5 per hour.
- **Panel login**: locked for 15 minutes after 5 wrong passwords.
- **Refresh**: run one at a time; replaying an old refresh token after 10 s signs the user out everywhere.

## Configuration

| Setting (env var) | Default | Notes |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | – | required without the `dev` profile |
| `JWT_SECRET` | – | **required**: Base64 of at least 32 random bytes, e.g. `openssl rand -base64 48` |
| `PARTNERS_ORIGINS` | `https://partners.szammam.pl` | CORS origins of the partners panel (comma-separated) |
| `ADMIN_ORIGINS` | `https://admin.szammam.pl` | CORS origins of the admin panel (comma-separated) |
| `LANDING_ORIGINS` | `https://szammam.pl,https://www.szammam.pl` | CORS origins of the landing page |
| `PARTNERS_URL` / `LANDING_URL` | `https://partners.szammam.pl` / `https://szammam.pl` | redirect target of `/partners`; base of e-mail confirmation links |
| `SZAMMAM_OWNER_PHONE_NUMBER`, `SZAMMAM_OWNER_PASSWORD`, `SZAMMAM_OWNER_FULL_NAME`, `SZAMMAM_OWNER_EMAIL` | – | first OWNER, created on startup while no OWNER exists; leave unset afterwards |
| `SZAMMAM_OWNER_PROMOTE_EXISTING` | `false` | `szammam.owner.promote-existing`: allow promoting an existing user with `SZAMMAM_OWNER_PHONE_NUMBER` to OWNER and overwriting their password; otherwise the startup refuses with a warning. Remove `SZAMMAM_OWNER_PASSWORD` (and the other `SZAMMAM_OWNER_*`) after the first run |
| `szammam.notifications.log-only` | `false` | `true` only for local development. Off, the app **refuses to start** until real `OtpSender` (SMS) and `EmailSender` beans exist |
| `szammam.security.refresh-cookie.secure` | `true` | `false` in the `dev` profile (plain http); keep `true` everywhere else |
| `OPENAPI_ENABLED` | `false` | serve `/v3/api-docs/*` and Swagger UI (always on in the `dev` profile) |
| `OPENAPI_SERVER_URL` | `http://localhost:8080` | server URL written into the specs |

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

- **One filter chain per surface.** Each accepts only access tokens with its own audience, so an SMS sign-in on mobile can never become a password-protected panel session, and a vendor's partners session never opens the admin panel. Refresh tokens are bound to their surface too, and admin rights apply only on the admin panel.
- **Checked on every request.** The user and the session are loaded each time: a blocked or deleted user, or an ended session, is rejected at once. Roles always come from the database, never from the token.
- **Rotation with reuse detection.** Refresh tokens rotate on every use and are stored only as SHA-256 hashes. A replaced token presented again after the 10-second grace counts as stolen and ends every session of the user.
- **Cookie endpoints.** On both panels and the landing page, `/auth/refresh` and `/auth/logout` also require the `X-Requested-With` header. A form or another `*.szammam.pl` page cannot send it, and CORS allows only the configured origins.
- **Guessing and races.** SMS codes and refresh tokens are checked under row locks, and code issuing and panel logins under per-number / per-account advisory locks. Parallel requests therefore cannot get past the limits.
- **No enumeration.** Unknown login, wrong password and "no password" give the same answer in the same time. Asking for a taken phone number or e-mail looks like any other request, but nothing is delivered.
- **Strict request bodies.** Unknown JSON fields are rejected (`400 malformed_request`). Each role has its own response type, so hidden fields are absent from the JSON.
- **Audit.** Every change, sign-in and failed panel login is written to `audit_logs`, with actor, IP address and user agent.

## Tests

```bash
./mvnw verify                 # needs Docker running (Testcontainers starts postgres:18)
```

- Tests build their database the way every environment is built: szammam-db's `db/bootstrap/bootstrap.sql` as superuser, then its Flyway migrations as `szammam_owner` (no dev seed). They connect as `szammam_app`.
- The szammam-db folder is found via, in order: `-Dszammam.db.dir`, env `SZAMMAM_DB_DIR`, `../szammam-db` (if it has `db/migration`). See Prerequisites.
- Test overrides live in `src/test/resources/application-test.yml`; every Spring test runs with profile `test` (`@ActiveProfiles("test")` on `AbstractApiTest`, or on the class itself if it does not extend it).
- Most tests are API tests through the full security stack (`AbstractApiTest`), with a controllable clock for expiry and limits. Every access-matrix cell has a test.
- JaCoCo writes `target/site/jacoco/index.html`. `mvn verify` fails below **95 % line** or **90 % branch** coverage.
- CI (`.github/workflows/ci.yml`) runs `./mvnw verify` against szammam-db's `main` and builds the Docker image on every pull request and push to `main`.
- After every merge to `main`, `.github/workflows/images.yml` publishes the image to GitHub Container Registry as `ghcr.io/<owner>/szammam-api`, tagged `main` and `sha-<commit>` (private package; `docker login ghcr.io` with a token that can read packages).

## Code style

Formatter: [spring-javaformat](https://github.com/spring-io/spring-javaformat) (Spring style, tabs).
- Check: `./mvnw spring-javaformat:validate` (also runs in `./mvnw verify`, which fails on unformatted code).
- Apply: `./mvnw spring-javaformat:apply`.
- `.editorconfig` is the IDE source of truth (IntelliJ: optionally install the Spring Java Format plugin).

## Layout

```
com.szammam
├── api/
│   ├── common/    shared DTOs and views per role, refresh cookie, own sessions, profile-change confirmation
│   ├── mobile/    /api/mobile/v1 controllers
│   ├── partners/  /api/partners/v1 controllers (vendor: own account, own business)
│   ├── admin/     /api/admin/v1 controllers (users, vendors, food types, roles, audit)
│   ├── landing/   /api/landing/v1 controllers
│   └── docs/      OpenAPI groups per surface, @ApiErrors → problem responses
├── security/      filter chains, JWT issuing and validation, AuthUser principal, 401/403 bodies
├── identity/      domain · repository · service (sign-in, sessions, OTP, users, devices, profile changes, owner bootstrap)
├── vendor/        vendors: domain · repository · service (profile and status workflow, locations, vehicles, weekly schedule, couriers)
├── catalog/       menu categories and items, daily stock, offers: domain · repository · service
├── order/         orders (vendor side): workflow, history, pickup codes, deliveries, payment on pickup, commissions
├── analytics/     live SQL figures (summary, sales, top items / vendors) and read-only payouts
├── dictionary/    dictionaries: food types (admin-edited), allergens (EU reference data)
├── audit/         append-only audit log
└── common/        clock, password encoder, enum converters, advisory locks, error handling, paging
```

## Not yet in place

- **Notifications.** Real SMS and e-mail senders: implement `OtpSender` and `EmailSender` (e.g. https://textbee.dev/free-sms-api for SMS). Until then only the `dev` profile starts.
- **Shared IP-based rate limiting.** Code requests and panel logins are limited per client IP and code requests globally (`szammam.rate-limit.*`, 429 with `Retry-After`), but in memory per instance; use the gateway or a shared store when running several instances. CAPTCHA or device attestation on code requests is not in place.
- **Client IP behind a proxy.** `server.forward-headers-strategy: native` takes the client IP from `X-Forwarded-For` only when the request comes from an internal/private address. A proxy on a public address needs `server.tomcat.remoteip.internal-proxies`; until then the rate limit and audit see the proxy, and all its clients share one limit.
- **Customer ordering** (cart and checkout on mobile, pickup codes, stock reservation and offer counters) is the next round; online payments with it. The vendor business phases A–F of docs/access-matrix.md are in place.
- **Settlement** (creating payouts from commissions and cash collected): payouts are only listed so far.
- **Courier app.** Couriers can be added and managed, but they do not sign in to update deliveries yet.
