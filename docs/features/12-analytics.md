# 12 · Restaurant analytics
**Phase:** 10 · **SRS:** AN-01..AN-09 · **Decisions:** D-24 · **Depends on:** 09, 11

## Business rules
- "Today" = the restaurant's local business date (D-24).
- Sales = the sum of totals for orders with status COMPLETED (default). Also show the "accepted, not yet completed" amount separately.
  Rejected/cancelled are excluded.
- Dashboard (Must): today's order count, today's sales, pending count, completed count.
- Reports (Should): most ordered items (by quantity, from order item snapshots), highest/lowest rated (min 3
  reviews), review stats (count, avg, distribution 1–5), date-range reports (max 366 days), CSV export.
- Queries run on indexed columns. If they're slow, add a daily summary table refreshed by a scheduled job
  (db-engineer decides).
- MANAGER and OWNER only. Cached in Redis for 60 s per restaurant + query.

## API
`GET /api/analytics/dashboard` · `GET /api/analytics/top-items?from=&to=` ·
`GET /api/analytics/ratings?from=&to=` · `GET /api/analytics/sales?from=&to=&groupBy=day` · `…/export.csv`

## Acceptance criteria
- AC1 Seeded data → the dashboard numbers match hand-calculated values, including around local midnight (Asia/Colombo vs UTC).
- AC2 Rejected/cancelled orders are excluded from sales.
- AC3 CASHIER/KITCHEN → 403. Tenant isolation test.
- AC4 A date-range query over 1 year of seeded data (50k orders) responds in < 1 s.
