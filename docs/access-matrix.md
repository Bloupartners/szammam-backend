# Access matrix (to be confirmed)

Who can **read (R)** and **write (W)** which field, per API surface and role. The backend implements and tests exactly this table: every cell becomes a test case.

**Edit the cells, then tell Claude it's ready.** The current values are a proposal.

Legend: `RW` read + write · `R` read only · `-` not visible (field absent from the JSON) · `own` = only the signed-in user's own record.

## API surfaces

| Surface | Domain | Base path | Who | Sign-in |
|---|---|---|---|---|
| Landing | `szammam.pl` | `/api/landing/v1` | anyone | signup/login (client account/app account), link to redirect to `partners.szammam.pl` |
| Partners web panel | `partners.szammam.pl` | `/api/partners/v1` | `ADMIN`, `VENDOR` | phone or e-mail + password → JWT access token, refresh token in httpOnly cookie |
| Mobile app (Android, iOS) | — | `/api/mobile/v1` | `CUSTOMER`, `COURIER` (any active user) | SMS OTP → JWT access token + rotating refresh token |

## Users (`users` + roles)

| Field | Partners · ADMIN (any user) | Partners · VENDOR (own) | Mobile (own) |
|---|---|---|---|
| `id` | R | R | R |
| `fullName` | RW | RW (change own, needs email confirmation) | RW |
| `phoneNumber` | RW | R | R (change via OTP `PHONE_CHANGE`) |
| `email` | RW (change own, needs owner confirmation) | RW(change own, needs email/OTP confirmation) | RW(change own, needs email/OTP confirmation) |
| `phoneVerifiedAt` | R | - | - |
| `phoneVerified` (derived) | R | R | R |
| `status` (`PENDING`/`ACTIVE`/`BLOCKED`) | RW | - | - |
| `locale` | RW | RW | RW |
| `roles` | RW (grant / revoke) | R | R |
| `lastLoginAt` | R | R | - |
| `createdAt` | R | R | R |
| `updatedAt` | R | - | - |
| `deletedAt` / soft delete | W (delete) | - | W (delete own account) |
| `password` | W (set / reset) | W (change own, needs current password) | - |

Other users: ADMIN sees all users (list, search, paging). VENDOR sees no other users. Mobile sees no other users.

## Devices (`devices`)

| Field | Partners · ADMIN | Partners · VENDOR | Mobile (own) |
|---|---|---|---|
| `id`, `platform`, `appVersion`, `lastSeenAt`, `createdAt` | R | - | R |
| `pushToken` | - | - | RW |
| register / heartbeat / delete | - | - | W |

## Sessions (`refresh_tokens`)

| Action | Partners · ADMIN | Partners · VENDOR | Mobile |
|---|---|---|---|
| list active sessions | any user | own | own |
| revoke a session | any user | own | own |
| token value | never returned after login/refresh | | |

## Audit log (`audit_logs`)

| Action | Partners · ADMIN | Partners · VENDOR | Mobile |
|---|---|---|---|
| search / read | R (all fields) | - | - |

## Landing (`szammam.pl`)

| Endpoint | Proposal |
|---|---|
| (none yet) | Landing has no API until you name what it needs (e.g. contact form, newsletter, public stats). Partners sign in on `partners.szammam.pl`. |

## Open points

- How does the first ADMIN get a password? Proposal: a one-off `bootstrap-admin` command that takes the phone number and reads the password from an environment variable. - There should be owner role that  will set it up
- Can a VENDOR who is also a CUSTOMER use the mobile app with the same account? Proposal: yes, the mobile app only checks that the user is `ACTIVE`. -Yes, mobile app is only for customers, there is no management fields in mobile app. Uses it to check a preview of his own business.
- Vendor business data (`vendors`, `offers`, `menu_items`, …) exists in the schema but is out of scope for this rewrite. It goes in the next iteration, using the same matrix approach.
