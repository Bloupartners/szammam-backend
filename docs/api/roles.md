# Roles API — `RoleController`

Base path: `/api/v1/roles` · Conventions and error format: [README.md](README.md)

| Method | Path | Success | Purpose |
|---|---|---|---|
| GET | `/api/v1/roles` | 200 | List the role dictionary |

Roles are rows in the database, not a hard-coded enum, so new roles can appear without a frontend release. Use this list to fill role pickers. To grant or revoke a role on a user, see [users.md](users.md#put-apiv1usersidrolesrolecode).

## Types

```ts
export interface RoleResponse {
  id: number;
  code: string;   // "ADMIN" | "VENDOR" | "COURIER" | "CUSTOMER" today
  name: string;   // display name
}
```

---

## GET `/api/v1/roles`

Ordered by `id`.

**200 OK** — `RoleResponse[]`

```json
[
  { "id": 1, "code": "ADMIN",    "name": "Administrator" },
  { "id": 2, "code": "VENDOR",   "name": "Vendor" },
  { "id": 3, "code": "COURIER",  "name": "Courier" },
  { "id": 4, "code": "CUSTOMER", "name": "Customer" }
]
```

No error responses beyond the generic ones.
