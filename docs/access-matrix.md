# Access matrix

Who can **read (R)** and **write (W)** which field, per API surface and role. The backend implements exactly this table and every cell has a test. Endpoints and request shapes: [api/README.md](api/README.md).

Change a cell here first, then in the code and its test.

Legend: `RW` read + write · `R` read only · `-` not visible (field absent from the JSON) · `own` = only the signed-in user's own record.

## API surfaces

| Surface | Domain | Base path | Who | Sign-in |
|---|---|---|---|---|
| Landing | `szammam.pl` | `/api/landing/v1` | anyone | customer sign-up / sign-in by SMS code (same account as the mobile app); link to `partners.szammam.pl` |
| Partners web panel | `partners.szammam.pl` | `/api/partners/v1` | `VENDOR` | phone or e-mail + password → JWT access token, refresh token in httpOnly cookie |
| Admin web panel | `admin.szammam.pl` | `/api/admin/v1` | `ADMIN`, `OWNER` | phone or e-mail + password → JWT access token, refresh token in httpOnly cookie |
| Mobile app (Android, iOS) | — | `/api/mobile/v1` | any active user (customers; a vendor previews their own business with the same account) | SMS OTP → JWT access token + rotating refresh token |

A token from one surface is not accepted by another. An account with both `VENDOR` and `ADMIN` signs in to each panel separately. The mobile app has no management fields.

## Roles

| Role | Panel | Notes |
|---|---|---|
| `OWNER` | Admin: everything `ADMIN` can, plus: grants and revokes `ADMIN`; approves `ADMIN` e-mail changes; changes its own e-mail directly | Created on backend startup from configuration (`SZAMMAM_OWNER_*`) while none exists. Never granted, revoked, changed by an `ADMIN` or deleted through the API. |
| `ADMIN` | Admin: the "Admin · ADMIN" columns below | Cannot grant or revoke `ADMIN` / `OWNER`, change an `OWNER` account, or change their own status, roles or password through the admin endpoints. |
| `VENDOR` | Partners: the "Partners · VENDOR" columns below, only for their own vendor | Sees no other users and no other vendors. One account = one vendor (`vendors.user_id` is unique). |
| `CUSTOMER`, `COURIER` | – (no panel access) | Use the mobile app / landing page. |

## Users (`users` + roles)

| Field | Admin · ADMIN (any user) | Partners · VENDOR (own) | Mobile (own) |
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

Own account in the admin panel (`/users/me`): `OWNER` changes everything directly; `ADMIN` changes name, phone and locale directly and e-mail after `OWNER` approval.

Confirmed changes wait in a pending list until confirmed (e-mail link 24 h, SMS code, `OWNER` approval 7 days). Asking for an e-mail or phone number that another account uses looks the same as any request, but nothing is sent, so it cannot be confirmed.

## Vendors (`vendors` + `vendor_food_types`)

An `ADMIN` creates a vendor, either with a new user account or for an existing user without a live vendor; the account gets the `VENDOR` role. Required on create: `name`, `contactPhone`, `commissionRate`; at least one of `offersPickup` / `offersDelivery` stays on. A vendor starts as `PENDING_REVIEW`; customers see only `ACTIVE` vendors (mobile, next round).

Validation (also enforced by the database): `taxId` is 10 digits and unique among live vendors; `bankAccount` is an IBAN without spaces; `commissionRate` is 0–100 (12.50 = 12.5 %); fees and minimum order are ≥ 0; `deliveryRadiusKm` is > 0.

| Field | Admin · ADMIN (any vendor) | Partners · VENDOR (own) |
|---|---|---|
| `id` | R | R |
| `userId` (account that runs the vendor) | R (set on create) | - |
| `name` | RW | RW |
| `legalName`, `taxId` (NIP, unique) | RW | RW while `PENDING_REVIEW`, then R |
| `description`, `logoUrl` | RW | RW |
| `contactPhone`, `contactEmail` | RW | RW |
| `offersPickup`, `offersDelivery`, `acceptsCash` | RW | RW |
| `deliveryFee`, `minOrderAmount`, `deliveryRadiusKm` | RW | RW |
| `bankAccount` (IBAN) | RW | RW while `PENDING_REVIEW`, then R (later changes through an `ADMIN`) |
| `commissionRate` | RW | R |
| `foodTypes` | RW | RW |
| `status` (`PENDING_REVIEW`/`ACTIVE`/`PAUSED`/`SUSPENDED`/`CLOSED`) | RW: approve, suspend, reinstate, close | W only `ACTIVE` ↔ `PAUSED` (pause / resume own business) |
| `approvedBy`, `approvedAt` | R | R `approvedAt` only |
| `createdAt` | R | R |
| `updatedAt` | R | - |
| soft delete | W (only `CLOSED` vendors) | - |

Status rules:
- `PENDING_REVIEW` → `ACTIVE` (approve, sets `approvedBy` / `approvedAt`) or `CLOSED`.
- `ACTIVE` ↔ `PAUSED` by the vendor or an `ADMIN`.
- `ACTIVE` / `PAUSED` → `SUSPENDED` by an `ADMIN` (the vendor can still sign in and see their data, but cannot resume); `SUSPENDED` → `ACTIVE` by an `ADMIN`.
- any → `CLOSED` by an `ADMIN`; `CLOSED` is final and the vendor's profile becomes read-only for them.
- Every change is in the audit log.

A `VENDOR` account without a live vendor (none created yet, or soft-deleted) gets `404 no_vendor` from the partners vendor endpoints.

Other vendors: ADMIN sees all vendors (list, search by name / NIP / phone, filter by status and food type, paging). VENDOR sees only their own.

## Food types (`food_types` dictionary)

| Action | Admin · ADMIN | Partners · VENDOR | Mobile / Landing |
|---|---|---|---|
| list (active ones) | R (also inactive) | R | R (next round) |
| create / edit (`code`, `nameEn`, `namePl`, `sortOrder`, `iconKey`, `isActive`) | W | - | - |
| delete | - (deactivate instead; vendors keep their links) | - | - |

## Locations, vehicles and schedule (`vendor_locations`, `vehicles`, `vendor_schedules`)

Where and when a vendor sells. The vendor manages their own in the partners panel (`/vendor/locations`, `/vendor/vehicles`, `/vendor/schedules`); an `ADMIN` manages any vendor's in the admin panel (`/vendors/{id}/locations`, ...). A `CLOSED` vendor's entries are read-only for the vendor (`409 vendor_closed`). Every change is in the audit log.

**Locations**

| Field | Admin · ADMIN (any vendor) | Partners · VENDOR (own) |
|---|---|---|
| `id`, `createdAt` | R | R |
| `name`, `kind` (`FIXED_POINT` / `ROUTE_STOP`), `addressLine`, `city`, `postalCode` | RW | RW |
| `latitude`, `longitude` | RW (both or neither) | RW (both or neither) |
| `active` | RW | RW |
| `updatedAt` | R | - |
| delete | W (only while no schedule, stock or order uses it; otherwise `409 location_in_use`: deactivate it) | W (same) |

**Vehicles**

| Field | Admin · ADMIN (any vendor) | Partners · VENDOR (own) |
|---|---|---|
| `id`, `createdAt` | R | R |
| `type` (`CART` / `BIKE` / `CAR` / `VAN` / `FOOD_TRUCK`), `name`, `registrationNo` | RW | RW |
| `active` | RW | RW |
| `updatedAt` | R | - |
| delete | W (only while no schedule, courier or delivery uses it; otherwise `409 vehicle_in_use`: deactivate it) | W (same) |

**Schedule** (weekly timetable, local Warsaw time)

| Field | Admin · ADMIN (any vendor) | Partners · VENDOR (own) |
|---|---|---|
| `id`, `createdAt` | R | R |
| `locationId` (the vendor's own, active location) | RW | RW |
| `vehicleId` (optional; the vendor's own, active vehicle) | RW | RW |
| `weekday` (1 = Monday ... 7 = Sunday), `startTime`, `endTime` (`HH:mm`, end after start) | RW | RW |
| `validFrom`, `validTo` (optional dates; `validTo` not before `validFrom`) | RW | RW |
| `updatedAt` | R | - |
| delete | W | W |

Rules:
- A location or vehicle of another vendor is `404`; an inactive one cannot be put in a new or changed entry (`400 location_inactive` / `vehicle_inactive`).
- One vehicle cannot be in two places at once: entries with the same vehicle on the same weekday whose times and validity periods overlap are refused (`409 schedule_overlap`). Without a vehicle, overlaps are allowed (e.g. two carts at two stops).
- Deactivating a location or vehicle keeps its schedule entries; they stay visible and can be changed or deleted.

## Couriers (`couriers`)

A courier is a user account with the `COURIER` role that works for one vendor (one live courier record per account). Couriers sign in to the mobile app with an SMS code; the courier app itself comes later, so for now vendors and admins set everything. Every change is in the audit log.

**Adding a courier**
- **Vendor** (consent by SMS code, no account lookup): `POST /vendor/couriers/invite` `{ phoneNumber }` sends a code to that phone (`phone_verification`, the usual SMS limits) and answers the same whether or not the number has an account. The courier tells the vendor the code; `POST /vendor/couriers` `{ phoneNumber, code, fullName, vehicleId? }` then links that account (it gets `COURIER`; its own name is kept) or creates one (`ACTIVE`, phone verified, `fullName` used). A number that is already a live courier answers `409 courier_exists` only after a correct code.
- **ADMIN**: `POST /vendors/{id}/couriers` with `userId` (an existing `ACTIVE` user) or `account` `{ fullName, phoneNumber }` (a new one), no code needed.

| Field | Admin · ADMIN (any courier) | Partners · VENDOR (own couriers) |
|---|---|---|
| `id`, `createdAt` | R | R |
| `userId` | R | - |
| `vendorId` | R | - |
| `fullName`, `phoneNumber` (from the account) | R | R |
| `vehicleId` (the vendor's own, active vehicle; `null` = none) | RW | RW |
| `status` (`ACTIVE` / `INACTIVE`; inactive couriers get no deliveries) | RW | RW |
| `available` (on shift and ready; the courier app will set it too) | RW | RW |
| `updatedAt` | R | - |
| remove (soft delete; the account loses `COURIER`) | W | W |

Rules:
- A vendor sees and changes only their own couriers; another vendor's courier is `404`. A `CLOSED` vendor reads but changes nothing (`409 vendor_closed`).
- Changing a courier's name or phone is done on the account (the courier on mobile, or an ADMIN), never by the vendor.
- ADMIN lists every courier (filter by vendor, status, availability, text in name or phone).

## Menu, stock and offers (`menu_categories`, `menu_items`, `menu_item_allergens`, `stock_levels`, `offers`)

The vendor manages their own in the partners panel (`/vendor/menu/...`, `/vendor/stock`, `/vendor/offers`); an `ADMIN` manages any vendor's in the admin panel (`/vendors/{id}/...`), e.g. to hide an item. Both panels have the same rights on these tables; admins also see `updatedAt`. A `CLOSED` vendor reads but changes nothing (`409 vendor_closed`). Every change is in the audit log. Customers see them read-only on mobile ("Customer catalog" below).

**Menu categories**: `name`, `sortOrder`, `active` — RW. Delete only while no live item is in it (`409 category_in_use`); otherwise move the items or deactivate the category.

**Menu items**

| Field | Admin · ADMIN (any vendor) | Partners · VENDOR (own) |
|---|---|---|
| `id`, `createdAt` | R | R |
| `categoryId` (the vendor's own category; `null` = none) | RW | RW |
| `foodType` (an active food type code; `null` = none) | RW | RW |
| `name`, `description`, `imageUrl` (http(s)) | RW | RW |
| `price` (gross, VAT included, ≥ 0, 2 decimals) | RW | RW |
| `currency` | R (`PLN`) | R (`PLN`) |
| `vatRate` (percent, 0–99.99: 8 = 8 %) | RW | RW |
| `allergens` (codes from the 14 EU allergens) | RW | RW |
| `available` (shown as orderable) | RW | RW |
| `updatedAt` | R | - |
| delete (soft; orders keep their own copy of name, price and VAT; the item's draft and active offers are cancelled) | W | W |

**Allergens**: the 14 allergens of EU Regulation 1169/2011, reference data from the database. Everyone reads them (`GET /allergens`); nobody edits them through the API.

**Stock** (per item and day, optionally per location)

| Field | Admin · ADMIN | Partners · VENDOR (own) |
|---|---|---|
| `id`, `menuItemId`, `locationId` (own location or `null` = whole vendor), `date` | R (set when created) | R (set when created) |
| `quantityTotal` (≥ 0, never below `quantityReserved + quantitySold`: `409 stock_below_committed`) | RW | RW |
| `quantityReserved`, `quantitySold` (orders change them) | R | R |
| `createdAt` | R | R |
| `updatedAt` | R | - |
| delete (only while nothing is reserved or sold: `409 stock_in_use`) | W | W |

Stock is set with one call per item, location and day (`PUT /vendor/stock`): it creates the row or changes its total.

**Offers** (a time-limited deal on one item)

| Field | Admin · ADMIN | Partners · VENDOR (own) |
|---|---|---|
| `id`, `createdAt` | R | R |
| `menuItemId` (own, not deleted) | RW while `DRAFT` | RW while `DRAFT` |
| `offerPrice` (≥ 0) | RW while `DRAFT` | RW while `DRAFT` |
| `title`, `description` | RW while `DRAFT` or `ACTIVE` | RW while `DRAFT` or `ACTIVE` |
| `startsAt`, `endsAt` (`endsAt` after `startsAt`: `400 invalid_period`) | RW while `DRAFT`; `endsAt` also while `ACTIVE` (still in the future) | same |
| `quantityLimit` (`null` = unlimited, else > 0 and not below `quantitySold`) | RW while `DRAFT` or `ACTIVE` | same |
| `quantitySold` (orders change it) | R | R |
| `status` (`DRAFT` / `ACTIVE` / `SOLD_OUT` / `EXPIRED` / `CANCELLED`) | W: `DRAFT → ACTIVE` (publish, only if it has not ended), `DRAFT` / `ACTIVE → CANCELLED` | same |
| `updatedAt` | R | - |
| delete | W (only `DRAFT`; otherwise cancel) | same |

Offer rules:
- An `ACTIVE` offer whose `endsAt` has passed is shown and treated as `EXPIRED`; one that reached its `quantityLimit` as `SOLD_OUT` (orders, phase E).
- `SOLD_OUT`, `EXPIRED` and `CANCELLED` offers are read-only (`409 offer_closed`); a change not allowed in the current status is `409 offer_locked`.

## Customer catalog (mobile, read-only)

`GET /api/mobile/v1/vendors/...`, open without signing in. Only `ACTIVE` vendors are visible; any other is `404`.

| Shown | Never shown |
|---|---|
| vendor: `name`, `description`, `logoUrl`, food type codes, `offersPickup`, `offersDelivery`, `acceptsCash`, `deliveryFee`, `minOrderAmount`, `deliveryRadiusKm` | `legalName`, `taxId`, contact phone and e-mail, `commissionRate`, `bankAccount`, `status`, approval, timestamps |
| active locations: name, kind, address, coordinates | inactive locations, vehicles, couriers |
| weekly schedule at active locations, not past `validTo` | vehicle of an entry |
| active categories; available, not deleted items in them or in none: name, description, gross price, currency, food type, allergens, image | `vatRate`, unavailable items, items of inactive categories |
| `ACTIVE` offers not ended or sold out, on visible items: title, description, regular and offer price, quantity left, start, end | drafts, cancelled, expired, sold out, `quantitySold` |

Search is by vendor name only, and the list is always by name (a client `sort` is ignored), so nothing hidden can be inferred from the order. Daily stock is not shown yet.

## Orders (`orders`, `order_items`, `order_status_history`, `pickup_codes`, `deliveries`, `payments`, `commissions`)

Vendor side of orders. Customers place orders on mobile in the next round; until then orders come from the dev seed (and the tests). The vendor handles their own orders in the partners panel (`/vendor/orders`); an `ADMIN` sees and handles every order in the admin panel (`/orders`). Orders are never deleted. Every status change is written to the order's status history (who, when, note), which is the audit trail of an order.

| Field | Admin · ADMIN (any order) | Partners · VENDOR (own orders) |
|---|---|---|
| `id`, `orderNumber`, `placedAt` | R | R |
| `userId` (customer account), `vendorId` | R | - |
| `customer` (`fullName`, `phoneNumber`: to hand over or deliver) | R | R |
| `fulfillmentType`, `locationId`, `scheduledFor`, `customerNote` | R | R |
| `items` (snapshots: name, unit price, VAT, quantity, line total, offer, note) | R | R |
| `subtotal`, `discountTotal`, `deliveryFee`, `total`, `currency` | R | R |
| `paymentMethod`, `paymentStatus` | R | R |
| `status`, `cancelReason`, `acceptedAt`, `readyAt`, `completedAt`, `cancelledAt` | RW (through the status workflow) | RW (same) |
| `history` (status changes) | R (with who changed it) | R (with who changed it) |
| `delivery` (address snapshot, courier, vehicle, status, times, failure reason) | R; courier W | R; courier W |
| `pickupCode` (`expiresAt`, `used`, `usedAt`; never the code) | R | R; W by scanning |
| `updatedAt` | R | - |

**Status workflow** (both panels; a `CLOSED` vendor reads only: `409 vendor_closed`):

| From | To |
|---|---|
| `PENDING` | `ACCEPTED`, `REJECTED` (reason) |
| `ACCEPTED` | `PREPARING`, `CANCELLED` (reason) |
| `PREPARING` | `READY`, `CANCELLED` (reason) |
| `READY` | pickup: `COMPLETED` (by scanning the pickup code, or by hand), `NO_SHOW`, `CANCELLED` (reason); delivery: `OUT_FOR_DELIVERY` (a courier must be assigned), `CANCELLED` (reason) |
| `OUT_FOR_DELIVERY` | `COMPLETED` (delivered), `CANCELLED` (reason; the delivery is marked failed with that reason) |
| `COMPLETED`, `REJECTED`, `CANCELLED`, `NO_SHOW` | – (final) |

Anything else is `409 invalid_status_transition`; `REJECTED` and `CANCELLED` without a reason are `400 reason_required`. The matching timestamp is set (`acceptedAt`, `readyAt`, `completedAt`, `cancelledAt`).

Rules:
- **Pickup code**: the customer shows a code (stored only as a hash). `POST /vendor/orders/{id}/pickup` `{ code }` on a `READY` pickup order checks it (unused, not expired) and completes the order; a wrong code is `400 invalid_pickup_code`, and after 5 wrong codes for an order `429 too_many_attempts` for 15 minutes.
- **Courier**: `PUT /vendor/orders/{id}/courier` `{ courierId, vehicleId? }` on a delivery order that is `ACCEPTED`, `PREPARING` or `READY` assigns one of the vendor's own `ACTIVE` couriers (`409 courier_inactive` otherwise) and optionally an own active vehicle (default: the courier's vehicle). Pickup orders: `409 not_a_delivery`. `OUT_FOR_DELIVERY` without a courier: `409 courier_required`. The delivery follows the order: `ASSIGNED` → `PICKED_UP` (out for delivery) → `DELIVERED` (completed) or `FAILED` (cancelled).
- **Payment on pickup** (`CASH_ON_PICKUP`, `CARD_ON_PICKUP`): completing the order records the payment as `PAID`. Online payments are not taken in this round.
- **Commission**: completing an order records the platform commission: the vendor's current `commissionRate` × (`subtotal` − `discountTotal`), rounded to 0.01. Settlement (payouts) is read-only data for analytics (phase F).
- **Stock and offer counters** (`quantityReserved`, `quantitySold`) move with customer ordering in the next round; the vendor-side workflow does not change them yet.
- Another vendor's order is `404`. ADMIN lists every order (filter by vendor, status, fulfillment, date range, order number).

## Analytics and payouts (read-only)

Computed live with SQL from orders, order items and commissions (no stored rollups). Everything is read-only. The vendor sees their own figures in the partners panel (`/vendor/analytics/...`, `/vendor/payouts`); an `ADMIN` sees the platform's, optionally for one vendor, in the admin panel (`/analytics/...`, `/payouts`).

**Period**: `from` / `to` are days in Warsaw (`yyyy-MM-dd`, inclusive); default: the last 30 days up to today. At most 366 days (`400 invalid_range`; `to` before `from` too). Orders count in the period by the day they were **placed**.

**Definitions** (the same on both panels):
- `orders`: orders placed in the period; `ordersByStatus`: how many are in each status now.
- `completedOrders`: of those, the `COMPLETED` ones. Revenue counts only these.
- `revenue` (vendor) / `gmv` (admin): sum of `total` of the completed orders (delivery fee included, discounts deducted).
- `averageOrderValue`: `revenue / completedOrders`, rounded to 0.01 (0 without completed orders).
- `commission`: sum of the platform commission recorded for those orders; `netRevenue` (vendor) = `revenue − commission`.
- `cancellationRate`: (`CANCELLED` + `REJECTED` + `NO_SHOW`) / `orders`, 0–1, rounded to 0.0001.

| Endpoint | Admin · ADMIN | Partners · VENDOR (own) |
|---|---|---|
| summary (the figures above; admin also `activeVendors`: vendors with a completed order in the period) | R, platform or `?vendorId=` | R |
| sales by `DAY` or `WEEK` (ISO weeks from Monday): `period`, `completedOrders`, `revenue` / `gmv`; empty periods included as 0 | R, platform or `?vendorId=` | R |
| top items (`?limit=`, 1–50, default 10): `menuItemId`, `itemName`, `quantity`, `revenue` (line totals of completed orders) | R, platform or `?vendorId=` | R |
| top vendors (`?limit=`): `vendorId`, `name`, `completedOrders`, `gmv`, `commission` | R | - |
| payouts (period, gross, commission, cash collected, net, status, bank reference, paid at) | R (all; filter by vendor, status) | R (own) |

Payouts are created by settlement outside this API (not in this round); the API only lists them.

## Devices (`devices`)

| Field | Admin · ADMIN | Partners · VENDOR | Mobile (own) |
|---|---|---|---|
| `id`, `platform`, `appVersion`, `lastSeenAt`, `createdAt` | R | - | R |
| `pushToken` | - | - | RW |
| register / heartbeat / delete | - | - | W (deleting a device ends its sessions) |

## Sessions (`refresh_tokens`)

| Action | Admin · ADMIN | Partners · VENDOR | Mobile |
|---|---|---|---|
| list active sessions | any user | own | own |
| revoke a session | any user | own | own |
| token value | never returned after login/refresh | | |

An ended session's access token stops working at once.

## Audit log (`audit_logs`)

| Action | Admin · ADMIN | Partners · VENDOR | Mobile |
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
- Two panels: vendors manage their own business in the partners panel; `ADMIN` / `OWNER` manage the platform (all users and vendors, approvals, audit log, analytics) in the admin panel. User management, roles, the audit log and `OWNER` approvals moved from partners to admin.
- One login per vendor (no staff accounts).
- A vendor who is also a customer uses the mobile app with the same account. The mobile app is for customers and has no management fields; vendors use it to preview their own business.
- Vendor business data is built in phases, each added to this matrix first: A vendor profile · B locations, schedule, vehicles · C couriers · D menu, allergens, stock, offers · E orders (vendor side; customer ordering on mobile is the next round) · F analytics (live SQL aggregates; this version).
- Payments in this round: cash or card on pickup only, no payment provider. Couriers are managed by their vendor; a courier app comes later.
