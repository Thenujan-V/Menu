# 11 · Reviews, ratings & moderation
**Phase:** 9 · **SRS:** RV-01..RV-13, §3.3 step 13, §7, SA-10, SA-11, §14.4 · **Decisions:** D-10
**Depends on:** 09

## Business rules
- Only restaurants with an active **Ordering subscription** have reviews (D-13). Menu-only → review endpoints return
  `403 ORDERING_NOT_SUBSCRIBED`, and the public menu hides ratings.
- Eligibility (RV-04, D-10): the caller's customer session submitted the order. The order is **SERVED or COMPLETED**
  (got the food, or paid). The order item has
  no review yet. Within the review window (D-10). One review per **order item** (RV-05). Each item of an order can be
  reviewed independently (§7.12). Rejected/cancelled orders → not eligible (§7.2).
- Review: rating 1–5 (integer), text 0–1000 chars (plain text, stored raw, encoded at render),
  display name (optional, ≤ 40, default "Guest"), 0–4 photos (image validator).
- Publication (D-10 default): PUBLISHED immediately, then REPORTED → under moderation → PUBLISHED/REMOVED.
- Ratings (RV-06): `avg = rating_sum / rating_count` over PUBLISHED reviews only. Updated atomically in the same
  transaction as the status change. Concurrent reviews must not lose updates (§7.10).
- Restaurant response (RV-11): one public reply per review by OWNER/MANAGER, editable, audited.
- Owners **cannot** edit ratings or delete reviews (§7.5–6). They can **report** them like anyone else.
- Report (RV-12): anyone with a customer session, or any restaurant staff, can report. Reasons enum + text. Rate limited.
  A review with ≥ N reports (default 3) is auto-hidden pending moderation.
- Moderation (RV-13, SA-10/11): PLATFORM_ADMIN queue (reviews + images), actions: keep, remove review,
  remove a single photo. Each action is **audited** with a reason.
- Edit (§7.4): per D-10. An edit replaces text/rating and recalculates the aggregate atomically.
- Archived items keep their reviews linked to the order item snapshot (§7.8).
- Anti-fake (§7.11): only verified purchases can review, rate limits per IP and session, and the order must have been
  accepted by staff (cashier verification = proof of presence).
- Helpful votes (RV-10, Could): out of MVP unless time allows.

## API
`GET /api/public/orders/{id}/reviewable-items` · `POST /api/public/reviews` (multipart) ·
`PUT /api/public/reviews/{id}` · `GET /api/public/food-items/{id}/reviews?sort=&rating=` ·
`POST /api/public/reviews/{id}/report` · `POST /api/reviews/{id}/report` · `POST /api/reviews/{id}/response` ·
`GET /api/reviews` (restaurant view) · `GET /api/admin/moderation` · `POST /api/admin/moderation/{id}/decision`

## Acceptance criteria (§14.4)
- AC1 An item on a SERVED order → review allowed. A COMPLETED order → allowed. READY/PREPARING → 403 `NOT_ELIGIBLE`.
  An eligible item → review created. The aggregate updates.
- AC2 An item never ordered by this customer session (or another session's order) → 403 `NOT_ELIGIBLE`.
- AC3 A cancelled/rejected order → 403. A duplicate review on the same order item → 409 (also under 10 parallel requests).
- AC4 An oversized or invalid image → 422. No partial review is saved.
- AC5 20 concurrent reviews on one food item → `rating_count = 20`, the sum is correct.
- AC6 Removing a review via moderation → excluded from avg/count. Audit row written.
- AC7 An owner trying to delete a review or change a rating → no such endpoint, or 403.
- AC8 Report → auto-hide at the threshold → appears in the admin queue.
