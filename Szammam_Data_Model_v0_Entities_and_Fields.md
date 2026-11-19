# Szammam – Data Model v0: Entities & Fields

**Date:** Nov 18, 2026  
**Author:** Andrii Synytsia

## Conventions

Every field is mandatory (`NOT NULL`) unless marked optional. Audit timestamps are part of the model, with the following rules:

| Topic | Rule in v0 |
|---|---|
| Primary key, business tables | UUID. Safe to expose in the web and mobile API. |
| Primary key, dictionaries | Small integer (roles, allergens, food_types). |
| Primary key, audit_logs | Big integer, auto-increment (high write volume). |
| Junction tables (n..m) | Composite primary key made of the two foreign keys. |
| Conceptual types | UUID, Text (short / long), Integer, Decimal (money, rates), Boolean, Timestamp (with time zone), Date, Time, Enum, JSON, IP address. |
| Money | Decimal(10,2), plus a 3-letter currency code (PLN). Payout totals use Decimal(12,2). |
| `created_at` | Required on every table except pure dictionaries and pure junction tables. Set by the database. |
| `updated_at` | Required on every table whose rows change after insert. |
| `deleted_at` | Soft delete on users, vendors, couriers, menu_items and user_locations. Orders are never deleted. |
| Who did it | Columns like `granted_by`, `approved_by`, `changed_by`, `scanned_by` and `requested_by` point to users. Full change history lives in `audit_logs`. There is no generic `created_by` / `updated_by` column. |
| Snapshots | `order_items` keeps item name, price and VAT. `deliveries` keeps the address. History stays correct after menu or address edits. |

## Entity list

All 36 entities, grouped by module. The audit column lists timestamps each entity has in the ERD today: C = `created_at`, U = `updated_at`, D = `deleted_at`. A `!` marks an entity that should get `updated_at` under the rule above.

| # | Entity | Module | Purpose | Tier | Audit (ERD today) |
|---:|---|---|---|---:|---|
| 1 | users | Identity & access | Every account: customer, vendor, courier, admin | 1 | CUD |
| 2 | roles | Identity & access | Role dictionary: ADMIN, VENDOR, COURIER, CUSTOMER | 1 | none (dictionary) |
| 3 | user_roles | Identity & access | Links users to roles (n..m) | 1 | `granted_at` |
| 4 | otp_codes | Identity & access | One-time SMS codes for login and phone verification | 1 | C ! (attempts changes) |
| 5 | devices | Identity & access | Mobile and web devices, push tokens | 1 | C ! |
| 6 | refresh_tokens | Identity & access | Sessions (refresh tokens), revocable | 1 | C |
| 7 | audit_logs | Notifications & audit | Who changed what, with old and new values | 1 | C |
| 8 | user_locations | Customer profile | A customer's saved addresses | 2 | CUD |
| 9 | user_availability | Customer profile | When and where a customer can receive food | 2 | none ! |
| 10 | allergens | Customer profile | Allergen dictionary (EN/PL names) | 2 | none (dictionary) |
| 11 | user_allergens | Customer profile | A customer's allergens (n..m) | 2 | C |
| 12 | food_types | Customer profile | Cuisine / food type dictionary | 2 | none (dictionary) |
| 13 | user_food_types | Customer profile | A customer's preferred food types (n..m) | 2 | C |
| 14 | vendors | Vendor | Vendor business profile (one account = one vendor) | 2 | CUD |
| 15 | vendor_food_types | Vendor | Food types a vendor serves (n..m) | 2 | none |
| 16 | vendor_locations | Vendor | Fixed points and route stops | 2 | CU |
| 17 | vendor_schedules | Vendor | Weekly timetable: where and when | 2 | none ! |
| 18 | vehicles | Vendor | Carts, bikes, cars, food trucks | 2 | C ! |
| 19 | couriers | Vendor | A vendor's couriers, each with their own account | 2 | CUD |
| 20 | menu_categories | Catalog | Menu sections per vendor | 2 | none ! |
| 21 | menu_items | Catalog | Dishes and products with price and VAT | 2 | CUD |
| 22 | menu_item_allergens | Catalog | Allergens in a menu item (n..m) | 2 | none |
| 23 | stock_levels | Catalog | Daily stock per item and location | 2 | U ! (no C) |
| 24 | offers | Catalog | Time-limited deals on a menu item | 2 | CU |
| 25 | carts | Orders | A customer's open cart at one vendor | 2 | CU |
| 26 | cart_items | Orders | Lines in a cart | 2 | C ! |
| 27 | orders | Orders | Placed orders with totals and status | 2 | CU |
| 28 | order_items | Orders | Order lines with name, price and VAT snapshots | 2 | none ! (no C) |
| 29 | order_status_history | Orders | Every status change of an order | 2 | C |
| 30 | pickup_codes | Orders | Pickup code the vendor scans | 2 | C |
| 31 | deliveries | Orders | Delivery run: courier, address, timestamps | 2 | CU |
| 32 | payments | Payments & settlement | Payment attempts with the provider | 2 | CU |
| 33 | refunds | Payments & settlement | Refunds on a payment | 2 | C ! |
| 34 | commissions | Payments & settlement | Platform commission per order | 2 | C |
| 35 | payouts | Payments & settlement | Periodic payout to a vendor | 2 | C ! |
| 36 | notifications | Notifications & audit | Push, SMS, email and in-app messages | 2 | C |

## Core entities (tier 1)

These 7 entities get built in Sprint 0. Fields are listed in full. `Opt` = optional (nullable), `UQ` = unique.

### `users`

| Field | Type | Req. | Notes |
|---|---|---|---|
| id | UUID | PK | |
| full_name | Text (120) | Yes | |
| phone_number | Text (20) | Yes, UQ | Login identifier in the mobile app |
| email | Text (255) | Opt, UQ | Needed for the web panel |
| phone_verified_at | Timestamp | Opt | Set once the OTP is confirmed |
| password_hash | Text (255) | Opt | Web panel users only (admin, vendor) |
| status | Enum `user_status` | Yes | pending, active, blocked |
| locale | Text (5) | Yes | e.g. pl, en |
| last_login_at | Timestamp | Opt | |
| created_at, updated_at | Timestamp | Yes | Audit |
| deleted_at | Timestamp | Opt | Soft delete |

### `roles`

| Field | Type | Req. | Notes |
|---|---|---|---|
| id | Small integer | PK | |
| code | Text (30) | Yes, UQ | ADMIN, VENDOR, COURIER, CUSTOMER |
| name | Text (60) | Yes | Display name |

### `user_roles` (users n..m roles)

| Field | Type | Req. | Notes |
|---|---|---|---|
| user_id | UUID | PK, FK → users | |
| role_id | Small integer | PK, FK → roles | |
| granted_by | UUID | Opt, FK → users | Admin who granted the role |
| granted_at | Timestamp | Yes | Acts as created_at |

### `otp_codes`

| Field | Type | Req. | Notes |
|---|---|---|---|
| id | UUID | PK | |
| user_id | UUID | Opt, FK → users | Empty before sign-up |
| phone_number | Text (20) | Yes | |
| code_hash | Text (255) | Yes | The code is never stored in plain text |
| purpose | Enum `otp_purpose` | Yes | login, phone_verification, phone_change |
| attempts | Small integer | Yes | Default 0 |
| expires_at | Timestamp | Yes | |
| used_at | Timestamp | Opt | |
| created_at | Timestamp | Yes | Audit |

### `devices`

| Field | Type | Req. | Notes |
|---|---|---|---|
| id | UUID | PK | |
| user_id | UUID | FK → users | |
| platform | Enum `device_platform` | Yes | android, ios, web |
| push_token | Text (255) | Opt, UQ | |
| app_version | Text (20) | Opt | |
| last_seen_at | Timestamp | Opt | |
| created_at | Timestamp | Yes | Proposed: add `updated_at` |

### `refresh_tokens`

| Field | Type | Req. | Notes |
|---|---|---|---|
| id | UUID | PK | |
| user_id | UUID | FK → users | |
| device_id | UUID | Opt, FK → devices | |
| token_hash | Text (255) | Yes, UQ | |
| expires_at | Timestamp | Yes | |
| revoked_at | Timestamp | Opt | |
| created_at | Timestamp | Yes | Audit |

### `audit_logs`

| Field | Type | Req. | Notes |
|---|---|---|---|
| id | Big integer | PK | |
| actor_user_id | UUID | Opt, FK → users | Empty for system actions |
| action | Text (50) | Yes | e.g. create, update, delete, login |
| entity_type | Text (50) | Yes | Table name |
| entity_id | Text (40) | Yes | Text, so it holds both UUID and integer keys |
| old_values, new_values | JSON | Opt | |
| ip_address | IP address | Opt | |
| user_agent | Text (255) | Opt | |
| created_at | Timestamp | Yes | Append-only, never updated |

## Other entities (tier 2)

These entities are modelled for ERD v0 and built in later sprints. Audit timestamps are omitted here; the entity list shows them. Types: `T` = Text(n), `Dec` = Decimal, `TS` = Timestamp, `Bool` = Boolean.

| Entity | PK | Mandatory fields (type) | Optional fields |
|---|---|---|---|
| user_locations | id UUID | user_id FK, label T60, address_line T255, city T100, postal_code T10, is_default Bool | latitude, longitude Dec(9,6) |
| user_availability | id UUID | user_id FK, weekday Int 1–7, start_time Time, end_time Time | user_location_id FK |
| allergens | id SmallInt | code T30 UQ, name_en T60, name_pl T60, sort_order SmallInt, is_active Bool | icon_key T60 |
| user_allergens | (user_id, allergen_id) | both FKs | |
| food_types | id SmallInt | code T30 UQ, name_en T60, name_pl T60, sort_order SmallInt, is_active Bool | icon_key T60 |
| user_food_types | (user_id, food_type_id) | both FKs | |
| vendors | id UUID | user_id FK UQ, name T120, contact_phone T20, status Enum, offers_pickup Bool, offers_delivery Bool, accepts_cash Bool, delivery_fee Dec(10,2), min_order_amount Dec(10,2), commission_rate Dec(5,2) | legal_name, tax_id (NIP) UQ, description, logo_url, contact_email, delivery_radius_km Dec(4,1), bank_account (IBAN), approved_by FK, approved_at |
| vendor_food_types | (vendor_id, food_type_id) | both FKs | |
| vendor_locations | id UUID | vendor_id FK, name T120, kind Enum, address_line, city, postal_code, is_active Bool | latitude, longitude |
| vendor_schedules | id UUID | vendor_id FK, vendor_location_id FK, weekday Int 1–7, start_time Time, end_time Time | vehicle_id FK, valid_from Date, valid_to Date |
| vehicles | id UUID | vendor_id FK, type Enum, name T80, is_active Bool | registration_no T15 |
| couriers | id UUID | user_id FK UQ, vendor_id FK, status Enum, is_available Bool | vehicle_id FK |
| menu_categories | id UUID | vendor_id FK, name T80, sort_order SmallInt, is_active Bool | |
| menu_items | id UUID | vendor_id FK, name T120, price Dec(10,2), currency Char(3), vat_rate Dec(4,2), is_available Bool | category_id FK, food_type_id FK, description, image_url |
| menu_item_allergens | (menu_item_id, allergen_id) | both FKs | |
| stock_levels | id UUID | menu_item_id FK, stock_date Date, quantity_total Int, quantity_reserved Int, quantity_sold Int; UQ (item, location, date) | vendor_location_id FK |
| offers | id UUID | vendor_id FK, menu_item_id FK, title T120, offer_price Dec(10,2), quantity_sold Int, starts_at TS, ends_at TS, status Enum | description, quantity_limit Int |
| carts | id UUID | user_id FK, vendor_id FK, status Enum | expires_at TS |
| cart_items | id UUID | cart_id FK, menu_item_id FK, quantity Int | offer_id FK, note T255 |
| orders | id UUID | order_number T20 UQ, user_id FK, vendor_id FK, fulfillment_type Enum, status Enum, payment_method Enum, payment_status Enum, subtotal, discount_total, delivery_fee, total Dec(10,2), currency Char(3), placed_at TS | cart_id FK UQ, vendor_location_id FK, user_location_id FK, scheduled_for, customer_note, cancel_reason, accepted_at, ready_at, completed_at, cancelled_at |
| order_items | id UUID | order_id FK, menu_item_id FK, item_name (snapshot) T120, unit_price Dec(10,2), vat_rate Dec(4,2), quantity Int, line_total Dec(10,2) | offer_id FK, note |
| order_status_history | id UUID | order_id FK, to_status Enum | from_status, changed_by FK, note |
| pickup_codes | id UUID | order_id FK UQ, code_hash T255, expires_at TS | used_at, scanned_by FK |
| deliveries | id UUID | order_id FK UQ, status Enum, address_line, city, postal_code (snapshot) | courier_id FK, vehicle_id FK, latitude, longitude, assigned_at, picked_up_at, delivered_at, failure_reason |
| payments | id UUID | order_id FK, method Enum, amount Dec(10,2), currency Char(3), status Enum | provider T30, provider_payment_id T100 UQ, paid_at, failure_reason |
| refunds | id UUID | payment_id FK, amount Dec(10,2), reason T255, status Enum | provider_refund_id, requested_by FK, processed_at |
| commissions | id UUID | order_id FK UQ, vendor_id FK, rate Dec(5,2), base_amount Dec(10,2), amount Dec(10,2) | payout_id FK |
| payouts | id UUID | vendor_id FK, period_start Date, period_end Date, gross_amount, commission_amount, cash_collected, net_amount Dec(12,2), status Enum | bank_reference T100, paid_at |
| notifications | id UUID | user_id FK, type T50, channel Enum, title T150, body Text | order_id FK, data JSON, sent_at, read_at |

## Relationships

The model has 5 many-to-many relationships, 6 optional one-to-one relationships, and the rest one-to-many. Every n..m goes through a junction table with a composite key. `0..1` means the foreign key is optional.

### Many-to-many (via junction table)

| Relationship | Junction table |
|---|---|
| users n..m roles | user_roles |
| users n..m allergens | user_allergens |
| users n..m food_types | user_food_types |
| vendors n..m food_types | vendor_food_types |
| menu_items n..m allergens | menu_item_allergens |

### One-to-one (unique foreign key)

| Parent | Child | Meaning |
|---|---|---|
| users | vendors | A user owns at most one vendor |
| users | couriers | A user is at most one courier |
| carts | orders | A cart becomes at most one order |
| orders | pickup_codes | One pickup code per order |
| orders | deliveries | One delivery per order |
| orders | commissions | One commission record per order |

### One-to-many

| Parent (1) | Children (n) |
|---|---|
| users | otp_codes (0..1), devices, refresh_tokens, user_locations, user_availability, carts, orders, notifications, audit_logs (0..1) |
| devices | refresh_tokens (0..1) |
| user_locations | user_availability (0..1), orders (0..1) |
| vendors | vendor_locations, vendor_schedules, vehicles, couriers, menu_categories, menu_items, offers, carts, orders, commissions, payouts |
| vendor_locations | vendor_schedules, stock_levels (0..1), orders (0..1) |
| vehicles | vendor_schedules (0..1), couriers (0..1), deliveries (0..1) |
| couriers | deliveries (0..1) |
| menu_categories | menu_items (0..1) |
| food_types | menu_items (0..1) |
| menu_items | stock_levels, offers, cart_items, order_items |
| offers | cart_items (0..1), order_items (0..1) |
| carts | cart_items |
| orders | order_items, order_status_history, payments, notifications (0..1) |
| payments | refunds |
| payouts | commissions (0..1) |

## Enums

The model uses 17 enums, implemented as PostgreSQL enum types or CHECK constraints. Sprint 0 needs the first three.

| Enum | Values | Used in |
|---|---|---|
| user_status | pending, active, blocked | users |
| otp_purpose | login, phone_verification, phone_change | otp_codes |
| device_platform | android, ios, web | devices |
| vendor_status | pending_review, active, paused, suspended, closed | vendors |
| location_kind | fixed_point, route_stop | vendor_locations |
| vehicle_type | cart, bike, car, van, food_truck | vehicles |
| courier_status | active, inactive | couriers |
| offer_status | draft, active, sold_out, expired, cancelled | offers |
| cart_status | open, converted, abandoned | carts |
| fulfillment_type | pickup, delivery | orders |
| order_status | pending, accepted, rejected, preparing, ready, out_for_delivery, completed, cancelled, no_show | orders, order_status_history |
| payment_method | online_blik, online_card, online_transfer, cash_on_pickup, card_on_pickup | orders, payments |
| payment_status | unpaid, pending, paid, failed, refunded, partially_refunded | orders, payments |
| delivery_status | pending, assigned, picked_up, delivered, failed | deliveries |
| refund_status | requested, approved, processed, rejected | refunds |
| payout_status | pending, processing, paid, failed | payouts |
| notification_channel | push, sms, email, in_app | notifications |

Role codes (`ADMIN`, `VENDOR`, `COURIER`, `CUSTOMER`) are rows in the `roles` table, not an enum, so a new role does not need a migration.
