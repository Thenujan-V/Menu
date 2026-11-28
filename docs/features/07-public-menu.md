# 07 · Public customer menu API
**Phase:** 5 · **SRS:** CU-01..CU-15, §3.3 steps 4–5, §9 performance · **Decisions:** D-06 · **Depends on:** 04, 05

## Business rules
- Open via QR (after join) or the restaurant URL (`/api/public/restaurants/{slug}`). URL-only visitors can
  browse but **can't order** (no table). Default: show the menu with ordering disabled.
- Menu payload (one call, cached): restaurant info + open/closed now + categories (ordered) + items
  (summary: name, short description, primary image thumbnail URL, price/"from" price, rating avg + count,
  dietary labels, allergens, available, featured, best-seller).
- Item detail: all images, ingredients, allergens, spice, portion, prep time, variants, add-on groups,
  rating, and the first page of published reviews + customer photos.
- Search (CU-07): by name/description/ingredient, case- and accent-insensitive, within one restaurant.
  Filter (CU-08): category, dietary label, exclude allergens, price range, available only.
- Recommendations (CU-13, Should): MVP = featured + most ordered in the last 30 days. No AI.
- Unavailable items are shown, marked unavailable and not orderable (CU-14). Archived items are hidden.
- Caching: Redis key `menu:{restaurantId}:v{menuVersion}`, TTL 10 min, evicted on any menu or profile change.
  Ratings can be up to 60 s stale. **Never** used for order pricing.
- Ratings/reviews are hidden for restaurants without an active Ordering subscription (D-13).
- Image URLs (built from the storage key per D-17): CDN/public URLs with size variants (thumb 400px, full 1200px), generated at upload.

## API
`GET /api/public/restaurants/{slug}` · `GET /api/public/restaurants/{slug}/menu` ·
`GET /api/public/food-items/{publicId}` · `GET /api/public/restaurants/{slug}/search?q=&filters`

## Acceptance criteria
- AC1 (CU-02) An unpublished or suspended restaurant → 404 / `423 RESTAURANT_UNAVAILABLE`.
- AC2 (CU-14) An unavailable item is in the payload with `available=false`. An archived item is absent.
- AC3 (CU-07) Search "kottu" finds "Chicken Kottu". The search never returns another restaurant's items.
- AC4 (CU-09/10) Rating avg + count exclude removed or invalid reviews. Only published reviews are listed.
- AC5 Cache: an update to item price → the next menu call shows the new price (eviction works).
- AC6 Performance: menu endpoint p95 < 500 ms with 200 items and 50 concurrent users in a local load test (k6/Gatling script in `docs/qa/`).
- AC7 The response contains no internal IDs, cost data, or staff info.
