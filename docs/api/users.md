# Users API — `UserController`

Base path: `/api/v1/users` · Conventions and error format: [README.md](README.md)

| Method | Path | Success | Purpose |
|---|---|---|---|
| POST | `/api/v1/users` | 201 | Create a user |
| GET | `/api/v1/users` | 200 | List users (paged) |
| GET | `/api/v1/users/{id}` | 200 | Get one user |
| PATCH | `/api/v1/users/{id}` | 200 | Partial update |
| DELETE | `/api/v1/users/{id}` | 204 | Soft delete |
| GET | `/api/v1/users/{id}/roles` | 200 | List the user's roles |
| PUT | `/api/v1/users/{id}/roles/{roleCode}` | 200 | Grant a role (idempotent) |
| DELETE | `/api/v1/users/{id}/roles/{roleCode}` | 204 | Revoke a role |

## Types

```ts
export type UserStatus = 'PENDING' | 'ACTIVE' | 'BLOCKED';
export type RoleCode = 'ADMIN' | 'VENDOR' | 'COURIER' | 'CUSTOMER'; // roles are DB rows; see GET /api/v1/roles

export interface UserResponse {
  id: UUID;
  fullName: string;
  phoneNumber: string;
  email: string | null;
  phoneVerified: boolean;
  phoneVerifiedAt: IsoDateTime | null;
  status: UserStatus;
  locale: string;               // "pl", "en", "pl-PL"
  roles: RoleCode[];            // sorted alphabetically
  lastLoginAt: IsoDateTime | null;
  createdAt: IsoDateTime;
  updatedAt: IsoDateTime;
}

export interface CreateUserRequest {
  fullName: string;
  phoneNumber: string;
  email?: string;
  password?: string;
  locale?: string;
  roles?: RoleCode[];
}

export interface UpdateUserRequest {
  fullName?: string;
  email?: string;
  locale?: string;
  status?: UserStatus;
}

export interface UserRoleResponse {
  code: RoleCode;
  name: string;
  grantedBy: UUID | null;
  grantedAt: IsoDateTime;
}
```

`passwordHash` is never returned.

---

## POST `/api/v1/users`

Creates a user. New users start as `PENDING` with an unverified phone; verifying an OTP makes them `ACTIVE` (see [auth.md](auth.md)).

**Body**

| Field | Type | Required | Rules |
|---|---|---|---|
| `fullName` | string | yes | 1–120 chars, not blank; trimmed |
| `phoneNumber` | string | yes | E.164, e.g. `+48123456789`; unique |
| `email` | string | no | valid email, ≤ 255; unique (case-insensitive) |
| `password` | string | no | 8–72 chars (web panel users: admin, vendor); stored hashed |
| `locale` | string | no | `^[a-z]{2}(-[A-Z]{2})?$`; default `"pl"` |
| `roles` | string[] | no | role codes; default `["CUSTOMER"]` |

```http
POST /api/v1/users
Content-Type: application/json

{
  "fullName": "Anna Nowak",
  "phoneNumber": "+48123456789",
  "email": "anna@example.com",
  "locale": "en",
  "roles": ["CUSTOMER"]
}
```

**201 Created** — header `Location: /api/v1/users/{id}`

```json
{
  "id": "01a1f480-77e3-7d66-b597-d566eb872168",
  "fullName": "Anna Nowak",
  "phoneNumber": "+48123456789",
  "email": "anna@example.com",
  "phoneVerified": false,
  "phoneVerifiedAt": null,
  "status": "PENDING",
  "locale": "en",
  "roles": ["CUSTOMER"],
  "lastLoginAt": null,
  "createdAt": "2026-11-19T15:50:22.418734Z",
  "updatedAt": "2026-11-19T15:50:22.418734Z"
}
```

**Errors**

| Status | `code` | When |
|---|---|---|
| 400 | `validation_failed` | Field rules broken (`errors` lists fields) |
| 404 | `not_found` | A code in `roles` does not exist |
| 409 | `phone_taken` | Phone already registered |
| 409 | `email_taken` | Email already registered |

---

## GET `/api/v1/users`

Paged list, newest first by default.

| Query param | Default | Notes |
|---|---|---|
| `status` | — | Optional filter: `PENDING`, `ACTIVE`, `BLOCKED` |
| `page` | `0` | |
| `size` | `20` | |
| `sort` | `createdAt,desc` | Any `UserResponse` field name, e.g. `fullName,asc` |

```http
GET /api/v1/users?status=ACTIVE&page=0&size=20&sort=fullName,asc
```

**200 OK** — `PageResponse<UserResponse>`

```json
{
  "content": [ { "id": "01a1f480-...", "fullName": "Anna Nowak", "...": "..." } ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

Deleted users never appear.

---

## GET `/api/v1/users/{id}`

**200 OK** — `UserResponse`

| Status | `code` | When |
|---|---|---|
| 404 | `not_found` | Unknown or deleted user |

---

## PATCH `/api/v1/users/{id}`

Partial update; omitted fields stay unchanged. The phone number cannot be changed here — use the OTP `PHONE_CHANGE` flow in [auth.md](auth.md).

| Field | Type | Rules |
|---|---|---|
| `fullName` | string | 1–120 chars; trimmed |
| `email` | string | valid email, ≤ 255; unique |
| `locale` | string | `^[a-z]{2}(-[A-Z]{2})?$` |
| `status` | `UserStatus` | Setting `BLOCKED` also revokes all of the user's sessions |

```http
PATCH /api/v1/users/01a1f480-77e3-7d66-b597-d566eb872168
Content-Type: application/json

{ "fullName": "Anna Kowalska", "status": "ACTIVE" }
```

**200 OK** — updated `UserResponse`

| Status | `code` | When |
|---|---|---|
| 400 | `validation_failed` | Field rules broken |
| 404 | `not_found` | Unknown or deleted user |
| 409 | `email_taken` | Email belongs to another user |

---

## DELETE `/api/v1/users/{id}`

Soft delete: the user disappears from every endpoint, all sessions are revoked, and the phone number / email become free for a new account. History (audit log) is kept.

**204 No Content**

| Status | `code` | When |
|---|---|---|
| 404 | `not_found` | Unknown or already deleted user |

---

## GET `/api/v1/users/{id}/roles`

**200 OK** — `UserRoleResponse[]`

```json
[
  { "code": "CUSTOMER", "name": "Customer", "grantedBy": null, "grantedAt": "2026-11-19T15:50:22.418734Z" },
  { "code": "VENDOR", "name": "Vendor", "grantedBy": "01a1f47f-1111-7000-8000-000000000000", "grantedAt": "2026-11-19T16:02:10.120000Z" }
]
```

| Status | `code` | When |
|---|---|---|
| 404 | `not_found` | Unknown user |

---

## PUT `/api/v1/users/{id}/roles/{roleCode}`

Grants a role. Idempotent: if the user already has it, the existing assignment is returned unchanged.

Body is optional:

| Field | Type | Notes |
|---|---|---|
| `grantedBy` | UUID | The admin granting the role (must be an existing user) |

```http
PUT /api/v1/users/01a1f480-77e3-7d66-b597-d566eb872168/roles/VENDOR
Content-Type: application/json

{ "grantedBy": "01a1f47f-1111-7000-8000-000000000000" }
```

**200 OK** — `UserRoleResponse`

| Status | `code` | When |
|---|---|---|
| 400 | `granted_by_unknown` | `grantedBy` user does not exist |
| 404 | `not_found` | Unknown user or role code |

---

## DELETE `/api/v1/users/{id}/roles/{roleCode}`

**204 No Content**

| Status | `code` | When |
|---|---|---|
| 404 | `not_found` | Unknown user, or the user does not have this role |

---

Every create / update / delete / grant / revoke is written to the audit log (`entityType: "users"`), see [audit-logs.md](audit-logs.md).
