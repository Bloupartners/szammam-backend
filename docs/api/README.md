# Szammam API — Frontend Guide

Four API surfaces, one file each. Who may read or write which field is defined in [../access-matrix.md](../access-matrix.md); every cell is covered by a test.

| File | Surface | Base path | Client | Sign-in |
|---|---|---|---|---|
| [mobile.md](mobile.md) | Mobile app (Android, iOS) | `/api/mobile/v1` | any active user | SMS code → access token + refresh token in the body |
| [partners.md](partners.md) | Partners panel, `partners.szammam.pl` | `/api/partners/v1` | `VENDOR` (own business) | phone or e-mail + password → access token, refresh token in a cookie |
| [admin.md](admin.md) | Admin panel, `admin.szammam.pl` | `/api/admin/v1` | `ADMIN`, `OWNER` | phone or e-mail + password → access token, refresh token in a cookie |
| [landing.md](landing.md) | Landing page, `szammam.pl` | `/api/landing/v1` | customers | SMS code → access token, refresh token in a cookie |

A token issued by one surface is rejected by the other three (`401`). The same account works on every surface it is allowed on: a vendor signs in to the partners panel with a password and to the mobile app with an SMS code; an account with `ADMIN` and `VENDOR` signs in to each panel separately and has admin rights only in the admin panel.

## Conventions

| Topic | Rule |
|---|---|
| Base URL (local) | `http://localhost:8080` |
| Format | JSON in and out. Send `Content-Type: application/json` with every body. |
| Unknown fields | **Rejected**: a body with a field the endpoint does not accept returns `400 malformed_request`. A field your role may not write is not silently ignored. |
| IDs | UUID strings (UUIDv7) for users, vendors, locations, vehicles, schedule entries, devices, sessions and pending changes. Roles and food types use small integers; audit logs use integers. |
| Timestamps | ISO-8601 in UTC, e.g. `"2026-11-20T09:50:22.418734Z"`. Dates are `"2026-12-01"`; times of day (schedules) are local Warsaw time, `"11:00"`. |
| Nulls | Optional fields you may read are included with `null`. Fields your role may **not** read are **absent** from the JSON. |
| Enums | Upper case: `ACTIVE`, `ANDROID`, `EMAIL_LINK`. (Audit `oldValues` / `newValues` snapshots store database values, e.g. `"active"`.) |
| Phone numbers | E.164: `+48500000101`. Spaces, dashes, dots and brackets are removed before checking, so `+48 500 000 101` works. |
| Partial updates | `PATCH`: send only the fields you change; missing or `null` = unchanged. |
| Money | JSON numbers in PLN with 2 decimals (`7.00` may arrive as `7.0`); percentages likewise (`12.5` = 12.5 %). |
| `202 Accepted` | Returned by a `PATCH` when part of it waits for confirmation (e-mail link, SMS code or OWNER approval). The body shows the user **as it is now**. |

## Authentication

**Access token**: a JWT, valid for **15 minutes** (`expiresIn: 900`). Send it on every call: `Authorization: Bearer <accessToken>`. Treat it as opaque; do not read roles from it.

The token stops working **at once**, not only when it expires, if:
- its session ends (logout, a refresh that replaced it, the session or its device deleted, a password change that ended other sessions);
- the user is blocked, deleted or set back to `PENDING`.

**Refresh token**: exchange it for a new pair before the access token expires. Every refresh **replaces** it (rotation): store the new one and drop the old one.

| | Mobile | Partners panel, admin panel and landing page |
|---|---|---|
| Where the refresh token lives | response body; keep it in secure storage (Keychain / Keystore) | `szammam_refresh` cookie: httpOnly, Secure, SameSite=Strict, sent only to `<base>/auth`. JavaScript never sees it. |
| Lifetime | 30 days | 7 days |
| How to refresh | `POST /auth/refresh` with `{"refreshToken": "..."}` | `POST /auth/refresh` with `credentials: 'include'` and the `X-Requested-With` header |

**Panels and landing: always send `X-Requested-With`** (any value, e.g. `XMLHttpRequest`) on `/auth/refresh` and `/auth/logout`. Without it they return `403 csrf_header_required`. It proves the call comes from your app and not from a form or another `*.szammam.pl` page.

```ts
// Partners panel / admin panel / landing page
const res = await fetch(`${base}/auth/refresh`, {
  method: 'POST',
  credentials: 'include',                       // sends the httpOnly cookie
  headers: { 'X-Requested-With': 'XMLHttpRequest' },
});
```

**Refresh rules**:
- Run **one** refresh at a time per client. A refresh token used again within 10 seconds of being replaced (e.g. a second tab) gets `401` but nothing else happens.
- Used again later, it counts as **stolen**: every session of the user ends and they must sign in again.
- On `401` from any call: refresh once. If that also fails, send the user to sign-in.

**CORS**: only the configured origins may call the browser surfaces with credentials, each only its own API: `https://partners.szammam.pl` (partners panel), `https://admin.szammam.pl` (admin panel), `https://szammam.pl` and `https://www.szammam.pl` (landing). With the `dev` profile, `http://localhost:5173` (partners), `http://localhost:5175` (admin) and `http://localhost:5174` (landing) are allowed too. The mobile API sends no CORS headers.

## SMS codes

- 6 digits, valid for 5 minutes, at most **5 guesses** per code (then `429 otp_attempts_exceeded`: ask for a new code).
- A new code for the same number and purpose: at most one per **60 seconds** (`429 otp_cooldown`), **5 per hour** and **10 per day** (`429 otp_limit`).
- All `429` responses carry `Retry-After` (seconds): show a countdown.
- Codes are never returned by the API. In local development (`dev` profile) they are written to the backend log: `[DEV] OTP for +48... (LOGIN): 123456`.

## Paging

| Param | Default | Notes |
|---|---|---|
| `page` | `0` | zero-based |
| `size` | per endpoint | at most `100` |
| `sort` | per endpoint | `field,asc` or `field,desc`; an unknown field returns `400 invalid_sort` |

```json
{ "content": [ ... ], "page": 0, "size": 20, "totalElements": 42, "totalPages": 3 }
```

## Errors

RFC 9457 problem JSON (`Content-Type: application/problem+json`). Switch on `code`, never on `detail` text.

```json
{
  "title": "Conflict",
  "status": 409,
  "detail": "Phone number is already registered",
  "instance": "/api/partners/v1/users",
  "code": "phone_taken"
}
```

Validation errors add a field → message map:

```json
{ "status": 400, "title": "Bad Request", "detail": "Validation failed", "code": "validation_failed",
  "errors": { "fullName": "must not be blank", "locale": "must look like pl or en-GB" } }
```

### All error codes

| `code` | Status | When |
|---|---|---|
| `validation_failed` | 400 | a field breaks a rule; see `errors` |
| `malformed_request` | 400 | unreadable JSON, wrong type, unknown enum value, or a field the endpoint does not accept |
| `invalid_phone` | 400 | not an E.164 phone number |
| `invalid_sort` | 400 | `sort` names an unknown field |
| `otp_invalid` | 400 | wrong, expired or already used SMS code (a courier code also only works for the vendor who asked for it) |
| `full_name_required` | 400 | SMS sign-in, or adding a courier, for a new phone without `fullName`; the same code still works with the name |
| `weak_password` | 400 | password shorter than 10 characters or longer than 72 bytes |
| `invalid_current_password` | 400 | own password change with a wrong current password |
| `unknown_role` | 400 | role code that does not exist |
| `email_required` | 400 / 409 | `400`: own e-mail cannot be removed. `409`: a vendor's name change is confirmed by e-mail, so an e-mail is needed first |
| `invalid_confirmation` | 400 | `emailConfirmation` other than `EMAIL_LINK` or `SMS_OTP` |
| `invalid_confirmation_token` | 400 | e-mail link invalid, expired (24 h), already used or replaced by a newer request |
| `account_required` | 400 | vendor or courier create (admin) without, or with both, `userId` and the new account |
| `fulfillment_required` | 400 | a vendor with neither pickup nor delivery |
| `unknown_food_type` | 400 | food type code that does not exist or is inactive |
| `coordinates_incomplete` | 400 | a location with latitude but no longitude, or the other way round |
| `invalid_time_range` | 400 | schedule entry whose `endTime` is not after `startTime` |
| `invalid_date_range` | 400 | schedule entry whose `validTo` is before `validFrom` |
| `location_inactive` / `vehicle_inactive` | 400 | an inactive location or vehicle chosen for a schedule entry |
| `unknown_allergen` | 400 | allergen code that is not one of the 14 EU allergens |
| `invalid_period` | 400 | offer whose `endsAt` is not after `startsAt`, or an active offer's end moved into the past |
| `reason_required` | 400 | rejecting or cancelling an order without a `reason` |
| `invalid_pickup_code` | 400 | wrong, expired or already used pickup code |
| `invalid_range` | 400 | analytics period with `to` before `from` or longer than 366 days, or a `limit` outside 1–50 |
| `unauthorized` | 401 | missing, invalid or expired access token, ended session, or user no longer active |
| `invalid_credentials` | 401 | panel login: wrong login or password (never says which) |
| `invalid_refresh_token` | 401 | refresh token missing, invalid, expired, ended or reused |
| `forbidden` | 403 | your role may not use this endpoint |
| `field_read_only` | 403 | your role may not change this field (e.g. a vendor's phone, or their NIP after approval) |
| `not_a_partner` | 403 | partners panel login of an account without `VENDOR` (admins use the admin panel) |
| `not_an_admin` | 403 | admin panel login of an account without `ADMIN` or `OWNER` |
| `user_blocked` | 403 | sign-in of a blocked account |
| `user_not_active` | 403 | panel login of a `PENDING` account |
| `owner_required` | 403 | only the OWNER may do this (ADMIN role, admin e-mail removal) |
| `owner_protected` | 403 | the OWNER account can only be changed by the OWNER, and deleted by nobody |
| `role_not_grantable` | 403 | `OWNER` is never granted or revoked through the API |
| `cannot_change_own_account` | 403 | own status, roles or password through the admin endpoints, or deleting yourself |
| `csrf_header_required` | 403 | panel / landing `/auth/refresh` or `/auth/logout` without `X-Requested-With` |
| `not_found` | 404 | unknown id, or a device / session that is not yours |
| `no_pending_change` | 404 | SMS confirmation without an e-mail change waiting for an SMS code |
| `no_vendor` | 404 | partners panel: the account has no vendor yet (an admin creates it) |
| `phone_taken` | 409 | phone already used by another account (admin create / update, phone change at confirmation) |
| `email_taken` | 409 | e-mail already used (admin create / update, own change at confirmation) |
| `push_token_taken` | 409 | device update with a push token of another device |
| `vendor_exists` | 409 | the account already runs a live vendor |
| `vendor_closed` | 409 | a vendor changing their `CLOSED` business |
| `vendor_not_closed` | 409 | deleting a vendor that is not `CLOSED` |
| `invalid_status_transition` | 409 | vendor status change the workflow does not allow |
| `tax_id_taken` | 409 | NIP already used by another live vendor |
| `code_taken` | 409 | food type code already exists |
| `location_in_use` | 409 | deleting a location a schedule entry, stock or order uses (deactivate it instead) |
| `vehicle_in_use` | 409 | deleting a vehicle a schedule entry, courier or delivery uses (deactivate it instead) |
| `schedule_overlap` | 409 | the vehicle is already scheduled elsewhere at an overlapping time |
| `courier_exists` | 409 | the account is already a courier (vendors learn this only after a correct code) |
| `account_not_active` | 409 | admin: only an `ACTIVE` account can become a courier |
| `category_in_use` | 409 | deleting a menu category with live items in it |
| `stock_below_committed` | 409 | a stock total below what orders already hold |
| `stock_in_use` | 409 | deleting stock that orders hold some of |
| `offer_locked` | 409 | changing item, price or start of a published offer, or deleting one (cancel it instead) |
| `offer_closed` | 409 | changing a sold-out, expired or cancelled offer |
| `limit_below_sold` | 409 | an offer limit below what is already sold |
| `courier_required` | 409 | a delivery order sent out without an assigned courier |
| `courier_inactive` | 409 | assigning an `INACTIVE` courier |
| `not_a_delivery` / `not_a_pickup` | 409 | a courier for a pickup order, or a pickup code for a delivery order |
| `data_conflict` | 409 | two requests raced on a unique value; retry or show a generic error |
| `otp_cooldown` | 429 | new code requested within 60 s; `Retry-After` |
| `otp_limit` | 429 | 5 codes per hour or 10 per day for this number; `Retry-After` |
| `otp_attempts_exceeded` | 429 | 5 wrong guesses for this code; request a new one |
| `too_many_attempts` | 429 | panel login (either panel) locked after 5 wrong passwords in 15 minutes, or an order after 5 wrong pickup codes; `Retry-After` |

## Shared TypeScript types

```ts
export type UUID = string;
export type IsoDateTime = string;
export type IsoDate = string;                // "2026-12-01"
export type Role = 'ADMIN' | 'VENDOR' | 'COURIER' | 'CUSTOMER' | 'OWNER';
export type UserStatus = 'PENDING' | 'ACTIVE' | 'BLOCKED';
export type DevicePlatform = 'ANDROID' | 'IOS' | 'WEB';
export type ClientType = 'PARTNERS' | 'MOBILE' | 'LANDING' | 'ADMIN';
export type VendorStatus = 'PENDING_REVIEW' | 'ACTIVE' | 'PAUSED' | 'SUSPENDED' | 'CLOSED';
export type EmailConfirmation = 'EMAIL_LINK' | 'SMS_OTP';

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface ApiProblem {
  type?: string;
  title: string;
  status: number;
  detail?: string;
  instance?: string;
  code?: string;
  errors?: Record<string, string>;
}

/** Mobile and landing: the signed-in user's own record. */
export interface CustomerUser {
  id: UUID;
  fullName: string;
  phoneNumber: string;
  email: string | null;
  phoneVerified: boolean;
  locale: string;               // "pl", "en", "en-GB"
  roles: Role[];                // in role order: ADMIN, VENDOR, COURIER, CUSTOMER, OWNER
  createdAt: IsoDateTime;
}

/** Sign-in by SMS (mobile, landing) and partners login. */
export interface OtpRequest { phoneNumber: string }
export interface OtpSentResponse { expiresAt: IsoDateTime }
export interface OtpVerifyRequest {
  phoneNumber: string;
  code: string;                 // 4-8 digits
  fullName?: string;            // needed only when the phone has no account yet (sign-up)
}

/** An entry of the food type dictionary (active ones; admins also see AdminFoodType). */
export interface FoodType {
  id: number;
  code: string;                 // what vendors and menus refer to
  nameEn: string;
  namePl: string;
  iconKey: string | null;
  sortOrder: number;
}

/** One active session; the token itself is never returned. */
export interface Session {
  id: UUID;
  clientType: ClientType;
  deviceId: UUID | null;
  createdAt: IsoDateTime;
  expiresAt: IsoDateTime;
  current: boolean;             // the session of this request
}

/** A change of an own field waiting for confirmation. */
export interface PendingChange {
  id: UUID;
  userId: UUID;
  field: 'FULL_NAME' | 'EMAIL';
  newValue: string;
  confirmation: 'EMAIL_LINK' | 'SMS_OTP' | 'OWNER_APPROVAL';
  status: 'PENDING' | 'CONFIRMED' | 'REJECTED' | 'SUPERSEDED';
  expiresAt: IsoDateTime;
  createdAt: IsoDateTime;
}
```

## Confirming own name and e-mail changes

Some own changes wait for confirmation (rules in [../access-matrix.md](../access-matrix.md)). The `PATCH` answers `202` and the change appears in `GET .../pending-changes` until it is confirmed, rejected or expires.

| Confirmation | Sent to | How it is confirmed | Expires |
|---|---|---|---|
| `EMAIL_LINK` | new address (e-mail change) or current address (vendor name change) | the link opens `https://partners.szammam.pl/confirm-change?token=...` (panel users) or `https://szammam.pl/confirm-change?token=...` (customers); that page posts the token to `POST /profile-changes/confirm` | 24 h |
| `SMS_OTP` | the user's phone | `POST .../email/confirm` with the code | 24 h (the code itself: 5 min) |
| `OWNER_APPROVAL` | nobody | the OWNER approves or rejects in the admin panel | 7 days |

A new request for the same field replaces the open one, whose link stops working. Asking for an address that another account uses looks the same as any other request, but no link is sent, so it can never be confirmed. This keeps registered addresses private.
