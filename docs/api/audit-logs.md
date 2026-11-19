# Audit Logs API — `AuditLogController`

Base path: `/api/v1/audit-logs` · Conventions and error format: [README.md](README.md)

Read-only, append-only history of changes — intended for the admin panel.

| Method | Path | Success | Purpose |
|---|---|---|---|
| GET | `/api/v1/audit-logs` | 200 | Search the audit trail (paged) |

## Types

```ts
export type AuditAction = 'create' | 'update' | 'delete' | 'grant_role' | 'revoke_role';

export interface AuditLogResponse {
  id: number;
  actorUserId: UUID | null;         // null = system / unauthenticated action
  action: AuditAction | string;     // more actions will be added
  entityType: string;               // table name, e.g. "users"
  entityId: string;                 // UUID or number as text
  oldValues: Record<string, unknown> | null;
  newValues: Record<string, unknown> | null;
  ipAddress: string | null;
  userAgent: string | null;
  createdAt: IsoDateTime;
}
```

## What is logged today

| Action | `entityType` | `entityId` | `oldValues` / `newValues` |
|---|---|---|---|
| `create` | `users` | user id | `null` / user snapshot |
| `update` | `users` | user id | snapshot before / after |
| `delete` | `users` | user id | snapshot before / `null` |
| `grant_role` | `users` | user id | `null` / `{ "role": "VENDOR" }` (`actorUserId` = `grantedBy`) |
| `revoke_role` | `users` | user id | `{ "role": "VENDOR" }` / `null` |

User snapshot fields: `fullName`, `phoneNumber`, `email`, `status`, `locale`, `phoneVerified`. Note `status` here is the **database** value in lower case (`"pending"`, `"active"`, `"blocked"`), unlike the rest of the API.

---

## GET `/api/v1/audit-logs`

All filters are optional and combined with AND.

| Query param | Default | Notes |
|---|---|---|
| `entityType` | — | e.g. `users` |
| `entityId` | — | e.g. a user id — combine with `entityType` for one record's history |
| `actorUserId` | — | UUID of who made the change |
| `page` | `0` | |
| `size` | `50` | |
| `sort` | `id,desc` | Newest first |

```http
GET /api/v1/audit-logs?entityType=users&entityId=01a1f480-77e3-7d66-b597-d566eb872168
```

**200 OK** — `PageResponse<AuditLogResponse>`

```json
{
  "content": [
    {
      "id": 12,
      "actorUserId": null,
      "action": "update",
      "entityType": "users",
      "entityId": "01a1f480-77e3-7d66-b597-d566eb872168",
      "oldValues": { "fullName": "Anna Nowak", "phoneNumber": "+48123456789", "email": null, "status": "pending", "locale": "pl", "phoneVerified": false },
      "newValues": { "fullName": "Anna Kowalska", "phoneNumber": "+48123456789", "email": null, "status": "active", "locale": "pl", "phoneVerified": false },
      "ipAddress": "127.0.0.1",
      "userAgent": "Mozilla/5.0 ...",
      "createdAt": "2026-11-19T16:05:00.000000Z"
    },
    {
      "id": 11,
      "actorUserId": null,
      "action": "create",
      "entityType": "users",
      "entityId": "01a1f480-77e3-7d66-b597-d566eb872168",
      "oldValues": null,
      "newValues": { "fullName": "Anna Nowak", "phoneNumber": "+48123456789", "email": null, "status": "pending", "locale": "pl", "phoneVerified": false },
      "ipAddress": "127.0.0.1",
      "userAgent": "Mozilla/5.0 ...",
      "createdAt": "2026-11-19T15:50:22.418734Z"
    }
  ],
  "page": 0,
  "size": 50,
  "totalElements": 2,
  "totalPages": 1
}
```

| Status | When |
|---|---|
| 400 | `actorUserId` is not a valid UUID |
