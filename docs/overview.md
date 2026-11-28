# Product Overview (read this first)

Source of truth: `docs/requirements.md` (SRS v1.0). Binding interpretations: `docs/decisions.md`.

## What it is
A multi-tenant SaaS where each **restaurant** (one registration = one shop) gets:
- a branded public digital menu (`/restaurant/{slug}`), with photos, ingredients, allergens,
  variants, add-ons, ratings and verified reviews;
- tables with unique QR codes. Scanning opens the menu tied to that table;
- table ordering **without a customer account**;
- a cashier dashboard that receives orders in real time and verifies, accepts or rejects them and moves
  them through statuses;
- verified dish reviews with photos, plus moderation;
- basic analytics.
The platform owner runs a super-admin area: restaurants, subscription plans, moderation and audit.

## Users & roles
| Role | Auth | Can |
|---|---|---|
| PLATFORM_ADMIN | Keycloak realm role | All restaurants, plans, moderation, platform stats, audit |
| OWNER | Keycloak user + `RestaurantUser` membership | Everything in their restaurant, incl. staff |
| MANAGER | membership | Menu, tables/QR, orders, reviews, reports |
| CASHIER | membership | Orders, statuses, payment records, bills, close sessions |
| KITCHEN | membership | View accepted orders, PREPARING → READY |
| Customer | anonymous customer-session token | Browse, choose/join party, cart, order, track, request waiter/bill, review after served/paid |

## Core domain concepts (SRS §5)
- **RestaurantTable**: the physical table.
- **TableQRCode**: a random token that identifies a table. It can be regenerated (the old one dies).
- **DiningSession = a party** (3A, 3B…): one group at a table. A table can host several live parties (D-05).
  The first scan creates party A. Later scans ask "join an existing party or start a separate one". Statuses: ACTIVE → CLOSING → CLOSED, or → EXPIRED (staff resolution only). It is closed by staff, never by a browser disconnect.
- **CustomerSession**: one device in a dining session. Each has its **own cart**.
- **Order**: submitted by one customer session and belonging to the dining session. It has its own number and
  full price/name snapshots. The cashier sees a combined table view and bill.

## Critical guarantees (the system is wrong if any of these fail)
1. No cross-tenant data access (REST or WebSocket).
2. Concurrent scans never create duplicate parties or duplicate labels at a table.
3. Retries and double-clicks never create duplicate orders (idempotency key).
4. A persisted order is never lost, even if notifications fail (persist → outbox → WebSocket, plus reconnect sync).
5. Prices and totals are computed server-side. Historical orders never change when the menu changes.
6. Reviews only for items on the reviewer's own completed orders, one per order item.

## MVP scope
In: everything in SRS §1.4 "Included". Ordering is a separate paid subscription (D-13). Out: branches, POS, inventory, delivery, reservations,
loyalty, AI, native apps, accounting, payment settlement and automation, split payments.

## Stack (see CLAUDE.md)
Java 21 · Spring Boot 4.1 · MySQL 8.4 + JPA/Hibernate · Keycloak 18.0.2 · Redis · STOMP WebSocket · LOCAL / S3 / Azure Blob storage (configurable) ·
Docker · GitHub Actions. Modular monolith. Backend first, frontend after the backend MVP.

## Performance targets (SRS §9)
Public menu API p95 < 500 ms · order submit p95 < 1 s · QR scan → usable menu < 3 s on mobile.

## Feature files
| # | File | SRS IDs |
|---|---|---|
| 01 | features/01-foundation.md | NFRs, §10, §13 (cross-cutting) |
| 02 | features/02-auth-tenancy.md | AU-01..09, SA-01 |
| 03 | features/03-restaurant-profile.md | RE-01..10 |
| 04 | features/04-menu-management.md | ME-01..19 |
| 05 | features/05-tables-qr.md | QR-01..09 |
| 06 | features/06-dining-customer-sessions.md | QR-10..12, §5 |
| 07 | features/07-public-menu.md | CU-01..15 |
| 08 | features/08-cart-ordering.md | OR-01..15, §6 |
| 09 | features/09-cashier-orders-payments.md | CA-01..14 |
| 10 | features/10-notifications.md | NT-01..07, §10.3 |
| 11 | features/11-reviews-moderation.md | RV-01..13, §7, SA-10, SA-11 |
| 12 | features/12-analytics.md | AN-01..09 |
| 13 | features/13-platform-admin-subscriptions.md | SA-02..09, SA-12, §12 |
