# Phase 3 backend hand-off — Restaurant profile endpoints

Owner: backend-engineer. Audience: architect (merge into `docs/api/openapi.yaml`).

Base path: `/api/restaurants/me` — all endpoints require JWT + `X-Restaurant-Id` resolved
to an ACTIVE membership via `StaffMembershipFilter`.

## Endpoints

| Method | Path | Request | Response | Notes |
|---|---|---|---|---|
| GET | `/api/restaurants/me` | — | `RestaurantProfileResponse` | Staff, any role. |
| PUT | `/api/restaurants/me` | `RestaurantProfileUpdateRequest` | `RestaurantProfileResponse` | OWNER/MANAGER. Audited. |
| POST | `/api/restaurants/me/logo` | multipart `file` | `RestaurantImageResponse` | OWNER/MANAGER. |
| POST | `/api/restaurants/me/cover` | multipart `file` | `RestaurantImageResponse` | OWNER/MANAGER. |
| GET | `/api/restaurants/me/opening-hours` | — | `OpeningHoursResponse` | Staff, any role. |
| PUT | `/api/restaurants/me/opening-hours` | `OpeningHoursRequest` | `OpeningHoursResponse` | OWNER/MANAGER. Replace-all semantics. |
| PUT | `/api/restaurants/me/slug` | `SlugChangeRequest` | `SlugChangeResponse` | OWNER/MANAGER. |
| POST | `/api/restaurants/me/publish` | — | `PublishResponse` | OWNER/MANAGER. |
| POST | `/api/restaurants/me/unpublish` | — | `PublishResponse` | OWNER/MANAGER. |
| GET | `/api/restaurants/me/preview` | — | `PreviewResponse` | Staff, any role. |

## DTO shapes (JSON)

### `RestaurantProfileResponse`
```
{
  "publicId": "01HZ...", "slug": "my-spot", "name": "...", "description": "...",
  "address": "...", "phone": "...", "email": "...",
  "currency": "LKR", "language": "en", "timezone": "Asia/Colombo",
  "logoUrl": "/media/01HZ.../branding/logo-01HZ...jpg?exp=...&sig=...",
  "coverUrl": "...",
  "serviceChargeEnabled": true, "serviceChargeRate": "10.00",
  "taxEnabled": true, "taxRate": "10.00", "taxLabel": "Tax",
  "maxPartiesPerTable": 4, "orderingEnabled": true, "allowOrdersWhenClosed": false,
  "published": false, "publishedAt": null,
  "status": "ACTIVE", "createdAt": "...", "updatedAt": "...", "version": 3
}
```

### `RestaurantProfileUpdateRequest`
All fields optional (null = leave unchanged). Validation:
- `currency`: ISO 4217 3-letter upper.
- `serviceChargeRate`, `taxRate`: 0.00..100.00.
- `maxPartiesPerTable`: 1..50.
- `timezone`: valid IANA zone id (validated against `ZoneId.of`).

### `RestaurantImageResponse`
```
{ "kind": "LOGO|COVER", "provider": "LOCAL|S3|AZURE_BLOB", "url": "...",
  "bytes": 12345, "contentType": "image/jpeg" }
```

### `OpeningHoursRequest` / `OpeningHoursResponse`
```
{ "days": [ { "dayOfWeek": 1..7, "opensAt": "09:00", "closesAt": "22:00",
              "crossesMidnight": false, "closed": false } ] }
```
Replace-all semantics on PUT. Multiple intervals per day allowed. `closed=true` must be the
only entry for that day and carries neither `opensAt` nor `closesAt`.

### `SlugChangeRequest` / `SlugChangeResponse`
```
{ "slug": "my-new-spot" }  →  { "slug": "my-new-spot", "previousSlug": "my-old-spot" }
```

### `PublishResponse`
```
{ "published": true, "publishedAt": "2026-11-29T...Z", "missing": [] }
```
On refusal → 422 `PUBLISH_REQUIREMENTS_NOT_MET` with `missing` populated.

### `PreviewResponse`
```
{ "profile": { ...RestaurantProfileResponse... }, "hasMenu": false,
  "notes": ["unpublished", "menu empty (feature 04)"] }
```

## Error codes (ProblemDetail `code`)

| Code | Status | When |
|---|---|---|
| `SLUG_IN_USE` | 409 | New slug already used as current slug or in slug history. |
| `SLUG_RESERVED` | 422 | New slug matches a reserved word (admin, api, www, media, public, platform, health, actuator, assets). |
| `PUBLISH_REQUIREMENTS_NOT_MET` | 422 | Publish failed; body carries `missing: [...]`. |
| `INVALID_OPENING_HOURS` | 422 | Overlap, end-before-start without `crossesMidnight`, closed-day exclusivity. |
| `VALIDATION_FAILED` | 400 | Bean-validation / slug format / unknown timezone. |
| `ROLE_INSUFFICIENT` | 403 | Non-OWNER/MANAGER attempting a mutation. |
| `TENANT_NOT_RESOLVED` | 400 | Missing `X-Restaurant-Id`. |
| `TENANT_MISMATCH` | 403 | Caller not a member of the requested restaurant. |
| `IMAGE_TOO_LARGE` | 413 | Upload > 5 MB. |
| `IMAGE_FORMAT_UNSUPPORTED` | 415 | Non-jpeg/png/webp or mismatched magic. |
| `CONCURRENT_UPDATE` | 409 | Optimistic lock failure on the restaurant row. |

## Open items
- Menu-related publish checks are intentionally stubbed; feature 04 appends them to
  `PublishService.requirements()` without changing the API.
- OpenAPI entries above are the exact contract; please add them under the existing staff
  security scheme and reuse the shared `ProblemDetail` error schema.
