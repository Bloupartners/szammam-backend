# Auth & Sessions API — `AuthController`

Conventions and error format: [README.md](README.md)

Login is by SMS one-time code (OTP). A successful login returns a **refresh token**: an opaque string the client stores and exchanges for a new one. Sessions = active refresh tokens.

> No access tokens yet: other endpoints do not check authentication. Store the refresh token now; a later backend release adds short-lived access tokens obtained with it.

| Method | Path | Success | Purpose |
|---|---|---|---|
| POST | `/api/v1/auth/otp/request` | 202 | Send a code by SMS |
| POST | `/api/v1/auth/otp/verify` | 200 | Check the code (login / verify phone / change phone) |
| POST | `/api/v1/auth/refresh` | 200 | Exchange a refresh token for a new one |
| POST | `/api/v1/auth/logout` | 204 | Revoke a refresh token |
| GET | `/api/v1/users/{userId}/sessions` | 200 | List a user's active sessions |
| DELETE | `/api/v1/sessions/{id}` | 204 | Revoke one session (e.g. "log out other device") |

## Types

```ts
export type OtpPurpose = 'LOGIN' | 'PHONE_VERIFICATION' | 'PHONE_CHANGE';

export interface OtpRequest {
  phoneNumber: string;
  purpose: OtpPurpose;
  userId?: UUID;            // required for PHONE_CHANGE
}

export interface OtpRequestResponse {
  otpId: UUID;
  expiresAt: IsoDateTime;   // the code itself is never returned
}

export interface OtpVerifyRequest {
  phoneNumber: string;
  purpose: OtpPurpose;
  code: string;             // digits only
  deviceId?: UUID;          // LOGIN only: bind the session to a registered device
}

export interface TokenResponse {
  sessionId: UUID;
  token: string;            // shown once — store it securely
  expiresAt: IsoDateTime;
}

export interface OtpVerifyResponse {
  userId: UUID;
  refreshToken: TokenResponse | null;   // only for LOGIN
}

export interface RefreshRequest {
  refreshToken: string;
}

export interface SessionResponse {
  id: UUID;
  deviceId: UUID | null;
  createdAt: IsoDateTime;
  expiresAt: IsoDateTime;
}
```

## Flows

**Login (existing user)**
1. `POST /auth/otp/request` `{ phoneNumber, purpose: "LOGIN" }`
2. User types the SMS code → `POST /auth/otp/verify` `{ phoneNumber, purpose: "LOGIN", code, deviceId? }`
3. Store `refreshToken.token`. The user is now `ACTIVE`, phone verified.

**Sign-up**
1. `POST /api/v1/users` (see [users.md](users.md)) → user is `PENDING`.
2. Then the login flow above (or `PHONE_VERIFICATION` if you don't want a session yet). Either one activates the account.

**Change phone number**
1. `POST /auth/otp/request` `{ phoneNumber: <new number>, purpose: "PHONE_CHANGE", userId }`
2. `POST /auth/otp/verify` `{ phoneNumber: <new number>, purpose: "PHONE_CHANGE", code }` → the user's phone is replaced.

**Keep the session alive**: call `POST /auth/refresh` and replace the stored token with the new one. The old token stops working immediately (rotation).

## Limits

| Setting | Value |
|---|---|
| Code length | 6 digits |
| Code lifetime | 5 minutes |
| Wrong attempts per code | 5, then `429` — request a new code |
| Refresh token lifetime | 30 days |

Requesting a new code does not invalidate older unused codes, but verify always checks the **most recent** one. In development the code is not sent by SMS; it is printed in the backend log as `[DEV] OTP for +48... (LOGIN): 123456`.

---

## POST `/api/v1/auth/otp/request`

| Field | Type | Required | Rules |
|---|---|---|---|
| `phoneNumber` | string | yes | E.164. For `LOGIN` / `PHONE_VERIFICATION`: a registered number. For `PHONE_CHANGE`: the **new**, unused number. |
| `purpose` | `OtpPurpose` | yes | |
| `userId` | UUID | for `PHONE_CHANGE` | The user changing their number |

```http
POST /api/v1/auth/otp/request
Content-Type: application/json

{ "phoneNumber": "+48123456789", "purpose": "LOGIN" }
```

**202 Accepted**

```json
{ "otpId": "01a1f480-78af-73c2-83b1-b3cea842c78f", "expiresAt": "2026-11-19T15:55:22.575813Z" }
```

| Status | `code` | When |
|---|---|---|
| 400 | `validation_failed` | Bad phone format, missing purpose |
| 400 | `user_id_required` | `PHONE_CHANGE` without `userId` |
| 404 | `not_found` | `LOGIN` / `PHONE_VERIFICATION`: phone not registered; `PHONE_CHANGE`: unknown `userId` |
| 409 | `phone_taken` | `PHONE_CHANGE`: new number already registered |

---

## POST `/api/v1/auth/otp/verify`

| Field | Type | Required | Rules |
|---|---|---|---|
| `phoneNumber` | string | yes | Same number the code was sent to |
| `purpose` | `OtpPurpose` | yes | Same purpose as the request |
| `code` | string | yes | 4–8 digits (codes are 6 today) |
| `deviceId` | UUID | no | `LOGIN` only; must be a device of this user |

```http
POST /api/v1/auth/otp/verify
Content-Type: application/json

{ "phoneNumber": "+48123456789", "purpose": "LOGIN", "code": "076492", "deviceId": "01a1f481-0a2b-7c3d-9e4f-5a6b7c8d9e0f" }
```

**200 OK** — `LOGIN`

```json
{
  "userId": "01a1f480-77e3-7d66-b597-d566eb872168",
  "refreshToken": {
    "sessionId": "01a1f482-1b2c-7d3e-8f40-516273849506",
    "token": "q3V8m2...opaque...Xk",
    "expiresAt": "2026-12-19T16:01:00.000000Z"
  }
}
```

**200 OK** — `PHONE_VERIFICATION` / `PHONE_CHANGE`

```json
{ "userId": "01a1f480-77e3-7d66-b597-d566eb872168", "refreshToken": null }
```

Side effects: `LOGIN` and `PHONE_VERIFICATION` mark the phone verified and turn a `PENDING` user `ACTIVE`; `LOGIN` also sets `lastLoginAt`. `PHONE_CHANGE` replaces the user's phone number.

| Status | `code` | When |
|---|---|---|
| 400 | `validation_failed` | Bad formats |
| 400 | `otp_invalid` | Wrong code, expired, already used, or none requested. Counts as an attempt. |
| 429 | `otp_attempts_exceeded` | 5 wrong attempts on this code |
| 403 | `user_blocked` | User is `BLOCKED` |
| 400 | `device_unknown` | `deviceId` does not exist or belongs to another user |
| 409 | `phone_taken` | `PHONE_CHANGE`: number was taken in the meantime |

---

## POST `/api/v1/auth/refresh`

Rotates the token: the sent token is revoked and a new one is returned. Always replace the stored token.

```http
POST /api/v1/auth/refresh
Content-Type: application/json

{ "refreshToken": "q3V8m2...opaque...Xk" }
```

**200 OK** — `TokenResponse`

```json
{
  "sessionId": "01a1f483-...",
  "token": "Zp9...new...Qa",
  "expiresAt": "2026-12-19T16:10:00.000000Z"
}
```

| Status | `code` | When |
|---|---|---|
| 400 | `validation_failed` | Empty token |
| 401 | `invalid_refresh_token` | Unknown, expired or revoked — send the user to login |

---

## POST `/api/v1/auth/logout`

Revokes the given refresh token. Always `204`, even if the token was unknown or already revoked, so the client can clear its storage without checking.

```http
POST /api/v1/auth/logout
Content-Type: application/json

{ "refreshToken": "Zp9...new...Qa" }
```

**204 No Content**

---

## GET `/api/v1/users/{userId}/sessions`

Active (not revoked, not expired) sessions, newest first. Token values are never returned.

**200 OK** — `SessionResponse[]`

```json
[
  {
    "id": "01a1f483-...",
    "deviceId": "01a1f481-0a2b-7c3d-9e4f-5a6b7c8d9e0f",
    "createdAt": "2026-11-19T16:10:00.000000Z",
    "expiresAt": "2026-12-19T16:10:00.000000Z"
  }
]
```

| Status | `code` | When |
|---|---|---|
| 404 | `not_found` | Unknown user |

---

## DELETE `/api/v1/sessions/{id}`

Revokes one session by its id (from the list above or `TokenResponse.sessionId`). Revoking an already revoked session is fine.

**204 No Content**

| Status | `code` | When |
|---|---|---|
| 404 | `not_found` | Unknown session id |
