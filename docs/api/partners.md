# Partners panel API — `/api/partners/v1`

`partners.szammam.pl`, for `ADMIN`, `VENDOR` and `OWNER`. Conventions, tokens, error codes and shared types: [README.md](README.md). Field-level rules: [../access-matrix.md](../access-matrix.md).

**Roles**:
- **VENDOR**: own account only.
- **ADMIN**: every user, roles (except ADMIN and OWNER), devices, sessions, audit log.
- **OWNER**: everything an ADMIN can, plus granting and revoking ADMIN, and approving ADMIN e-mail changes.

The first OWNER is created on backend startup from configuration, never through the API.

| Method | Path | Who | Success | Purpose |
|---|---|---|---|---|
| POST | `/auth/login` | – | 200 | Phone or e-mail + password; sets the refresh cookie |
| POST | `/auth/refresh` | cookie + `X-Requested-With` | 200 | New access token; replaces the cookie |
| POST | `/auth/logout` | cookie + `X-Requested-With` | 204 | End the session; clears the cookie |
| GET / PATCH | `/users/me` | all | 200 / 202 | Own account |
| POST | `/users/me/password` | all | 204 | Change own password |
| GET | `/users/me/pending-changes` | all | 200 | Own changes waiting for confirmation |
| POST | `/users/me/email/confirm` | all | 200 | Confirm an own e-mail change with the SMS code |
| GET / DELETE | `/sessions`, `/sessions/{id}` | all | 200 / 204 | Own sessions |
| POST | `/profile-changes/confirm` | – | 200 | Confirm an e-mail link |
| GET / POST | `/users` | ADMIN, OWNER | 200 / 201 | Search users; create a user |
| GET / PATCH / DELETE | `/users/{id}` | ADMIN, OWNER | 200 / 200·202 / 204 | Read, change, delete (soft) |
| PUT | `/users/{id}/password` | ADMIN, OWNER | 204 | Set or reset a password |
| POST | `/users/{id}/roles` | ADMIN, OWNER | 200 | Grant a role |
| DELETE | `/users/{id}/roles/{role}` | ADMIN, OWNER | 200 | Revoke a role |
| GET | `/users/{id}/devices` | ADMIN, OWNER | 200 | Devices of a user (no push tokens) |
| GET / DELETE | `/users/{id}/sessions`, `/users/{id}/sessions/{sessionId}` | ADMIN, OWNER | 200 / 204 | Sessions of a user |
| GET | `/roles` | ADMIN, OWNER | 200 | Role dictionary |
| GET | `/audit-logs` | ADMIN, OWNER | 200 | Audit trail |
| GET | `/profile-changes/approvals` | OWNER | 200 | ADMIN e-mail changes waiting for approval |
| POST | `/profile-changes/approvals/{id}/approve`, `.../reject` | OWNER | 200 | Decide one |

A role without access gets `403 forbidden`. No or an invalid token gets `401 unauthorized`.

## Types

```ts
/** ADMIN and OWNER: every field, for any user (and for themselves). */
export interface AdminUser {
  id: UUID;
  fullName: string;
  phoneNumber: string;
  email: string | null;
  phoneVerifiedAt: IsoDateTime | null;
  phoneVerified: boolean;
  status: UserStatus;
  locale: string;
  roles: Role[];
  lastLoginAt: IsoDateTime | null;
  createdAt: IsoDateTime;
  updatedAt: IsoDateTime;
}

/** VENDOR, own record: no status, phoneVerifiedAt or updatedAt (absent, not null). */
export interface VendorUser {
  id: UUID;
  fullName: string;
  phoneNumber: string;
  email: string | null;
  phoneVerified: boolean;
  locale: string;
  roles: Role[];
  lastLoginAt: IsoDateTime | null;
  createdAt: IsoDateTime;
}

export interface LoginRequest { login: string; password: string }   // login: phone or e-mail

export interface WebTokenResponse {
  accessToken: string;          // keep in memory only, not in localStorage
  tokenType: 'Bearer';
  expiresIn: number;            // seconds (900)
  newUser: false;
}

export interface UpdateMeRequest {
  fullName?: string;
  email?: string;
  emailConfirmation?: EmailConfirmation;   // VENDOR only; default EMAIL_LINK
  phoneNumber?: string;                    // ADMIN and OWNER only
  locale?: string;
}

export interface ChangePasswordRequest { currentPassword: string; newPassword: string }

export interface CreateUserRequest {
  fullName: string;
  phoneNumber: string;
  email?: string;
  password?: string;            // needed for panel sign-in; 10+ characters
  locale?: string;              // default "pl"
  status?: UserStatus;          // default ACTIVE
  roles?: Role[];               // default ["CUSTOMER"]
}

export interface UpdateUserRequest {
  fullName?: string;
  phoneNumber?: string;
  email?: string;               // "" removes it (not for another ADMIN; see below)
  locale?: string;
  status?: UserStatus;
}

export interface AdminDevice {
  id: UUID;
  platform: DevicePlatform;
  appVersion: string | null;
  lastSeenAt: IsoDateTime | null;
  createdAt: IsoDateTime;       // no pushToken: never shown in the panel
}

export interface RoleEntry { id: number; code: Role; name: string }

export interface AuditLog {
  id: number;
  actorUserId: UUID | null;     // null = system (e.g. owner bootstrap, failed login)
  action: string;               // create, update, delete, grant_role, revoke_role, set_password, change_password,
                                // change_phone, login, login_failed, sign_up, request_change, confirm_change,
                                // reject_change, bootstrap_owner
  entityType: string;           // "users", "profile_changes"
  entityId: string;
  oldValues: Record<string, unknown> | null;
  newValues: Record<string, unknown> | null;
  ipAddress: string | null;
  userAgent: string | null;
  createdAt: IsoDateTime;
}
```

## Sign-in

```ts
const res = await fetch('/api/partners/v1/auth/login', {
  method: 'POST',
  credentials: 'include',                  // stores the httpOnly refresh cookie
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ login, password }),
});
```

| Answer | Meaning |
|---|---|
| `200` | Signed in. Cookie `szammam_refresh` set (7 days, path `/api/partners/v1/auth`). |
| `401 invalid_credentials` | Wrong login or password. The answer never says which. |
| `403 not_a_partner` | Correct password, but the account has no panel role (e.g. only `CUSTOMER`). |
| `403 user_blocked` / `user_not_active` | Correct password, account `BLOCKED` / `PENDING`. |
| `429 too_many_attempts` | 5 wrong passwords for this account in 15 minutes; locked until `Retry-After`, even with the right password. A successful sign-in resets the count. |

Refresh and logout: [README.md](README.md#authentication). Both need `credentials: 'include'` and `X-Requested-With`. Every refresh checks again that the account still has a panel role.

## Own account (`/users/me`)

`GET /users/me` returns `AdminUser` for ADMIN and OWNER, `VendorUser` for VENDOR.

`PATCH /users/me` → `200`, or `202` when part of it waits for confirmation:

| Field | OWNER | ADMIN | VENDOR |
|---|---|---|---|
| `fullName` | at once | at once | e-mail link to the **current** address (`409 email_required` if none) |
| `email` | at once | OWNER approval | e-mail link to the **new** address (default) or SMS code (`emailConfirmation: "SMS_OTP"`) |
| `phoneNumber` | at once (unverified) | at once (unverified) | `403 field_read_only` |
| `locale` | at once | at once | at once |

- Vendor SMS confirmation: `POST /users/me/email/confirm` `{ "code" }` → `200` with the updated user. Without a waiting SMS change → `404 no_pending_change`.
- E-mail links open `https://partners.szammam.pl/confirm-change?token=...`. That page posts `POST /profile-changes/confirm` `{ "token" }`, needs no sign-in, and answers like the landing page ([landing.md](landing.md#confirm-an-e-mail-link)).
- `GET /users/me/pending-changes` → `PendingChange[]`.

**Own password**: `POST /users/me/password` `{ "currentPassword", "newPassword" }` → `204`. Every **other** session of the user ends; this one stays. Errors: `400 invalid_current_password`, `400 weak_password`.

**Sessions**: `GET /sessions`, `DELETE /sessions/{id}`, as on mobile ([mobile.md](mobile.md#sessions)).

## Users (ADMIN, OWNER)

**Search**: `GET /users?q=&status=&role=&page=0&size=20&sort=createdAt,desc` → `PageResponse<AdminUser>`.
- `q`: part of the name, e-mail or phone, any letter case.
- `status`: `PENDING` / `ACTIVE` / `BLOCKED`.
- `role`: a role code.

**Create**: `POST /users` → `201 AdminUser` with a `Location` header. The account is `ACTIVE` unless `status` says otherwise; with a `password` and the `VENDOR` role it can sign in to the panel at once. Errors: `409 phone_taken`, `409 email_taken`, `400 invalid_phone`, `400 weak_password`, `400 unknown_role`, `403 owner_required` (`ADMIN` role), `403 role_not_grantable` (`OWNER` role).

**Change**: `PATCH /users/{id}` → `200 AdminUser`.
- A new phone number is unverified (`phoneVerified: false`) until the user verifies it.
- Status `BLOCKED` or `PENDING` signs the user out everywhere at once.
- Another **ADMIN**'s e-mail, changed by an ADMIN, waits for OWNER approval (`202`). The other fields in the same request apply at once, and removing that e-mail is `403 owner_required`. The OWNER changes it directly.
- On your **own** id the own-record rules above apply, and `status` is `403 cannot_change_own_account`.

**Delete**: `DELETE /users/{id}` → `204`. A soft delete: the user disappears from every list, all their sessions end, and their phone and e-mail become free. You cannot delete yourself or an OWNER.

**Password**: `PUT /users/{id}/password` `{ "password" }` → `204`. All of the user's sessions end. Not for your own account; use `/users/me/password`.

**Roles**:
- Grant: `POST /users/{id}/roles` `{ "role": "VENDOR" }` → `200 AdminUser`. Granting a role the user already has is fine.
- Revoke: `DELETE /users/{id}/roles/VENDOR` → `200 AdminUser`, or `404` if the user does not have it.
- Only the OWNER grants or revokes `ADMIN` (`403 owner_required`). `OWNER` itself never changes here (`403 role_not_grantable`). Nobody changes their own roles.

**The OWNER account**: an ADMIN can read it, but not change it, its password or its roles (`403 owner_protected`).

**Devices and sessions of a user**:
- `GET /users/{id}/devices` → `AdminDevice[]`, without push tokens.
- `GET /users/{id}/sessions` → `Session[]`.
- `DELETE /users/{id}/sessions/{sessionId}` → `204`: that session ends at once.

## Roles and audit (ADMIN, OWNER)

- `GET /roles` → `RoleEntry[]`: `ADMIN`, `VENDOR`, `COURIER`, `CUSTOMER`, `OWNER`.
- `GET /audit-logs?entityType=users&entityId=<id>&actorUserId=<id>&action=update&page=0&size=50` → `PageResponse<AuditLog>`, newest first. Every filter is optional. Snapshots never contain passwords.

## OWNER approvals

- `GET /profile-changes/approvals` → `PendingChange[]`: ADMIN e-mail changes waiting for a decision, oldest first. `userId` is the admin concerned.
- `POST /profile-changes/approvals/{id}/approve` → `200 PendingChange` (`CONFIRMED`). The e-mail changes, or `409 email_taken` if it was taken meanwhile.
- `POST /profile-changes/approvals/{id}/reject` → `200 PendingChange` (`REJECTED`).
- Unknown, already decided or expired (7 days) → `404`.
