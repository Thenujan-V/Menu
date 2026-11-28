# 05 · Tables & QR codes
**Phase:** 4 · **SRS:** QR-01..QR-09, §5.2, §5.10, §5.11 · **Decisions:** D-05, D-06 · **Depends on:** 03

## Business rules
- Table: label (unique per restaurant, e.g. "05", "3A"), optional capacity, status ACTIVE/INACTIVE,
  archived_at. One table has one QR, and it can host several parties (3A, 3B…) at once. See feature 06 and D-05.
- QR token: 128-bit+ `SecureRandom`, base64url. Store the **hash** (SHA-256) plus a short non-secret prefix
  for support lookups. Exactly one ACTIVE token per table.
- QR URL (D-06): `{PUBLIC_BASE_URL}/t/{token}`.
- QR image (QR-05): ZXing PNG and SVG, error correction M, quiet zone, with optional restaurant name +
  table label rendered below (PNG). Download one, or all as a ZIP / printable PDF (QR-06).
- Regenerate (QR-07, §5.10): the old token becomes REVOKED (kept for "invalid QR" messages), a new token is
  issued, and the live dining session and orders are untouched. Customer sessions created from the old token keep working
  for the current dining session, with no extra privileges.
- Resolve (QR-08): `GET /api/public/qr/{token}/resolve` → restaurant public info + table label +
  ordering availability (Ordering subscription active? D-13). Error responses per §5.11, with uniform timing and no detail that helps enumeration.

| Condition | Response code |
|---|---|
| Unknown token | `404 QR_INVALID` |
| Revoked token | `410 QR_REPLACED` |
| Table inactive or archived | `423 TABLE_UNAVAILABLE` |
| Restaurant suspended | `423 RESTAURANT_UNAVAILABLE` (ordering disabled; menu not shown) |
| Restaurant unpublished | `404 QR_INVALID` (do not leak existence) |

## API
`POST/GET /api/tables` · `PUT/PATCH /api/tables/{id}` · `POST /api/tables/{id}/qr/regenerate` ·
`GET /api/tables/{id}/qr.png|.svg` · `GET /api/tables/qr-sheet.pdf` · `GET /api/public/qr/{token}/resolve`

## Acceptance criteria
- AC1 (QR-04) 10,000 generated tokens: all unique, ≥ 22 base64url chars, raw tokens never stored.
- AC2 (QR-07) After regeneration, the old token → 410, the new token resolves, and the existing live session is still ACTIVE.
- AC3 (QR-03) Deactivating a table → its token returns 423 and no new dining session can start.
- AC4 Each row of the §5.11 table above has a test.
- AC5 Tenant: B can't regenerate or download A's QR codes.
- AC6 The resolve endpoint is rate limited per IP.
