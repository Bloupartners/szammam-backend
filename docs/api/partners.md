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
| GET / POST / … | `/vendor/locations`, `/vendor/vehicles`, `/vendor/schedules` | 200 / 201 / 204 | Own locations, vehicles and weekly schedule ([below](#locations-vehicles-and-schedule)) |
| POST | `/vendor/couriers/invite` | 202 | Send a code to a future courier's phone |
| GET / POST | `/vendor/couriers` | 200 / 201 | Own couriers; add one with their code |
| GET / PATCH / DELETE | `/vendor/couriers/{id}` | 200 / 200 / 204 | Read, change, remove a courier |
| GET | `/allergens` | 200 | The 14 EU allergens |
| GET / POST / PUT / … | `/vendor/menu/...`, `/vendor/stock`, `/vendor/offers` | 200 / 201 / 204 | Own menu, daily stock and offers ([below](#menu-stock-and-offers)) |
| GET | `/vendor/orders`, `/vendor/orders/{id}` | 200 | Own orders and one order ([below](#orders)) |
| POST | `/vendor/orders/{id}/status` | 200 | Move an order along |
| POST | `/vendor/orders/{id}/pickup` | 200 | Hand over with the customer's pickup code |
| PUT | `/vendor/orders/{id}/courier` | 200 | Assign a courier to a delivery |
| GET | `/vendor/analytics/summary`, `/vendor/analytics/sales`, `/vendor/analytics/top-items` | 200 | Own figures ([below](#analytics-and-payouts)) |
| GET | `/vendor/payouts` | 200 | Own payouts |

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

## Locations, vehicles and schedule

Where and when the vendor sells. Every change is audited. A `CLOSED` vendor reads them but changes nothing (`409 vendor_closed`); an account without a vendor gets `404 no_vendor`.

| Method | Path | Success | Purpose |
|---|---|---|---|
| GET / POST | `/vendor/locations` | 200 / 201 | Locations (by name, inactive included); add one |
| GET / PATCH / DELETE | `/vendor/locations/{id}` | 200 / 200 / 204 | Read, change, delete an unused one |
| GET / POST | `/vendor/vehicles` | 200 / 201 | Vehicles (by name, inactive included); add one |
| GET / PATCH / DELETE | `/vendor/vehicles/{id}` | 200 / 200 / 204 | Read, change, delete an unused one |
| GET / POST | `/vendor/schedules` | 200 / 201 | Weekly schedule (by weekday, then start time); add an entry |
| GET / PUT / DELETE | `/vendor/schedules/{id}` | 200 / 200 / 204 | Read, replace, delete an entry |

```ts
export type LocationKind = 'FIXED_POINT' | 'ROUTE_STOP';
export type VehicleType = 'CART' | 'BIKE' | 'CAR' | 'VAN' | 'FOOD_TRUCK';

export interface Location {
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
}

export interface Vehicle {
  id: UUID;
  type: VehicleType;
  name: string;
  registrationNo: string | null;
  active: boolean;
  createdAt: IsoDateTime;
}

export interface ScheduleEntry {
  id: UUID;
  locationId: UUID;
  vehicleId: UUID | null;
  weekday: number;              // 1 = Monday ... 7 = Sunday
  startTime: string;            // "11:00", local Warsaw time
  endTime: string;              // after startTime
  validFrom: IsoDate | null;    // "2026-12-01"; null = since always
  validTo: IsoDate | null;      // null = until further notice
  createdAt: IsoDateTime;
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
- The location and vehicle must be the vendor's own (`404` otherwise) and active when chosen (`400 location_inactive` / `vehicle_inactive`). An entry may keep a location or vehicle that was deactivated later.
- `409 schedule_overlap`: the same vehicle is already scheduled on that weekday at an overlapping time within overlapping dates. Entries without a vehicle may overlap (e.g. two carts at two stops).

## Couriers

A courier is a user account with the `COURIER` role that works for one vendor. You add one with the **code their phone receives**, so nobody is linked without consent and you never learn whether a number has an account.

```ts
export type CourierStatus = 'ACTIVE' | 'INACTIVE';

export interface Courier {
  id: UUID;
  fullName: string;             // from the courier's account
  phoneNumber: string;          // from the courier's account
  vehicleId: UUID | null;
  status: CourierStatus;        // INACTIVE couriers get no deliveries
  available: boolean;           // on shift and ready
  createdAt: IsoDateTime;
}

export interface AddCourierRequest {
  phoneNumber: string;
  code: string;                 // the code the courier's phone received
  fullName?: string;            // needed only when the number has no account yet
  vehicleId?: UUID;             // own, active vehicle
}

/** "" for vehicleId removes the vehicle. Name and phone are not here: they belong to the courier's account. */
export interface UpdateCourierRequest { vehicleId?: UUID | ''; status?: CourierStatus; available?: boolean }
```

**Adding a courier**:
1. `POST /vendor/couriers/invite` `{ "phoneNumber" }` → `202 { "expiresAt" }`. A code goes to that phone; the answer is the same whether or not the number has an account. SMS limits: one code per number every 60 s (`429 otp_cooldown`), 5 per hour, 10 per day (`429 otp_limit`).
2. The courier tells you the code.
3. `POST /vendor/couriers` `{ "phoneNumber", "code", "fullName"?, "vehicleId"? }` → `201 Courier`. An existing account is linked and keeps its own name; a new number gets an account with `fullName` (`400 full_name_required` without it: send the same code again with the name). The account gets `COURIER`.

Errors: `400 otp_invalid` (wrong, expired, used, or asked for by another vendor), `429 otp_attempts_exceeded`, `409 courier_exists` (already a courier, told only after a correct code), `403 user_blocked`, `404` (vehicle not yours), `400 vehicle_inactive`.

**Managing couriers**: `GET /vendor/couriers` → `Courier[]` (oldest first); `PATCH /vendor/couriers/{id}` changes `vehicleId`, `status`, `available`; `DELETE /vendor/couriers/{id}` → `204`: the courier is removed and the account loses `COURIER` (it can be added again). Another vendor's courier is `404`. A `CLOSED` vendor reads but changes nothing (`409 vendor_closed`).

Couriers will sign in to the mobile app with an SMS code once the courier app exists; until then you set their availability.

## Menu, stock and offers

What the vendor sells. Every change is audited. A `CLOSED` vendor reads them but changes nothing (`409 vendor_closed`).

| Method | Path | Success | Purpose |
|---|---|---|---|
| GET | `/allergens` | 200 | The 14 EU allergens (read-only reference data) |
| GET / POST | `/vendor/menu/categories` | 200 / 201 | Categories (by sortOrder, then name); add one |
| GET / PATCH / DELETE | `/vendor/menu/categories/{id}` | 200 / 200 / 204 | Read, change, delete an empty one |
| GET / POST | `/vendor/menu/items` | 200 / 201 | Items (by name; `?categoryId=`); add one |
| GET / PATCH / DELETE | `/vendor/menu/items/{id}` | 200 / 200 / 204 | Read, change, delete (soft) |
| GET / PUT | `/vendor/stock` | 200 | One day's stock (`?date=`, default today in Warsaw; `?menuItemId=`, `?locationId=`); set an item's total |
| DELETE | `/vendor/stock/{id}` | 204 | Delete unused stock |
| GET / POST | `/vendor/offers` | 200 / 201 | Offers (newest start first; `?status=`); add one |
| GET / PATCH / DELETE | `/vendor/offers/{id}` | 200 / 200 / 204 | Read, change, delete a draft |
| POST | `/vendor/offers/{id}/status` | 200 | Publish (`ACTIVE`) or cancel (`CANCELLED`) |

```ts
export type OfferStatus = 'DRAFT' | 'ACTIVE' | 'SOLD_OUT' | 'EXPIRED' | 'CANCELLED';

export interface Allergen { id: number; code: string; nameEn: string; namePl: string; iconKey: string | null; sortOrder: number }

export interface MenuCategory { id: UUID; name: string; sortOrder: number; active: boolean; createdAt: IsoDateTime; }

export interface MenuItem {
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
}

export interface Stock {
  id: UUID;
  menuItemId: UUID;
  locationId: UUID | null;      // null = the whole vendor
  date: IsoDate;
  quantityTotal: number;
  quantityReserved: number;     // in open orders
  quantitySold: number;
  createdAt: IsoDateTime;
}

export interface Offer {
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
}
```

**Categories**: `POST` `{ "name", "sortOrder"?, "active"? }`. Deleting one with a live item in it is `409 category_in_use`: move the items or set `active: false`.

**Items**: `POST` needs `name`, `price` (≥ 0) and `vatRate` (0–99.99); optional `categoryId` (your own category, else `404`), `foodType` (an active code, else `400 unknown_food_type`), `description`, `imageUrl` (http(s)), `allergens` (codes from `/allergens`, else `400 unknown_allergen`), `available`. In a `PATCH`, `""` removes `categoryId`, `foodType`, `description` or `imageUrl`, and `allergens` replaces the list. `currency` is always `PLN` and not part of a request. `DELETE` is a soft delete: past orders keep their own copy, and the item's draft and active offers are cancelled.

**Stock**: `PUT /vendor/stock` `{ "menuItemId", "locationId"?, "date", "quantityTotal" }` → `200 Stock` creates the row for that item, location and day or changes its total. The total never drops below `quantityReserved + quantitySold` (`409 stock_below_committed`); orders change those two (phase E). `DELETE` only while both are 0 (`409 stock_in_use`).

**Offers**:
- `POST` `{ "menuItemId", "title", "offerPrice", "startsAt", "endsAt", "description"?, "quantityLimit"? }` → `201`, status `DRAFT`. `endsAt` after `startsAt`, else `400 invalid_period`.
- `PATCH`: a `DRAFT` changes everything; an `ACTIVE` offer only `title`, `description`, `quantityLimit` (`0` removes it; not below `quantitySold`: `409 limit_below_sold`) and `endsAt` (still in the future). Item, price or start of an `ACTIVE` offer: `409 offer_locked`. `SOLD_OUT`, `EXPIRED`, `CANCELLED`: `409 offer_closed`.
- `POST .../status` `{ "status": "ACTIVE" }` publishes a `DRAFT` that has not ended; `{ "status": "CANCELLED" }` cancels a `DRAFT` or `ACTIVE` one. Anything else: `409 invalid_status_transition`.
- An `ACTIVE` offer past its `endsAt` shows as `EXPIRED`, one that reached its `quantityLimit` as `SOLD_OUT`.
- `DELETE` only a `DRAFT` (`409 offer_locked`: cancel it instead).

## Orders

Your own orders. Customers place them on mobile in the next round. A `CLOSED` vendor reads them but handles none (`409 vendor_closed`); another vendor's order is `404`.

```ts
export type OrderStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'PREPARING' | 'READY' | 'OUT_FOR_DELIVERY'
  | 'COMPLETED' | 'CANCELLED' | 'NO_SHOW';
export type FulfillmentType = 'PICKUP' | 'DELIVERY';
export type PaymentMethod = 'ONLINE_BLIK' | 'ONLINE_CARD' | 'ONLINE_TRANSFER' | 'CASH_ON_PICKUP' | 'CARD_ON_PICKUP';
export type PaymentStatus = 'UNPAID' | 'PENDING' | 'PAID' | 'FAILED' | 'REFUNDED' | 'PARTIALLY_REFUNDED';
export type DeliveryStatus = 'PENDING' | 'ASSIGNED' | 'PICKED_UP' | 'DELIVERED' | 'FAILED';

export interface OrderSummary {
  id: UUID;
  orderNumber: string;
  status: OrderStatus;
  fulfillmentType: FulfillmentType;
  customer: { fullName: string | null; phoneNumber: string | null };   // null when the account was deleted
  total: number;
  currency: 'PLN';
  paymentMethod: PaymentMethod;
  paymentStatus: PaymentStatus;
  placedAt: IsoDateTime;
  scheduledFor: IsoDateTime | null;
}

export interface Order {
  id: UUID;
  orderNumber: string;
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
}
```

**List**: `GET /vendor/orders?status=&fulfillmentType=&from=&to=&orderNumber=&page=0&size=20&sort=placedAt,desc` → `PageResponse<OrderSummary>`. `from` / `to`: placing day in Warsaw (`yyyy-MM-dd`, inclusive).

**Workflow**: `POST /vendor/orders/{id}/status` `{ "status", "reason"? }` → `200 Order`.

| From | To |
|---|---|
| `PENDING` | `ACCEPTED`, `REJECTED` (reason) |
| `ACCEPTED` | `PREPARING`, `CANCELLED` (reason) |
| `PREPARING` | `READY`, `CANCELLED` (reason) |
| `READY` | pickup: `COMPLETED`, `NO_SHOW`, `CANCELLED`; delivery: `OUT_FOR_DELIVERY` (courier assigned, else `409 courier_required`), `CANCELLED` |
| `OUT_FOR_DELIVERY` | `COMPLETED`, `CANCELLED` (the delivery becomes `FAILED` with the reason) |

Anything else is `409 invalid_status_transition`; `REJECTED` / `CANCELLED` without `reason` is `400 reason_required`. Each change adds a `history` entry with who made it.

**Completing an order** records what it settles: a `CASH_ON_PICKUP` / `CARD_ON_PICKUP` order becomes `paymentStatus: PAID`, and the platform commission (the vendor's rate × (subtotal − discount)) is recorded. Online payments are not taken in this round.

**Courier**: `PUT /vendor/orders/{id}/courier` `{ "courierId", "vehicleId"? }` on a delivery order that is `ACCEPTED`, `PREPARING` or `READY` → `200`. The courier must belong to the order's vendor (`404`) and be `ACTIVE` (`409 courier_inactive`); the vehicle defaults to the courier's (an own active one: `404` / `400 vehicle_inactive`). Pickup orders: `409 not_a_delivery`. The delivery then follows the order: `ASSIGNED` → `PICKED_UP` → `DELIVERED` / `FAILED`.

Stock and offer counters do not move yet: that comes with customer ordering (next round).

**Pickup code**: `POST /vendor/orders/{id}/pickup` `{ "code" }` on a `READY` pickup order checks the code the customer shows and completes the order (`200 Order`). A wrong, expired or used code is `400 invalid_pickup_code`; after 5 wrong codes the order refuses codes for 15 minutes (`429 too_many_attempts`, `Retry-After`). A delivery order: `409 not_a_pickup`. Without the code you can still complete a `READY` pickup order by hand (`status: COMPLETED`).

## Analytics and payouts

Your own figures, computed live (read-only). An account without a vendor gets `404 no_vendor`.

**Period**: `from` / `to` are days in Warsaw (`yyyy-MM-dd`, inclusive). Default: the last 30 days up to today (only `from`: 30 days from it). At most 366 days; `to` before `from` or a longer period is `400 invalid_range`. Orders count by the day they were **placed**; money counts only `COMPLETED` orders.

```ts
export interface VendorSummary {
  from: IsoDate;
  to: IsoDate;
  orders: number;                          // placed in the period
  ordersByStatus: Record<OrderStatus, number>;   // every status, 0 included
  completedOrders: number;
  revenue: number;                         // totals of completed orders
  averageOrderValue: number;               // revenue / completedOrders (0 without)
  commission: number;                      // platform commission on them
  netRevenue: number;                      // revenue - commission
  cancellationRate: number;                // (CANCELLED + REJECTED + NO_SHOW) / orders, 0-1
}
export interface SalesPoint { period: IsoDate; completedOrders: number; revenue: number }
export interface TopItem { menuItemId: UUID; itemName: string; quantity: number; revenue: number }
export interface Payout {
  id: UUID;
  periodStart: IsoDate;
  periodEnd: IsoDate;                      // inclusive
  grossAmount: number;
  commissionAmount: number;
  cashCollected: number;                   // paid to you directly (on pickup)
  netAmount: number;                       // transferred to you; negative = you owe the platform
  status: 'PENDING' | 'PROCESSING' | 'PAID' | 'FAILED';
  bankReference: string | null;
  paidAt: IsoDateTime | null;
  createdAt: IsoDateTime;
}
```

- `GET /vendor/analytics/summary?from=&to=` → `VendorSummary`.
- `GET /vendor/analytics/sales?from=&to=&groupBy=DAY|WEEK` → `SalesPoint[]`: per day, or per ISO week (`period` = its Monday; the first week starts on the Monday before `from`). Periods without orders are included with 0.
- `GET /vendor/analytics/top-items?from=&to=&limit=10` → `TopItem[]`: by quantity in completed orders; `limit` 1–50 (`400 invalid_range` otherwise).
- `GET /vendor/payouts?page=0&size=20&sort=periodStart,desc` → `PageResponse<Payout>`, newest period first by default. Payouts are made by settlement, outside this API.
