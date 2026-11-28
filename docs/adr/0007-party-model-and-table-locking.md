# ADR-0007: Party model (multi-session per table) with row-lock + unique index

Status: Accepted
Date: 2026-11-28
Related decisions: D-05, D-03, D-23
Related docs: `docs/architecture.md` §2.1.7, §7.1, §8, SRS §5, §14.2, CLAUDE.md non-negotiable #4

## Context

SRS §5.4 originally specified "one active dining session per table" enforced by a PostgreSQL partial unique index. D-05 replaces this with a **party model**: one physical table hosts multiple live parties simultaneously (3A, 3B, 3C …). The first scan auto-creates party A; later scans see a prompt to join an existing party or start a separate one.

The implementation must guarantee, across multiple concurrent scans and multiple backend instances:
- No duplicate parties with the same label at the same table.
- No label is skipped or duplicated.
- The DB is the ultimate guarantor (SRS §5.4 and CLAUDE.md #4: "enforced in the DB + a table-row lock, never in Java").

MySQL 8.4 has no partial indexes. D-03 maps this to a generated column + full unique index.

## Decision

### Schema (binding for db-engineer)

- `dining_session` has columns: `table_id BIGINT NOT NULL`, `party_label CHAR(1) NOT NULL`, `status ENUM('ACTIVE','CLOSING','CLOSED','EXPIRED') NOT NULL`, plus a generated column:
  ```
  live_table_id BIGINT GENERATED ALWAYS AS
    (CASE WHEN status IN ('ACTIVE','CLOSING') THEN table_id ELSE NULL END) STORED
  ```
- Constraint: `UNIQUE (live_table_id, party_label)`. MySQL unique indexes allow multiple NULLs, so any number of closed parties at the same table coexist without clashing.

### Allocation algorithm (inside the join/create transaction)

1. `SELECT id, max_parties_per_table FROM restaurant WHERE id=? FOR SHARE`.
2. `SELECT id FROM restaurant_table WHERE id=? FOR UPDATE` — serializes label allocation on this table across instances.
3. `SELECT party_label FROM dining_session WHERE table_id=? AND status IN ('ACTIVE','CLOSING')`.
4. If count ≥ `max_parties_per_table` → return `409 TABLE_FULL`.
5. `nextFree = lowest letter in {A..} not in existing` (bounded by cap).
6. `INSERT dining_session(..., party_label=nextFree, status='ACTIVE')`. If the unique index rejects (should be impossible with step 2 in place, but belt-and-braces), retry once; on second failure return `503 PARTY_LABEL_RACE` with `Retry-After: 1`.
7. Issue a new customer-session token tied to this dining session.
8. COMMIT.

### Behaviour

- First scan on a table with no live parties → auto-create A, no prompt.
- Later scans on a table with live parties → prompt returns the list (label + member count only).
- A device whose cookie/header is a valid live customer-session for that table resumes without prompt (refresh case).
- A label is reusable after its party moves to CLOSED or EXPIRED (because `live_table_id` becomes NULL).
- Session closure is a staff action only (D-23). No automatic timeout in MVP.

## Consequences

Positive:
- Correctness is a DB-level property. No in-JVM `synchronized`, no advisory lock, no Redis lock. The design works identically on 1 or N instances (D-16 goal).
- Tested with the SRS §14.2 100-concurrent-scan test: at most `max_parties_per_table` parties exist, and never a duplicate label among live parties.
- Privacy: each customer sees only their party's orders; the cashier sees the table as 3A/3B/3C.

Negative:
- Requires MySQL 8+ (generated columns with `STORED`). MySQL 8.4 LTS covers this (D-03).
- A busy table could briefly block scans while the row lock is held. The critical section is a single `SELECT labels / INSERT session`, < 10 ms — acceptable.
- The letter space A..Z caps live parties at 26 per table even if a restaurant raised `max_parties_per_table` beyond that. We treat 26 as a hard ceiling; the config has `CHECK (max_parties_per_table BETWEEN 1 AND 26)`.
