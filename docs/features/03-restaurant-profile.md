# 03 · Restaurant profile & branding
**Phase:** 3 · **SRS:** RE-01..RE-10, §3.2 · **Decisions:** D-06, D-08, D-17, D-24 · **Depends on:** 02

## Business rules
- Profile: name, description, logo, cover, contact phone/email, address, timezone (default Asia/Colombo),
  currency (default LKR), language (one, default `en`), opening hours (per weekday, multiple ranges,
  closed days), service charge (enabled flag + rate, default ON, 10%), tax (enabled flag + rate + label,
  default ON, 10%, "Tax"). The two are separate and independently switchable (D-08), `ordering_enabled`, `allow_orders_when_closed`.
- Slug (RE-09): lowercase, `[a-z0-9-]{3,60}`, unique platform-wide, reserved words blocked (`admin`, `api`, …).
  Changing it stores the old slug in `restaurant_slug_history` (old → redirect). QR codes are not affected (D-06).
- Publish (RE-10): only when the profile is complete + at least 1 active category with at least 1 available item.
  Otherwise `422 PUBLISH_REQUIREMENTS_NOT_MET` with a list of what's missing. Unpublished → the public menu is not exposed (404).
- Rates: 0–100, 2 dp. Only OWNER/MANAGER can change them, and changes are audited. Turning a charge off removes it from
  new quotes/bills immediately. Changing a rate never affects existing orders (snapshots).
- Owner/manager can preview the menu while unpublished (staff-authenticated preview endpoint).

## API
`GET/PUT /api/restaurants/me` · `POST /api/restaurants/me/logo` · `POST /api/restaurants/me/cover` ·
`PUT /api/restaurants/me/opening-hours` · `PUT /api/restaurants/me/slug` · `POST /api/restaurants/me/publish` ·
`POST /api/restaurants/me/unpublish` · `GET /api/restaurants/me/preview`

## Acceptance criteria
- AC1 (RE-02) Only OWNER/MANAGER can update. Changes are audited (who, what changed).
- AC2 (RE-03/04) Logo/cover go through the image validator. Replacing one deletes the old object asynchronously.
- AC3 (RE-09) Duplicate or reserved slug → 409/422. An old slug resolves (301 or redirect DTO) to the new one.
- AC4 (RE-10) Publish fails with the exact list of missing requirements. Unpublished slug → 404 on the public API.
- AC5 (RE-05) Opening hours are validated (no overlaps, end > start, or a range across midnight marked explicitly).
- AC7 (RE-08) Turn service charge off and keep tax on → the next quote has no service charge line and tax is 10% of subtotal.
  Orders placed before the change keep their original charges.
- AC6 Restaurant B can't read or modify Restaurant A's profile (tenant test).
