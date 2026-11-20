# Admin panel API — `/api/admin/v1`

`admin.szammam.pl`, for `ADMIN` and `OWNER`: every user and vendor, roles, the food type dictionary, the audit log and approvals. Conventions, tokens, error codes and shared types: [README.md](README.md). Field-level rules: [../access-matrix.md](../access-matrix.md).

**Roles**:
- **ADMIN**: every user (roles except `ADMIN` and `OWNER`), every vendor, food types, devices, sessions, audit log.
- **OWNER**: everything an ADMIN can, plus granting and revoking `ADMIN`, and approving ADMIN e-mail changes.

The first OWNER is created on backend startup from configuration, never through the API. Vendors use the [partners panel](partners.md); a `VENDOR`-only account gets `403 not_an_admin` here.

| Method | Path | Who | Success | Purpose |
|---|---|---|---|---|
| POST | `/auth/login` | – | 200 | Phone or e-mail + password; sets the refresh cookie |
| POST | `/auth/refresh` | cookie + `X-Requested-With` | 200 | New access token; replaces the cookie |
| POST | `/auth/logout` | cookie + `X-Requested-With` | 204 | End the session; clears the cookie |
| GET / PATCH | `/users/me` | all | 200 / 202 | Own account |
| POST | `/users/me/password` | all | 204 | Change own password |
| GET | `/users/me/pending-changes` | all | 200 | Own changes waiting for approval |
| GET / DELETE | `/sessions`, `/sessions/{id}` | all | 200 / 204 | Own sessions |
| GET / POST | `/users` | all | 200 / 201 | Search users; create a user |
| GET / PATCH / DELETE | `/users/{id}` | all | 200 / 200·202 / 204 | Read, change, delete (soft) |
| PUT | `/users/{id}/password` | all | 204 | Set or reset a password |
| POST | `/users/{id}/roles` | all | 200 | Grant a role |
| DELETE | `/users/{id}/roles/{role}` | all | 200 | Revoke a role |
| GET | `/users/{id}/devices` | all | 200 | Devices of a user (no push tokens) |
| GET / DELETE | `/users/{id}/sessions`, `/users/{id}/sessions/{sessionId}` | all | 200 / 204 | Sessions of a user |
| GET / POST | `/vendors` | all | 200 / 201 | Search vendors; create a vendor |
| GET / PATCH / DELETE | `/vendors/{id}` | all | 200 / 200 / 204 | Read, change, delete a closed vendor (soft) |
| POST | `/vendors/{id}/status` | all | 200 | Approve, pause, suspend, reinstate, close |
| GET / POST | `/food-types` | all | 200 / 201 | Food type dictionary (inactive included); create |
| PATCH | `/food-types/{id}` | all | 200 | Change or deactivate a food type |
| GET / POST / … | `/vendors/{id}/locations`, `/vendors/{id}/vehicles`, `/vendors/{id}/schedules` | all | 200 / 201 / 204 | A vendor's locations, vehicles and weekly schedule |
| GET / POST | `/vendors/{id}/couriers` | all | 200 / 201 | A vendor's couriers; add one (no code needed) |
| GET | `/couriers` | all | 200 | Search every courier |
| GET / PATCH / DELETE | `/couriers/{id}` | all | 200 / 200 / 204 | Read, change, remove a courier |
| GET | `/allergens` | all | 200 | The 14 EU allergens |
| GET / POST / PUT / … | `/vendors/{id}/menu/...`, `/vendors/{id}/stock`, `/vendors/{id}/offers` | all | 200 / 201 / 204 | A vendor's menu, daily stock and offers |
| GET | `/orders`, `/orders/{id}` | all | 200 | Every order; one order |
| POST | `/orders/{id}/status` | all | 200 | Move an order along |
| PUT | `/orders/{id}/courier` | all | 200 | Assign a courier to a delivery |
| GET | `/analytics/summary`, `/analytics/sales`, `/analytics/top-items`, `/analytics/top-vendors` | all | 200 | Platform (or one vendor's) figures |
| GET | `/payouts` | all | 200 | Every payout (read-only) |
| GET | `/roles` | all | 200 | Role dictionary |
| GET | `/audit-logs` | all | 200 | Audit trail |
| GET | `/profile-changes/approvals` | OWNER | 200 | ADMIN e-mail changes waiting for approval |
| POST | `/profile-changes/approvals/{id}/approve`, `.../reject` | OWNER | 200 | Decide one |

An ADMIN on an OWNER-only endpoint gets `403 forbidden`. No or an invalid token gets `401 unauthorized`; a token from another surface (including the partners panel) too.

## Types

```ts
/** Every field, for any user (and for themselves). */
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

export interface UpdateMeRequest { fullName?: string; email?: string; phoneNumber?: string; locale?: string }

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

/** Every field of a vendor. */
export interface AdminVendor {
  id: UUID;
  userId: UUID;                 // the account that runs the vendor
  name: string;
  legalName: string | null;
  taxId: string | null;         // NIP, 10 digits, unique among live vendors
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
  commissionRate: number;       // 12.5 = 12.5 %
  bankAccount: string | null;   // IBAN without spaces
  foodTypes: string[];          // food type codes, sorted
  approvedBy: UUID | null;
  approvedAt: IsoDateTime | null;
  createdAt: IsoDateTime;
  updatedAt: IsoDateTime;
}

/** Exactly one of userId (an existing user) and owner (a new account). */
export interface CreateVendorRequest {
  userId?: UUID;
  owner?: { fullName: string; phoneNumber: string; email?: string; password?: string; locale?: string };
  name: string;
  contactPhone: string;
  commissionRate: number;       // 0-100, 2 decimals
  legalName?: string;
  taxId?: string;
  description?: string;
  logoUrl?: string;
  contactEmail?: string;
  offersPickup?: boolean;       // default true
  offersDelivery?: boolean;     // default false
  acceptsCash?: boolean;        // default false
  deliveryFee?: number;         // default 0
  minOrderAmount?: number;      // default 0
  deliveryRadiusKm?: number;
  bankAccount?: string;         // spaces allowed
  foodTypes?: string[];
}

/** Every profile field of CreateVendorRequest except userId / owner, all optional; "" removes an optional text. */
export type UpdateVendorRequest = Partial<Omit<CreateVendorRequest, 'userId' | 'owner'>>;

export interface AdminFoodType {
  id: number;
  code: string;                 // fixed: lowercase letters, digits, _
  nameEn: string;
  namePl: string;
  iconKey: string | null;
  sortOrder: number;
  active: boolean;
}

export interface RoleEntry { id: number; code: Role; name: string }

export interface AuditLog {
  id: number;
  actorUserId: UUID | null;     // null = system (e.g. owner bootstrap, failed login)
  action: string;               // create, update, delete, grant_role, revoke_role, set_password, change_password,
                                // change_phone, change_status, login, login_failed, sign_up, request_change,
                                // confirm_change, reject_change, bootstrap_owner
  entityType: string;           // "users", "profile_changes", "vendors", "food_types", "vendor_locations",
                                // "vehicles", "vendor_schedules", "couriers", "menu_categories", "menu_items",
                                // "stock_levels", "offers", "orders" (courier assignment, failed pickup codes;
                                // order status changes are in the order's own history)
  entityId: string;
  oldValues: Record<string, unknown> | null;
  newValues: Record<string, unknown> | null;
  ipAddress: string | null;
  userAgent: string | null;
  createdAt: IsoDateTime;
}
```

## Sign-in

As in the partners panel ([partners.md](partners.md#sign-in)), on `/api/admin/v1/auth/login`. The cookie has the path `/api/admin/v1/auth`, so the two panels' sessions never mix: one browser can be signed in to both.

| Answer | Meaning |
|---|---|
| `200` | Signed in. Cookie `szammam_refresh` set (7 days, path `/api/admin/v1/auth`). |
| `401 invalid_credentials` | Wrong login or password. The answer never says which. |
| `403 not_an_admin` | Correct password, but the account has no `ADMIN` or `OWNER` role. |
| `403 user_blocked` / `user_not_active` | Correct password, account `BLOCKED` / `PENDING`. |
| `429 too_many_attempts` | 5 wrong passwords for this account in 15 minutes (counted over both panels). |

Every refresh checks again that the account still has `ADMIN` or `OWNER`.

## Own account (`/users/me`)

`GET /users/me` → `AdminUser`. `PATCH /users/me` → `200`, or `202` when the e-mail change waits for the OWNER:

| Field | OWNER | ADMIN |
|---|---|---|
| `fullName`, `locale` | at once | at once |
| `phoneNumber` | at once (unverified) | at once (unverified) |
| `email` | at once | OWNER approval (`202`); `409 email_taken` at once if taken |

**Own password**: `POST /users/me/password`, as in the partners panel. **Sessions**: `GET /sessions`, `DELETE /sessions/{id}`.

## Users

**Search**: `GET /users?q=&status=&role=&page=0&size=20&sort=createdAt,desc` → `PageResponse<AdminUser>`.
- `q`: part of the name, e-mail or phone, any letter case.
- `status`: `PENDING` / `ACTIVE` / `BLOCKED`.
- `role`: a role code.

**Create**: `POST /users` → `201 AdminUser` with a `Location` header. The account is `ACTIVE` unless `status` says otherwise; with a `password` and the `VENDOR` role it can sign in to the partners panel at once. Errors: `409 phone_taken`, `409 email_taken`, `400 invalid_phone`, `400 weak_password`, `400 unknown_role`, `403 owner_required` (`ADMIN` role), `403 role_not_grantable` (`OWNER` role). To set up a business, prefer `POST /vendors` with `owner`: it creates the account and the vendor together.

**Change**: `PATCH /users/{id}` → `200 AdminUser`.
- A new phone number is unverified (`phoneVerified: false`) until the user verifies it.
- Status `BLOCKED` or `PENDING` signs the user out everywhere at once.
- Another **ADMIN**'s e-mail, changed by an ADMIN, waits for OWNER approval (`202`). The other fields in the same request apply at once, and removing that e-mail is `403 owner_required`. The OWNER changes it directly.
- On your **own** id the own-account rules above apply, and `status` is `403 cannot_change_own_account`.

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

## Vendors

**Search**: `GET /vendors?q=&status=&foodType=&page=0&size=20&sort=createdAt,desc` → `PageResponse<AdminVendor>`.
- `q`: part of the name, legal name, NIP, contact phone or e-mail.
- `status`: a `VendorStatus`; `foodType`: a food type code.

**Create**: `POST /vendors` → `201 AdminVendor` with a `Location` header, status `PENDING_REVIEW`.
- `owner` creates a new `ACTIVE` account with the `VENDOR` role (give it a `password` so the vendor can sign in); `userId` uses an existing user, who gets the `VENDOR` role.
- Errors: `400 account_required` (neither or both of `userId` / `owner`), `400 validation_failed` (see `errors`), `400 fulfillment_required`, `400 unknown_food_type`, `400 invalid_phone`, `404` (unknown `userId`), `409 vendor_exists` (the user already runs a live vendor), `409 tax_id_taken`, `409 phone_taken` / `email_taken` (new account).

**Change**: `PATCH /vendors/{id}` → `200 AdminVendor`. Any profile field in any status, including `commissionRate`, `legalName`, `taxId` and `bankAccount`; `""` removes an optional text; `foodTypes` replaces the list. Same errors as create; `status` is not part of it (`400 malformed_request`).

**Status**: `POST /vendors/{id}/status` `{ "status": "ACTIVE" }` → `200 AdminVendor`. Every change is audited (`change_status`).

| From | To |
|---|---|
| `PENDING_REVIEW` | `ACTIVE` (approve: sets `approvedBy`, `approvedAt`), `CLOSED` |
| `ACTIVE` | `PAUSED`, `SUSPENDED`, `CLOSED` |
| `PAUSED` | `ACTIVE`, `SUSPENDED`, `CLOSED` |
| `SUSPENDED` | `ACTIVE` (reinstate), `CLOSED` |
| `CLOSED` | – (final) |

Anything else is `409 invalid_status_transition`. The vendor can only pause and resume ([partners.md](partners.md#own-business-vendor)).

**Delete**: `DELETE /vendors/{id}` → `204`. Only `CLOSED` vendors (`409 vendor_not_closed`). A soft delete: the vendor disappears everywhere; the account keeps its `VENDOR` role and may get a new vendor.

## Locations, vehicles and schedule

Where and when a vendor sells. Every change is audited. Admins may change them in any vendor status; an unknown vendor is `404`.

| Method | Path | Success | Purpose |
|---|---|---|---|
| GET / POST | `/vendors/{vendorId}/locations` | 200 / 201 | Locations (by name, inactive included); add one |
| GET / PATCH / DELETE | `/vendors/{vendorId}/locations/{id}` | 200 / 200 / 204 | Read, change, delete an unused one |
| GET / POST | `/vendors/{vendorId}/vehicles` | 200 / 201 | Vehicles (by name, inactive included); add one |
| GET / PATCH / DELETE | `/vendors/{vendorId}/vehicles/{id}` | 200 / 200 / 204 | Read, change, delete an unused one |
| GET / POST | `/vendors/{vendorId}/schedules` | 200 / 201 | Weekly schedule (by weekday, then start time); add an entry |
| GET / PUT / DELETE | `/vendors/{vendorId}/schedules/{id}` | 200 / 200 / 204 | Read, replace, delete an entry |

```ts
export type LocationKind = 'FIXED_POINT' | 'ROUTE_STOP';
export type VehicleType = 'CART' | 'BIKE' | 'CAR' | 'VAN' | 'FOOD_TRUCK';

export interface AdminLocation {
  id: UUID;
  name: string;
  kind: LocationKind;
  addressLine: string;
  city: string;
  postalCode: string;
  latitude: number | null;      // both or neither
  longitude: number | null;
  active: boolean;
  createdAt: IsoDateTime;
  updatedAt: IsoDateTime;
}

export interface AdminVehicle {
  id: UUID;
  type: VehicleType;
  name: string;
  registrationNo: string | null;
  active: boolean;
  createdAt: IsoDateTime;
  updatedAt: IsoDateTime;
}

export interface AdminScheduleEntry {
  id: UUID;
  locationId: UUID;
  vehicleId: UUID | null;
  weekday: number;              // 1 = Monday ... 7 = Sunday
  startTime: string;            // "11:00", local Warsaw time
  endTime: string;              // after startTime
  validFrom: IsoDate | null;    // "2026-12-01"; null = since always
  validTo: IsoDate | null;      // null = until further notice
  createdAt: IsoDateTime;
  updatedAt: IsoDateTime;
}

/** POST and PUT: the whole entry. PUT removes what it leaves out (vehicleId, validFrom, validTo). */
export interface ScheduleRequest {
  locationId: UUID;
  vehicleId?: UUID;
  weekday: number;
  startTime: string;            // "HH:mm"
  endTime: string;
  validFrom?: IsoDate;
  validTo?: IsoDate;
}
```

**Locations**: `POST` needs `name`, `kind`, `addressLine`, `city`, `postalCode`; `latitude` and `longitude` are optional but go together (`400 coordinates_incomplete`). `PATCH` changes any of them, including `active`.

**Vehicles**: `POST` needs `type` and `name`; `registrationNo` is optional (`""` in a `PATCH` removes it).

**Delete or deactivate**: a location is deleted only while no schedule entry, stock or order uses it (`409 location_in_use`), a vehicle only while no schedule entry, courier or delivery uses it (`409 vehicle_in_use`). Otherwise set `active: false`: it cannot be chosen for new entries, and the entries that use it stay.

**Schedule entries**:
- `400 invalid_time_range`: `endTime` not after `startTime`. `400 invalid_date_range`: `validTo` before `validFrom`.
- The location and vehicle must be this vendor's (`404` otherwise) and active when chosen (`400 location_inactive` / `vehicle_inactive`). An entry may keep a location or vehicle that was deactivated later.
- `409 schedule_overlap`: the same vehicle is already scheduled on that weekday at an overlapping time within overlapping dates. Entries without a vehicle may overlap (e.g. two carts at two stops).

## Couriers

```ts
export interface AdminCourier {
  id: UUID;
  userId: UUID;
  vendorId: UUID;
  fullName: string;             // from the account
  phoneNumber: string;          // from the account
  vehicleId: UUID | null;
  status: CourierStatus;
  available: boolean;
  createdAt: IsoDateTime;
  updatedAt: IsoDateTime;
}

/** Exactly one of userId (an existing ACTIVE user) and account (a new one). */
export interface AdminAddCourierRequest {
  userId?: UUID;
  account?: { fullName: string; phoneNumber: string };
  vehicleId?: UUID;             // the vendor's own, active vehicle
}
```

- **Search**: `GET /couriers?vendorId=&status=&available=&q=&page=0&size=20&sort=createdAt,desc` → `PageResponse<AdminCourier>`. `q`: part of the courier's name or phone.
- **Add**: `POST /vendors/{vendorId}/couriers` → `201 AdminCourier`. Admins see every user, so no code is needed. The account gets `COURIER`. Errors: `400 account_required`, `409 account_not_active` (the user is not `ACTIVE`), `409 courier_exists`, `409 phone_taken` (new account), `404` (vendor, user or vehicle), `400 vehicle_inactive`.
- **Change**: `PATCH /couriers/{id}` `{ vehicleId?, status?, available? }` (as in the partners panel; `""` removes the vehicle). Name and phone are changed on the account (`PATCH /users/{userId}`).
- **Remove**: `DELETE /couriers/{id}` → `204`; the account loses `COURIER`.
- `GET /vendors/{vendorId}/couriers` → `AdminCourier[]`, oldest first.

The vendor's own flow (invite with an SMS code) is in [partners.md](partners.md#couriers).

## Menu, stock and offers

What a vendor sells. Every change is audited. Admins have the same rights as the vendor, in any vendor status (e.g. to hide an item with `available: false`); an unknown vendor is `404`.

| Method | Path | Success | Purpose |
|---|---|---|---|
| GET | `/allergens` | 200 | The 14 EU allergens (read-only reference data) |
| GET / POST | `/vendors/{vendorId}/menu/categories` | 200 / 201 | Categories (by sortOrder, then name); add one |
| GET / PATCH / DELETE | `/vendors/{vendorId}/menu/categories/{id}` | 200 / 200 / 204 | Read, change, delete an empty one |
| GET / POST | `/vendors/{vendorId}/menu/items` | 200 / 201 | Items (by name; `?categoryId=`); add one |
| GET / PATCH / DELETE | `/vendors/{vendorId}/menu/items/{id}` | 200 / 200 / 204 | Read, change, delete (soft) |
| GET / PUT | `/vendors/{vendorId}/stock` | 200 | One day's stock (`?date=`, default today in Warsaw; `?menuItemId=`, `?locationId=`); set an item's total |
| DELETE | `/vendors/{vendorId}/stock/{id}` | 204 | Delete unused stock |
| GET / POST | `/vendors/{vendorId}/offers` | 200 / 201 | Offers (newest start first; `?status=`); add one |
| GET / PATCH / DELETE | `/vendors/{vendorId}/offers/{id}` | 200 / 200 / 204 | Read, change, delete a draft |
| POST | `/vendors/{vendorId}/offers/{id}/status` | 200 | Publish (`ACTIVE`) or cancel (`CANCELLED`) |

```ts
export type OfferStatus = 'DRAFT' | 'ACTIVE' | 'SOLD_OUT' | 'EXPIRED' | 'CANCELLED';

export interface Allergen { id: number; code: string; nameEn: string; namePl: string; iconKey: string | null; sortOrder: number }

export interface AdminMenuCategory { id: UUID; name: string; sortOrder: number; active: boolean; createdAt: IsoDateTime; updatedAt: IsoDateTime; }

export interface AdminMenuItem {
  id: UUID;
  categoryId: UUID | null;
  foodType: string | null;      // food type code
  name: string;
  description: string | null;
  price: number;                // gross, VAT included, 2 decimals
  currency: 'PLN';
  vatRate: number;              // percent: 8 = 8 %
  imageUrl: string | null;
  allergens: string[];          // allergen codes, in label order
  available: boolean;           // false = hidden from ordering
  createdAt: IsoDateTime;
  updatedAt: IsoDateTime;
}

export interface AdminStock {
  id: UUID;
  menuItemId: UUID;
  locationId: UUID | null;      // null = the whole vendor
  date: IsoDate;
  quantityTotal: number;
  quantityReserved: number;     // in open orders
  quantitySold: number;
  createdAt: IsoDateTime;
  updatedAt: IsoDateTime;
}

export interface AdminOffer {
  id: UUID;
  menuItemId: UUID;
  title: string;
  description: string | null;
  offerPrice: number;
  quantityLimit: number | null; // null = unlimited
  quantitySold: number;
  startsAt: IsoDateTime;
  endsAt: IsoDateTime;
  status: OfferStatus;          // as customers see it now
  createdAt: IsoDateTime;
  updatedAt: IsoDateTime;
}
```

**Categories**: `POST` `{ "name", "sortOrder"?, "active"? }`. Deleting one with a live item in it is `409 category_in_use`: move the items or set `active: false`.

**Items**: `POST` needs `name`, `price` (≥ 0) and `vatRate` (0–99.99); optional `categoryId` (the vendor's own category, else `404`), `foodType` (an active code, else `400 unknown_food_type`), `description`, `imageUrl` (http(s)), `allergens` (codes from `/allergens`, else `400 unknown_allergen`), `available`. In a `PATCH`, `""` removes `categoryId`, `foodType`, `description` or `imageUrl`, and `allergens` replaces the list. `currency` is always `PLN` and not part of a request. `DELETE` is a soft delete: past orders keep their own copy, and the item's draft and active offers are cancelled.

**Stock**: `PUT /vendors/{vendorId}/stock` `{ "menuItemId", "locationId"?, "date", "quantityTotal" }` → `200 Stock` creates the row for that item, location and day or changes its total. The total never drops below `quantityReserved + quantitySold` (`409 stock_below_committed`); orders change those two (phase E). `DELETE` only while both are 0 (`409 stock_in_use`).

**Offers**:
- `POST` `{ "menuItemId", "title", "offerPrice", "startsAt", "endsAt", "description"?, "quantityLimit"? }` → `201`, status `DRAFT`. `endsAt` after `startsAt`, else `400 invalid_period`.
- `PATCH`: a `DRAFT` changes everything; an `ACTIVE` offer only `title`, `description`, `quantityLimit` (`0` removes it; not below `quantitySold`: `409 limit_below_sold`) and `endsAt` (still in the future). Item, price or start of an `ACTIVE` offer: `409 offer_locked`. `SOLD_OUT`, `EXPIRED`, `CANCELLED`: `409 offer_closed`.
- `POST .../status` `{ "status": "ACTIVE" }` publishes a `DRAFT` that has not ended; `{ "status": "CANCELLED" }` cancels a `DRAFT` or `ACTIVE` one. Anything else: `409 invalid_status_transition`.
- An `ACTIVE` offer past its `endsAt` shows as `EXPIRED`, one that reached its `quantityLimit` as `SOLD_OUT`.
- `DELETE` only a `DRAFT` (`409 offer_locked`: cancel it instead).

## Orders

Every order, with the same workflow as the vendor's, in any vendor status. Scanning pickup codes is done by the vendor ([partners.md](partners.md#orders)).

```ts
export type OrderStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'PREPARING' | 'READY' | 'OUT_FOR_DELIVERY'
  | 'COMPLETED' | 'CANCELLED' | 'NO_SHOW';
export type FulfillmentType = 'PICKUP' | 'DELIVERY';
export type PaymentMethod = 'ONLINE_BLIK' | 'ONLINE_CARD' | 'ONLINE_TRANSFER' | 'CASH_ON_PICKUP' | 'CARD_ON_PICKUP';
export type PaymentStatus = 'UNPAID' | 'PENDING' | 'PAID' | 'FAILED' | 'REFUNDED' | 'PARTIALLY_REFUNDED';
export type DeliveryStatus = 'PENDING' | 'ASSIGNED' | 'PICKED_UP' | 'DELIVERED' | 'FAILED';

export interface AdminOrderSummary {
  id: UUID;
  orderNumber: string;
  vendorId: UUID;
  userId: UUID;            // the customer account
  status: OrderStatus;
  fulfillmentType: FulfillmentType;
  customer: { fullName: string | null; phoneNumber: string | null };   // null when the account was deleted
  total: number;
  currency: 'PLN';
  paymentMethod: PaymentMethod;
  paymentStatus: PaymentStatus;
  placedAt: IsoDateTime;
  scheduledFor: IsoDateTime | null;
  updatedAt: IsoDateTime;
}

export interface AdminOrder {
  id: UUID;
  orderNumber: string;
  vendorId: UUID;
  userId: UUID;            // the customer account
  customer: { fullName: string | null; phoneNumber: string | null };
  fulfillmentType: FulfillmentType;
  locationId: UUID | null;      // pickup point
  scheduledFor: IsoDateTime | null;
  customerNote: string | null;
  status: OrderStatus;
  cancelReason: string | null;  // reason of REJECTED / CANCELLED
  paymentMethod: PaymentMethod;
  paymentStatus: PaymentStatus;
  subtotal: number;
  discountTotal: number;
  deliveryFee: number;
  total: number;                // subtotal - discountTotal + deliveryFee
  currency: 'PLN';
  placedAt: IsoDateTime;
  acceptedAt: IsoDateTime | null;
  readyAt: IsoDateTime | null;
  completedAt: IsoDateTime | null;
  cancelledAt: IsoDateTime | null;
  items: { id: UUID; menuItemId: UUID; offerId: UUID | null; itemName: string; unitPrice: number; vatRate: number;
           quantity: number; lineTotal: number; note: string | null }[];   // copies made when ordered
  history: { fromStatus: OrderStatus | null; toStatus: OrderStatus; changedBy: UUID | null; note: string | null;
             createdAt: IsoDateTime }[];
  pickupCode: { expiresAt: IsoDateTime; used: boolean; usedAt: IsoDateTime | null } | null;   // pickup orders; never the code
  delivery: { status: DeliveryStatus; courierId: UUID | null; vehicleId: UUID | null; addressLine: string;
              city: string; postalCode: string; latitude: number | null; longitude: number | null;
              assignedAt: IsoDateTime | null; pickedUpAt: IsoDateTime | null; deliveredAt: IsoDateTime | null;
              failureReason: string | null } | null;   // delivery orders
  updatedAt: IsoDateTime;
}
```

**List**: `GET /orders?vendorId=&status=&fulfillmentType=&from=&to=&orderNumber=&page=0&size=20&sort=placedAt,desc` → `PageResponse<AdminOrderSummary>`.

**Workflow**: `POST /orders/{id}/status` `{ "status", "reason"? }` → `200 AdminOrder`.

| From | To |
|---|---|
| `PENDING` | `ACCEPTED`, `REJECTED` (reason) |
| `ACCEPTED` | `PREPARING`, `CANCELLED` (reason) |
| `PREPARING` | `READY`, `CANCELLED` (reason) |
| `READY` | pickup: `COMPLETED`, `NO_SHOW`, `CANCELLED`; delivery: `OUT_FOR_DELIVERY` (courier assigned, else `409 courier_required`), `CANCELLED` |
| `OUT_FOR_DELIVERY` | `COMPLETED`, `CANCELLED` (the delivery becomes `FAILED` with the reason) |

Anything else is `409 invalid_status_transition`; `REJECTED` / `CANCELLED` without `reason` is `400 reason_required`. Each change adds a `history` entry with who made it.

**Completing an order** records what it settles: a `CASH_ON_PICKUP` / `CARD_ON_PICKUP` order becomes `paymentStatus: PAID`, and the platform commission (the vendor's rate × (subtotal − discount)) is recorded. Online payments are not taken in this round.

**Courier**: `PUT /orders/{id}/courier` `{ "courierId", "vehicleId"? }` on a delivery order that is `ACCEPTED`, `PREPARING` or `READY` → `200`. The courier must belong to the order's vendor (`404`) and be `ACTIVE` (`409 courier_inactive`); the vehicle defaults to the courier's (an own active one: `404` / `400 vehicle_inactive`). Pickup orders: `409 not_a_delivery`. The delivery then follows the order: `ASSIGNED` → `PICKED_UP` → `DELIVERED` / `FAILED`.

Stock and offer counters do not move yet: that comes with customer ordering (next round).

## Analytics and payouts

Platform figures, or one vendor's with `?vendorId=`, computed live (read-only). The definitions are the vendor's ([partners.md](partners.md#analytics-and-payouts)); the platform names its revenue **GMV**.

**Period**: `from` / `to` are days in Warsaw (`yyyy-MM-dd`, inclusive). Default: the last 30 days up to today (only `from`: 30 days from it). At most 366 days; `to` before `from` or a longer period is `400 invalid_range`. Orders count by the day they were **placed**; money counts only `COMPLETED` orders.

```ts
export interface AdminSummary {
  from: IsoDate;
  to: IsoDate;
  orders: number;
  ordersByStatus: Record<OrderStatus, number>;
  completedOrders: number;
  gmv: number;                             // totals of completed orders
  averageOrderValue: number;
  commission: number;
  cancellationRate: number;
  activeVendors: number;                   // vendors with a completed order in the period
}
export interface AdminSalesPoint { period: IsoDate; completedOrders: number; gmv: number }
export interface TopVendor { vendorId: UUID; name: string; completedOrders: number; gmv: number; commission: number }
export interface AdminPayout { /* Payout (partners.md) */ vendorId: UUID; updatedAt: IsoDateTime }
```

- `GET /analytics/summary?vendorId=&from=&to=` → `AdminSummary`.
- `GET /analytics/sales?vendorId=&from=&to=&groupBy=DAY|WEEK` → `AdminSalesPoint[]` (empty periods as 0).
- `GET /analytics/top-items?vendorId=&from=&to=&limit=10` → `TopItem[]`.
- `GET /analytics/top-vendors?from=&to=&limit=10` → `TopVendor[]`, by GMV.
- `GET /payouts?vendorId=&status=&page=0&size=20&sort=periodStart,desc` → `PageResponse<AdminPayout>` (read-only).

## Food types

- `GET /food-types` → `AdminFoodType[]`, inactive included, by `sortOrder`, then `code`.
- `POST /food-types` `{ "code", "nameEn", "namePl", "iconKey"?, "sortOrder"?, "active"? }` → `201 AdminFoodType`. `409 code_taken`.
- `PATCH /food-types/{id}` `{ "nameEn"?, "namePl"?, "iconKey"?, "sortOrder"?, "active"? }` → `200`. `code` never changes (`400 malformed_request`); `""` removes the icon.
- There is no delete: set `active: false`. Inactive entries are hidden from vendors and customers and cannot be newly chosen (`400 unknown_food_type`); vendors that already use them keep them.

## Roles and audit

- `GET /roles` → `RoleEntry[]`: `ADMIN`, `VENDOR`, `COURIER`, `CUSTOMER`, `OWNER`.
- `GET /audit-logs?entityType=vendors&entityId=<id>&actorUserId=<id>&action=update&page=0&size=50` → `PageResponse<AuditLog>`, newest first. Every filter is optional. Snapshots never contain passwords.

## OWNER approvals

- `GET /profile-changes/approvals` → `PendingChange[]`: ADMIN e-mail changes waiting for a decision, oldest first. `userId` is the admin concerned.
- `POST /profile-changes/approvals/{id}/approve` → `200 PendingChange` (`CONFIRMED`). The e-mail changes, or `409 email_taken` if it was taken meanwhile.
- `POST /profile-changes/approvals/{id}/reject` → `200 PendingChange` (`REJECTED`).
- Unknown, already decided or expired (7 days) → `404`.
