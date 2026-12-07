# Mobile API — `/api/mobile/v1`

Android and iOS app. Conventions, tokens, error codes and shared types: [README.md](README.md).

Any **active** user can use the app with the same account, whatever their roles: a vendor previews their own business here. The app never sees management fields (status, other users, audit) and never sees other users.

| Method | Path | Auth | Success | Purpose |
|---|---|---|---|---|
| POST | `/auth/otp/request` | – | 202 | Send a sign-in code by SMS |
| POST | `/auth/otp/verify` | – | 200 | Sign in, or sign up a new phone |
| POST | `/auth/refresh` | – | 200 | New token pair (rotation) |
| POST | `/auth/logout` | – | 204 | End this session |
| GET | `/me` | Bearer | 200 | Own account |
| PATCH | `/me` | Bearer | 200 / 202 | Change name, locale, e-mail |
| DELETE | `/me` | Bearer | 204 | Delete own account |
| GET | `/me/pending-changes` | Bearer | 200 | Changes waiting for confirmation |
| POST | `/me/email/confirm` | Bearer | 200 | Confirm an e-mail change with the SMS code |
| POST | `/me/phone` | Bearer | 202 | Send a code to a new phone number |
| POST | `/me/phone/verify` | Bearer | 200 | Switch to the new number |
| GET / POST | `/devices` | Bearer | 200 / 201 | Own devices; register this install |
| PATCH / DELETE | `/devices/{id}` | Bearer | 200 / 204 | Heartbeat and push-token update; remove |
| GET | `/sessions` | Bearer | 200 | Own active sessions (all surfaces) |
| DELETE | `/sessions/{id}` | Bearer | 204 | End one session (e.g. "sign out the other phone") |
| GET | `/vendors` | – | 200 | Active vendors (search, food type, pages) |
| GET | `/vendors/{id}` | – | 200 | One vendor with its locations and weekly schedule |
| GET | `/vendors/{id}/menu` | – | 200 | The vendor's menu |
| GET | `/vendors/{id}/offers` | – | 200 | The vendor's live and announced offers |

## Types

```ts
export interface MobileTokenResponse {
  accessToken: string;
  tokenType: 'Bearer';
  expiresIn: number;            // seconds (900)
  refreshToken: string;         // store in Keychain / Keystore; replaced on every refresh
  newUser: boolean;             // true when this sign-in created the account
}

export interface RefreshRequest { refreshToken: string }

export interface UpdateMeRequest {
  fullName?: string;            // changes at once
  locale?: string;              // changes at once; "pl", "en", "en-GB"
  email?: string;               // waits for confirmation (202)
  emailConfirmation?: EmailConfirmation;   // default EMAIL_LINK
}

export interface Device {
  id: UUID;
  platform: DevicePlatform;
  pushToken: string | null;
  appVersion: string | null;
  lastSeenAt: IsoDateTime | null;
  createdAt: IsoDateTime;
}

export interface RegisterDeviceRequest {
  platform: DevicePlatform;     // required
  pushToken?: string;           // FCM / APNs token, max 255
  appVersion?: string;          // max 20
}

export interface UpdateDeviceRequest { pushToken?: string; appVersion?: string }
```

`GET /me` returns `CustomerUser` (see [README.md](README.md#shared-typescript-types)). `status`, `lastLoginAt`, `updatedAt` and `phoneVerifiedAt` are not part of it.

## Sign-in and sign-up

1. `POST /auth/otp/request` `{ "phoneNumber": "+48500000101" }` → `202 { "expiresAt": ... }`. The answer is the same whether or not the number has an account.
2. The user types the SMS code → `POST /auth/otp/verify` `{ "phoneNumber", "code", "fullName"? }`.
   - Existing account: signed in. A `PENDING` account becomes `ACTIVE` with a verified phone.
   - New phone without `fullName`: `400 full_name_required`. Ask for the name and send **the same code** again with it: the account is created as an active `CUSTOMER` (`newUser: true`).
   - Blocked account: `403 user_blocked`.
3. Store both tokens. Register the device (below) so the session is tied to this install.

Limits: see [SMS codes](README.md#sms-codes) (`otp_cooldown`, `otp_limit`, `otp_attempts_exceeded`, all with `Retry-After`).

## Keeping the session

- Call `POST /auth/refresh` `{ "refreshToken" }` shortly before `expiresIn` runs out, or on a `401`. Store **both** new tokens; the old refresh token stops working.
- Never run two refreshes at once. A replaced token used again later counts as stolen and signs the user out everywhere.
- `POST /auth/logout` `{ "refreshToken" }` ends this session and its access token. Unknown tokens are ignored (`204`).

## Catalog

Open without signing in (a token, if sent, changes nothing). Only `ACTIVE` vendors exist here: any other vendor, and its menu and offers, is `404 not_found`. Never shown: commission, bank account, NIP, legal name, contact data, status, audit fields.

- `GET /vendors?q=&foodType=&page=&size=` → `Page<CustomerVendor>`, by name. `q`: part of the name; `foodType`: a food type code. `sort` is ignored.
- `GET /vendors/{id}` → `{ vendor, locations, schedule }`: active locations by name; weekly entries (`weekday` 1 = Monday, Warsaw `HH:mm`) at active locations, not yet past `validTo`.
- `GET /vendors/{id}/menu` → `{ categories, items }`: active categories in menu order; available items by name, with `categoryId` (`null` = no category), gross `price` and `currency`, `foodType`, `allergens` (codes, label order). Items in an inactive category are hidden.
- `GET /vendors/{id}/offers` → `CustomerOffer[]`, newest start first: published offers not yet ended or sold out, for items on the menu. `startsAt` in the future = announced, not yet on sale; `regularPrice` vs `offerPrice`; `quantityLeft` (`null` = no limit).

Ordering (cart, checkout) is the next round.

## Own account

**Change name or locale**: `PATCH /me` `{ "fullName": "Ola", "locale": "en" }` → `200` with the updated user.

**Change e-mail**: `PATCH /me` `{ "email": "new@example.com", "emailConfirmation": "EMAIL_LINK" | "SMS_OTP" }` → `202`, e-mail unchanged until confirmed.
- `EMAIL_LINK` (default): a link goes to the **new** address and opens `https://szammam.pl/confirm-change?token=...`. That landing page confirms it ([landing.md](landing.md#confirm-an-e-mail-link)).
- `SMS_OTP`: a code goes to the user's phone; send it to `POST /me/email/confirm` `{ "code" }` → `200` with the updated user, or `409 email_taken` if the address was taken meanwhile.
- The same address (in any letter case) → `200`, nothing to confirm. Empty → `400 email_required`.
- `GET /me/pending-changes` → `PendingChange[]`.

**Change phone number**:
1. `POST /me/phone` `{ "phoneNumber": "<new number>" }` → `202 { "expiresAt" }`; the code goes to the **new** number.
2. `POST /me/phone/verify` `{ "phoneNumber": "<new number>", "code" }` → `200` with the updated user. `409 phone_taken` if the number was registered meanwhile.

**Delete account**: `DELETE /me` → `204`. Every session ends at once; the phone number and e-mail become free for a new sign-up.

Not writable here (`400 malformed_request`): `phoneNumber` (use `/me/phone`), `status`, `roles`, `password`, `id`, timestamps.

## Devices

- `POST /devices` → `201 Device`. Registers this install and **ties the current session to it**. A push token already known (e.g. reinstall, or another account on the same phone) moves that device to this user.
- `PATCH /devices/{id}` → `200 Device`. Every call also updates `lastSeenAt` (heartbeat); an empty body `{}` is a pure heartbeat. A push token already held by another device is answered like a success but not stored (no oracle).
- `DELETE /devices/{id}` → `204`. **Also ends the sessions tied to it**: deleting the device you are using signs this install out.
- Another user's device is reported as `404`.

## Sessions

- `GET /sessions` → `Session[]`, newest first, all surfaces (mobile, panel, landing). `current: true` marks this one.
- `DELETE /sessions/{id}` → `204`: that session and its access token end at once. Another user's session → `404`.
