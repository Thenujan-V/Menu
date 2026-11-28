# 04 · Menu & food management
**Phase:** 3 · **SRS:** ME-01..ME-19, §3.2 steps 5–6, §8.3 · **Decisions:** D-17 · **Depends on:** 02, 03

## Business rules
- **Category:** name, description, display_order, active. Delete (ME-03): only if it has no
  non-archived items. Otherwise `409 CATEGORY_NOT_EMPTY`. Reorder (ME-04) takes the full ordered ID list in one call.
- **Food item:** category, name, description, base price (> 0), images (1..10, ordered, one primary),
  ingredients, allergens, dietary labels (vegetarian, vegan, halal, gluten-free, …), spice level
  (0–5), portion size text, preparation time (min), available flag, featured, best-seller flag
  (manual in the MVP; ME-17), display order.
- **Variants (ME-13):** e.g. Regular/Large, with absolute price or price delta (**default: absolute price**).
  If variants exist, exactly one is the default and the customer must pick one.
- **Add-on groups (ME-14):** name, min/max selections, required flag. Add-ons have name, price ≥ 0, available.
  Groups can be shared across items (many-to-many).
- **Allergens:** a platform-wide master list (seeded: the 14 common EU allergens) + restaurant custom ones.
  **Ingredients:** per restaurant.
- **Archive, not delete (ME-07):** items referenced by orders or reviews are archived (hidden from the menu,
  kept for history). Items never referenced may be hard-deleted.
- **Availability (ME-15):** toggling is instant and must evict the public menu cache.
- Every write evicts the restaurant's public menu cache after commit.
- Search/filter (ME-19) for staff: by name, category, availability, featured. Paginated.

## API
CRUD under `/api/categories`, `/api/food-items`, `/api/food-items/{id}/images`,
`/api/food-items/{id}/variants`, `/api/addon-groups`, `/api/ingredients`, `/api/allergens`.
`PATCH /api/food-items/{id}/availability` · `PUT /api/categories/order`

## Acceptance criteria
- AC1 (ME-05/06) Create/update validates price > 0, ≥ 1 image before publish, variant default rules, and add-on min ≤ max.
- AC2 (ME-07) Archiving an item that has orders keeps old orders and reviews readable with their original names and prices.
- AC3 (ME-03) Deleting a non-empty category → 409.
- AC4 (ME-08) The 11th image → 422. Invalid image → 422 with a reason. Reorder images works.
- AC5 (ME-15) Marking an item unavailable is reflected by the public menu API on the next request (cache evicted).
- AC6 Optimistic locking: two managers editing the same item at once → the second gets `409 STALE_VERSION`.
- AC7 Tenant: B can't attach A's add-on group, ingredient or category to B's item (cross-tenant reference check).
