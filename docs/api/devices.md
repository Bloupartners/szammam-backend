# Devices API — `DeviceController`

Conventions and error format: [README.md](README.md)

A device is one app install (Android, iOS) or browser (web) of a user, with its push-notification token. A login session can be bound to a device (see [auth.md](auth.md)).

| Method | Path | Success | Purpose |
|---|---|---|---|
| POST | `/api/v1/users/{userId}/devices` | 201 | Register a device for a user |
| GET | `/api/v1/users/{userId}/devices` | 200 | List a user's devices |
| GET | `/api/v1/devices/{id}` | 200 | Get one device |
| PATCH | `/api/v1/devices/{id}` | 200 | Update push token / app version (also a heartbeat) |
| DELETE | `/api/v1/devices/{id}` | 204 | Remove a device and its sessions |

## Types

```ts
export type DevicePlatform = 'ANDROID' | 'IOS' | 'WEB';

export interface DeviceResponse {
  id: UUID;
  userId: UUID;
  platform: DevicePlatform;
  pushToken: string | null;
  appVersion: string | null;
  lastSeenAt: IsoDateTime | null;
  createdAt: IsoDateTime;
}

export interface RegisterDeviceRequest {
  platform: DevicePlatform;
  pushToken?: string;
  appVersion?: string;
}

export interface UpdateDeviceRequest {
  pushToken?: string;
  appVersion?: string;
}
```

---

## POST `/api/v1/users/{userId}/devices`

Registers a device and sets `lastSeenAt` to now.

If `pushToken` is already known (same install, e.g. another user logs in on the same phone), the **existing** device is moved to this user and updated instead of creating a duplicate — the response then has the existing `id`. Still `201`.

| Field | Type | Required | Rules |
|---|---|---|---|
| `platform` | `DevicePlatform` | yes | |
| `pushToken` | string | no | 1–255 chars; unique across all devices |
| `appVersion` | string | no | ≤ 20 chars, e.g. `"1.2.0"` |

```http
POST /api/v1/users/01a1f480-77e3-7d66-b597-d566eb872168/devices
Content-Type: application/json

{ "platform": "ANDROID", "pushToken": "fcm-token-abc", "appVersion": "1.2.0" }
```

**201 Created** — header `Location: /api/v1/devices/{id}`

```json
{
  "id": "01a1f481-0a2b-7c3d-9e4f-5a6b7c8d9e0f",
  "userId": "01a1f480-77e3-7d66-b597-d566eb872168",
  "platform": "ANDROID",
  "pushToken": "fcm-token-abc",
  "appVersion": "1.2.0",
  "lastSeenAt": "2026-11-19T16:00:00.000000Z",
  "createdAt": "2026-11-19T16:00:00.000000Z"
}
```

| Status | `code` | When |
|---|---|---|
| 400 | `validation_failed` | Missing `platform`, field too long |
| 404 | `not_found` | Unknown user |

---

## GET `/api/v1/users/{userId}/devices`

Newest first. Not paged.

**200 OK** — `DeviceResponse[]`

| Status | `code` | When |
|---|---|---|
| 404 | `not_found` | Unknown user |

---

## GET `/api/v1/devices/{id}`

**200 OK** — `DeviceResponse`

| Status | `code` | When |
|---|---|---|
| 404 | `not_found` | Unknown device |

---

## PATCH `/api/v1/devices/{id}`

Partial update. Every call also sets `lastSeenAt` to now, so an empty body `{}` works as a heartbeat (e.g. on app start).

| Field | Type | Rules |
|---|---|---|
| `pushToken` | string | 1–255 chars; must not belong to another device |
| `appVersion` | string | ≤ 20 chars |

```http
PATCH /api/v1/devices/01a1f481-0a2b-7c3d-9e4f-5a6b7c8d9e0f
Content-Type: application/json

{ "pushToken": "fcm-token-new", "appVersion": "1.3.0" }
```

**200 OK** — updated `DeviceResponse`

| Status | `code` | When |
|---|---|---|
| 400 | `validation_failed` | Field too long / empty token |
| 404 | `not_found` | Unknown device |
| 409 | `push_token_taken` | Token belongs to another device |

---

## DELETE `/api/v1/devices/{id}`

Removes the device (e.g. on logout from that device). **Sessions bound to it are deleted too**: their refresh tokens stop working at once, so the client should clear its stored token. Sessions without a `deviceId` are not affected.

**204 No Content**

| Status | `code` | When |
|---|---|---|
| 404 | `not_found` | Unknown device |
