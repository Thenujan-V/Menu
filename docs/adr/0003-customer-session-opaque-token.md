# ADR-0003: Opaque customer-session tokens (not JWT) for anonymous diners

Status: Accepted
Date: 2026-11-28
Related decisions: D-04, D-05, D-10, D-23
Related docs: `docs/architecture.md` §3.2, §4.1, SRS §2.4, §5

## Context

Customers do not register (SRS §2.4). They identify themselves to the backend only through a per-device session created on QR scan. D-04 picked an opaque random token over an app-signed JWT. Reasons:
- A JWT cannot be revoked server-side without extra machinery; a customer session must be revocable the moment the dining session closes (D-23) and when a QR is regenerated (SRS §5.10).
- JWT signing adds key-management complexity that gains us nothing for a short-lived, low-privilege token.
- The token is never passed around between services; it's single-system, single-purpose.

## Decision

- Token format: 256 bits from `SecureRandom`, URL-safe base64. Transported as either `X-Customer-Session` header or `HttpOnly; Secure; SameSite=Lax` cookie `qr_cs`. If both are present and differ → `401`.
- Storage: only the SHA-256 **hash** goes to the DB (`customer_session.token_hash`, unique index). The plaintext is returned exactly once at creation time. A separate opaque public id (ULID) identifies the row for logs and error messages.
- Scope: one `CustomerSession` row is tied to exactly one `DiningSession`. The token grants read/write only on resources under that dining session's restaurant, and only for that session's own cart and orders.
- Lifetime: valid while the dining session is `ACTIVE` or `CLOSING`. On `CLOSED`/`EXPIRED`, the token is revoked for business ops; it remains valid for review submission for 7 days after eligibility (D-10).
- Logging: full token is never logged. Log entries carry only the first 8 chars of the hash prefix and the public id (CLAUDE.md rule #11).
- Rate limits: per-token and per-IP limits apply to order submission, review submission, and party creation.

## Consequences

Positive:
- Revocation is a single `UPDATE customer_session SET revoked_at=NOW()` — simple, instantly effective across all instances (we re-check DB on every request; no stale cache, see `docs/architecture.md` §6).
- No crypto key to rotate, no JWKS for customers.
- Theft of the DB tokens column is useless (hashed).

Negative:
- Every authenticated public request does a DB lookup. Mitigation: `customer_session.token_hash` is indexed; the query is a single-row lookup on a hot table. We explicitly do **not** cache this (see §6 "must never be cached"), because immediate revocation is more important than micro-latency.
- The cookie approach needs HTTPS in production (set via `Secure`). The dev compose file documents this; staging/prod are HTTPS-only.
