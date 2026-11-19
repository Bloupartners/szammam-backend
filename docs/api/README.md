# Szammam API — Frontend Guide

One file per controller:

| File | Controller | Paths |
|---|---|---|
| [users.md](users.md) | `UserController` | `/api/v1/users`, `/api/v1/users/{id}/roles` |
| [roles.md](roles.md) | `RoleController` | `/api/v1/roles` |
| [devices.md](devices.md) | `DeviceController` | `/api/v1/users/{userId}/devices`, `/api/v1/devices` |
| [auth.md](auth.md) | `AuthController` | `/api/v1/auth/*`, `/api/v1/users/{userId}/sessions`, `/api/v1/sessions` |
| [audit-logs.md](audit-logs.md) | `AuditLogController` | `/api/v1/audit-logs` |

## Conventions

| Topic | Rule |
|---|---|
| Base URL (local) | `http://localhost:8080` — all paths start with `/api/v1` |
| Format | JSON in and out. Send `Content-Type: application/json` on POST / PUT / PATCH. |
| IDs | UUID strings (UUIDv7) for users, devices, sessions, OTPs. Roles use small integers; audit logs use integers. |
| Timestamps | ISO-8601 in UTC, e.g. `"2026-11-19T15:50:22.418734Z"`. |
| Nulls | Optional fields are **included** with `null` (not omitted). |
| Enums | Upper case in the API: `PENDING`, `LOGIN`, `ANDROID`. (The audit-log `oldValues` / `newValues` snapshots are the one exception — they store DB values, e.g. `"active"`.) |
| Phone numbers | E.164 with a leading `+`: `^\+[1-9]\d{6,14}$`, e.g. `+48123456789`. |
| Partial updates | `PATCH` bodies: send only fields you want to change; `null` / missing = unchanged. |
| Authentication | **None yet.** Every endpoint is open. Login returns a refresh token only; access tokens (JWT) come with Spring Security later. |
| CORS | Not configured on the backend. In development, proxy `/api` through Vite (see below). |

### Vite dev proxy (szammam-frontend)

```ts
// vite.config.ts
export default defineConfig({
  plugins: [react()],
  server: {
    proxy: { '/api': 'http://localhost:8080' },
  },
});
```

Then call relative URLs: `fetch('/api/v1/users')`.

## Paging

List endpoints that page accept Spring Data query params:

| Param | Default | Notes |
|---|---|---|
| `page` | `0` | Zero-based |
| `size` | per endpoint | |
| `sort` | per endpoint | `field,asc` or `field,desc`; repeatable |

Response shape:

```json
{
  "content": [ ... ],
  "page": 0,
  "size": 20,
  "totalElements": 42,
  "totalPages": 3
}
```

## Errors

Errors use RFC 9457 problem JSON (`Content-Type: application/problem+json`). Business errors carry a stable `code` — switch on `code`, not on `detail` text.

```json
{
  "title": "Conflict",
  "status": 409,
  "detail": "Phone number is already registered",
  "instance": "/api/v1/users",
  "code": "phone_taken"
}
```

Validation errors (`400`, `code: "validation_failed"`) add a field → message map:

```json
{
  "status": 400,
  "title": "Bad Request",
  "instance": "/api/v1/users",
  "detail": "Validation failed",
  "code": "validation_failed",
  "errors": {
    "phoneNumber": "must be in E.164 format, e.g. +48123456789",
    "email": "must be a well-formed email address"
  }
}
```

Malformed JSON, an unknown enum value or a non-UUID path id also return `400`, but without `code`.

### All error codes

| `code` | Status | Where |
|---|---|---|
| `validation_failed` | 400 | Any endpoint with a body |
| `not_found` | 404 | Unknown user, role, device, session, role assignment, phone (OTP request) |
| `phone_taken` | 409 | Create user, OTP `PHONE_CHANGE` |
| `email_taken` | 409 | Create / update user |
| `granted_by_unknown` | 400 | Grant role with unknown `grantedBy` |
| `push_token_taken` | 409 | Update device |
| `user_id_required` | 400 | OTP request for `PHONE_CHANGE` without `userId` |
| `otp_invalid` | 400 | OTP verify: wrong, expired or already used code |
| `otp_attempts_exceeded` | 429 | OTP verify: 5 wrong attempts on this code |
| `user_blocked` | 403 | OTP verify for a `BLOCKED` user |
| `device_unknown` | 400 | OTP verify with a `deviceId` not owned by the user |
| `invalid_refresh_token` | 401 | Refresh with an invalid, expired or revoked token |
| `data_conflict` | 409 | Database constraint hit (rare race; retry or show generic error) |

## Shared TypeScript types

```ts
export type UUID = string;
export type IsoDateTime = string;

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface ApiProblem {
  type?: string;            // omitted when it is the default "about:blank"
  title: string;
  status: number;
  detail?: string;
  instance?: string;
  code?: string;
  errors?: Record<string, string>;
}
```

Per-endpoint types are in each controller file.
