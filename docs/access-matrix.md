# Access matrix

Who can **read (R)** and **write (W)** which field, per API surface and role. The backend implements exactly this table and every cell has a test. Endpoints and request shapes: [api/README.md](api/README.md).

Change a cell here first, then in the code and its test.

Legend: `RW` read + write · `R` read only · `-` not visible (field absent from the JSON) · `own` = only the signed-in user's own record.

## API surfaces

| Surface | Domain | Base path | Who | Sign-in |
|---|---|---|---|---|
| Landing | `szammam.pl` | `/api/landing/v1` | anyone | customer sign-up / sign-in by SMS code (same account as the mobile app); link to `partners.szammam.pl` |
| Partners web panel | `partners.szammam.pl` | `/api/partners/v1` | `ADMIN`, `VENDOR`, `OWNER` | phone or e-mail + password → JWT access token, refresh token in httpOnly cookie |
| Mobile app (Android, iOS) | — | `/api/mobile/v1` | any active user (customers; a vendor previews their own business with the same account) | SMS OTP → JWT access token + rotating refresh token |

A token from one surface is not accepted by another. The mobile app has no management fields.

## Roles

| Role | Panel | Notes |
|---|---|---|
| `OWNER` | everything `ADMIN` can, plus: grants and revokes `ADMIN`; approves `ADMIN` e-mail changes; changes its own e-mail directly | Created on backend startup from configuration (`SZAMMAM_OWNER_*`) while none exists. Never granted, revoked, changed by an `ADMIN` or deleted through the API. |
| `ADMIN` | the "ADMIN (any user)" column below | Cannot grant or revoke `ADMIN` / `OWNER`, change an `OWNER` account, or change their own status, roles or password through the admin endpoints. |
| `VENDOR` | the "VENDOR (own)" column below | Sees no other users. |
| `CUSTOMER`, `COURIER` | – (no panel access) | Use the mobile app / landing page. |

## Users (`users` + roles)

| Field | Partners · ADMIN (any user) | Partners · VENDOR (own) | Mobile (own) |
|---|---|---|---|
| `id` | R | R | R |
| `fullName` | RW | RW (change own, needs e-mail confirmation: link to the current address) | RW |
| `phoneNumber` | RW (a changed number is unverified) | R | R (change via OTP `PHONE_CHANGE` to the new number) |
| `email` | RW; an `ADMIN`'s e-mail (own, or changed by another `ADMIN`) needs `OWNER` approval; `OWNER` changes it directly | RW (change own, needs confirmation: link to the new address or SMS code) | RW (change own, needs confirmation: link to the new address or SMS code) |
| `phoneVerifiedAt` | R | - | - |
| `phoneVerified` (derived) | R | R | R |
| `status` (`PENDING`/`ACTIVE`/`BLOCKED`) | RW (not own; non-`ACTIVE` signs the user out) | - | - |
| `locale` | RW | RW | RW |
| `roles` | RW (grant / revoke; not own; `ADMIN` only by `OWNER`; `OWNER` never) | R | R |
| `lastLoginAt` | R | R | - |
| `createdAt` | R | R | R |
| `updatedAt` | R | - | - |
| `deletedAt` / soft delete | W (delete; not own, not `OWNER`) | - | W (delete own account) |
| `password` | W (set / reset; not own; signs the user out) | W (change own, needs current password; ends other sessions) | - |

Other users: ADMIN sees all users (list, search, paging). VENDOR sees no other users. Mobile sees no other users.

Confirmed changes wait in a pending list until confirmed (e-mail link 24 h, SMS code, `OWNER` approval 7 days). Asking for an e-mail or phone number that another account uses looks the same as any request, but nothing is sent, so it cannot be confirmed.

## Devices (`devices`)

| Field | Partners · ADMIN | Partners · VENDOR | Mobile (own) |
|---|---|---|---|
| `id`, `platform`, `appVersion`, `lastSeenAt`, `createdAt` | R | - | R |
| `pushToken` | - | - | RW |
| register / heartbeat / delete | - | - | W (deleting a device ends its sessions) |

## Sessions (`refresh_tokens`)

| Action | Partners · ADMIN | Partners · VENDOR | Mobile |
|---|---|---|---|
| list active sessions | any user | own | own |
| revoke a session | any user | own | own |
| token value | never returned after login/refresh | | |

An ended session's access token stops working at once.

## Audit log (`audit_logs`)

| Action | Partners · ADMIN | Partners · VENDOR | Mobile |
|---|---|---|---|
| search / read | R (all fields) | - | - |

## Landing (`szammam.pl`)

| Endpoint | What |
|---|---|
| sign-up / sign-in | SMS code; a new phone becomes an active `CUSTOMER` |
| own account (`/me`) | R, same fields as "Mobile (own)" |
| `/partners` | redirect to `partners.szammam.pl`; partners never sign in here |
| `/profile-changes/confirm` | the page e-mail confirmation links open |

## Decisions

- First panel account: an `OWNER` role sets it up. The first `OWNER` is created on startup from configuration, and the `OWNER` then creates `ADMIN`s.
- A vendor who is also a customer uses the mobile app with the same account. The mobile app is for customers and has no management fields; vendors use it to preview their own business.
- Vendor business data (`vendors`, `offers`, `menu_items`, …) is out of scope for this round. It goes in the next iteration, using the same matrix approach.
