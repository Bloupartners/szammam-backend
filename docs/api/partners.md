# Partners panel API — `/api/partners/v1`

`partners.szammam.pl`, for vendors (`VENDOR`). Each vendor manages their own business; nobody here sees other users or vendors. Admins and the owner use the [admin panel](admin.md). Conventions, tokens, error codes and shared types: [README.md](README.md). Field-level rules: [../access-matrix.md](../access-matrix.md).

| Method | Path | Success | Purpose |
|---|---|---|---|
| POST | `/auth/login` | 200 | Phone or e-mail + password; sets the refresh cookie |
| POST | `/auth/refresh` | 200 | New access token; replaces the cookie (cookie + `X-Requested-With`) |
| POST | `/auth/logout` | 204 | End the session; clears the cookie (cookie + `X-Requested-With`) |
| GET / PATCH | `/users/me` | 200 / 202 | Own account |
| POST | `/users/me/password` | 204 | Change own password |
| GET | `/users/me/pending-changes` | 200 | Own changes waiting for confirmation |
| POST | `/users/me/email/confirm` | 200 | Confirm an own e-mail change with the SMS code |
| GET / DELETE | `/sessions`, `/sessions/{id}` | 200 / 204 | Own sessions |
| POST | `/profile-changes/confirm` | 200 | Confirm an e-mail link (no sign-in) |
| GET / PATCH | `/vendor` | 200 | Own business |
| POST | `/vendor/status` | 200 | Pause or resume own business |
| GET | `/food-types` | 200 | Food types to choose from (active ones) |

No or an invalid token gets `401 unauthorized`; a token from another surface (including the admin panel) too.

## Types

```ts
/** Own account: no status, phoneVerifiedAt or updatedAt (absent, not null). */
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
  emailConfirmation?: EmailConfirmation;   // default EMAIL_LINK
  locale?: string;
}

export interface ChangePasswordRequest { currentPassword: string; newPassword: string }

/** Own business: no account id, approver or updatedAt (absent, not null). */
export interface PartnerVendor {
  id: UUID;
  name: string;
  legalName: string | null;
  taxId: string | null;         // NIP, 10 digits
  description: string | null;
  logoUrl: string | null;
  contactPhone: string;
  contactEmail: string | null;
  status: VendorStatus;
  offersPickup: boolean;
  offersDelivery: boolean;
  acceptsCash: boolean;
  deliveryFee: number;          // PLN, 2 decimals
  minOrderAmount: number;       // PLN, 2 decimals
  deliveryRadiusKm: number | null;
  commissionRate: number;       // read-only: 12.5 = 12.5 %
  bankAccount: string | null;   // IBAN without spaces
  foodTypes: string[];          // food type codes, sorted
  approvedAt: IsoDateTime | null;
  createdAt: IsoDateTime;
}

/** Send only what changes; "" removes an optional text. No commissionRate (400 malformed_request). */
export interface UpdateVendorRequest {
  name?: string;
  contactPhone?: string;
  contactEmail?: string;
  description?: string;         // up to 2000 characters
  logoUrl?: string;             // http(s) URL
  offersPickup?: boolean;
  offersDelivery?: boolean;     // at least one of the two stays on
  acceptsCash?: boolean;
  deliveryFee?: number;         // ≥ 0
  minOrderAmount?: number;      // ≥ 0
  deliveryRadiusKm?: number;    // > 0, 1 decimal
  foodTypes?: string[];         // replaces the list; [] removes all
  legalName?: string;           // only while PENDING_REVIEW
  taxId?: string;               // only while PENDING_REVIEW
  bankAccount?: string;         // only while PENDING_REVIEW; spaces allowed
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
| `403 not_a_partner` | Correct password, but the account has no `VENDOR` role (e.g. only `CUSTOMER`, or an admin: they use the admin panel). |
| `403 user_blocked` / `user_not_active` | Correct password, account `BLOCKED` / `PENDING`. |
| `429 too_many_attempts` | 5 wrong passwords for this account in 15 minutes; locked until `Retry-After`, even with the right password. A successful sign-in resets the count. |

Refresh and logout: [README.md](README.md#authentication). Both need `credentials: 'include'` and `X-Requested-With`. Every refresh checks again that the account still has the `VENDOR` role. An account with both `ADMIN` and `VENDOR` signs in here as a vendor and has no admin rights here.

## Own account (`/users/me`)

`GET /users/me` → `VendorUser`. `PATCH /users/me` → `200`, or `202` when part of it waits for confirmation:

| Field | Rule |
|---|---|
| `fullName` | e-mail link to the **current** address (`409 email_required` if none) |
| `email` | e-mail link to the **new** address (default) or SMS code (`emailConfirmation: "SMS_OTP"`) |
| `phoneNumber` | `403 field_read_only` (an admin changes it) |
| `locale` | at once |

- SMS confirmation: `POST /users/me/email/confirm` `{ "code" }` → `200` with the updated user. Without a waiting SMS change → `404 no_pending_change`.
- E-mail links open `https://partners.szammam.pl/confirm-change?token=...`. That page posts `POST /profile-changes/confirm` `{ "token" }`, needs no sign-in, and answers like the landing page ([landing.md](landing.md#confirm-an-e-mail-link)).
- `GET /users/me/pending-changes` → `PendingChange[]`.

**Own password**: `POST /users/me/password` `{ "currentPassword", "newPassword" }` → `204`. Every **other** session of the user ends; this one stays. Errors: `400 invalid_current_password`, `400 weak_password`.

**Sessions**: `GET /sessions`, `DELETE /sessions/{id}`, as on mobile ([mobile.md](mobile.md#sessions)).

## Own business (`/vendor`)

An admin creates the vendor ([admin.md](admin.md#vendors)); until then `GET /vendor` is `404 no_vendor`.

`GET /vendor` → `PartnerVendor`. `PATCH /vendor` → `200 PartnerVendor`; changes apply at once and are audited.

| Field | Rule |
|---|---|
| `name`, `description`, `logoUrl`, `contactPhone`, `contactEmail` | at once |
| `offersPickup`, `offersDelivery`, `acceptsCash`, `deliveryFee`, `minOrderAmount`, `deliveryRadiusKm`, `foodTypes` | at once |
| `legalName`, `taxId`, `bankAccount` | only while `PENDING_REVIEW`; after approval `403 field_read_only` (ask an admin) |
| `commissionRate` | read-only: not part of the request (`400 malformed_request`) |
| `status` | only through `POST /vendor/status` |

Errors: `400 fulfillment_required` (pickup and delivery both off), `400 unknown_food_type` (unknown or inactive code), `400 invalid_phone`, `409 tax_id_taken` (NIP of another vendor), `409 vendor_closed` (a `CLOSED` vendor is read-only).

**Pause and resume**: `POST /vendor/status` `{ "status": "PAUSED" }` or `{ "status": "ACTIVE" }` → `200 PartnerVendor`. Only `ACTIVE → PAUSED` and `PAUSED → ACTIVE`; anything else is `409 invalid_status_transition` (approval, suspension and closing are done by an admin).

| Status | Meaning |
|---|---|
| `PENDING_REVIEW` | new; waits for an admin to approve it |
| `ACTIVE` | open: customers see it (mobile, next round) |
| `PAUSED` | closed for now by the vendor |
| `SUSPENDED` | stopped by an admin; the vendor can sign in and read, but not resume |
| `CLOSED` | final; read-only |

**Food types**: `GET /food-types` → `FoodType[]` (active entries, by `sortOrder`, then `code`). Send their `code`s in `foodTypes`.
