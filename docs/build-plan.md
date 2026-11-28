# Build Plan (backend first)

**Current phase:** `0` ← the human updates this line when a phase is approved.

Rule: phases run in order (SRS §15 dependency order). Inside a phase, agents may run in
parallel only on **different files**. No phase starts until the previous one has passed its gate.

## Standard slice loop (phases 2–10)
```
1. db-engineer        → schema.md update + Flyway migration + hand-off note
2. backend-engineer   ┐ in parallel: backend implements against openapi.yaml;
   qa-engineer        ┘ QA writes tests from the feature file's acceptance criteria
3. qa-engineer        → run the full suite, update traceability.md, verdict
4. security-reviewer  → findings-<phase>.md, PASS/BLOCKED
5. backend-engineer   → fix findings and failures; QA adds regression tests for High/Critical
6. HUMAN GATE         → you review the diff + reports, then commit/tag `phase-N-done`
```

| Phase | Work | Feature file(s) | Lead agents | Gate (must be true) |
|---|---|---|---|---|
| 0 | Decisions, architecture, API contract, schema design, threat model | all (read) | architect, db-engineer, security-reviewer | All blocking D-xx for phases 0–4 answered. architecture.md, openapi.yaml, schema.md, threat-model.md approved by you |
| 1 | Project skeleton, docker-compose, Keycloak realm, CI, shared kernel | 01 | devops-engineer, backend-engineer, qa-engineer | 01 AC1–AC7 green in CI |
| 2 | Auth, registration, staff, RBAC, tenancy | 02 | all slice agents | 02 ACs + tenant tests green, security PASS |
| 3 | Restaurant profile, menu management, image upload | 03, 04 | all | 03+04 ACs green, security PASS |
| 4 | Tables, QR, dining & customer sessions | 05, 06 | all (**concurrency focus**) | 05+06 ACs incl. 100-scan test green, security PASS |
| 5 | Public menu API + Redis cache | 07 | all | 07 ACs + load test p95 target |
| 6 | Cart & ordering | 08 | all (**idempotency focus**) | 08 ACs incl. AC1, AC2, AC10 under concurrency |
| 7 | Cashier orders, state machine, bills, payments | 09 | all | 09 ACs green |
| 8 | Notifications, outbox relay, WebSocket, recovery | 10 | all | 10 ACs incl. cross-tenant subscribe test |
| 9 | Reviews & moderation | 11 | all | 11 ACs green |
| 10 | Analytics, platform admin, subscriptions | 12, 13 | all | 12+13 ACs green |
| 11 | Hardening: full security audit, load tests, failure-recovery suite, backup/restore drill, deployment guide | all | security-reviewer, qa-engineer, devops-engineer | MVP completion definition (SRS §17) met for the backend; no open High/Critical |
| 12+ | **Frontend** (customer menu → cashier dashboard → restaurant admin → platform admin) | n/a | architect (screen specs) → frontend-engineer, QA (E2E) | Starts only after phase 11 |

## Phase 0 detail (do not skip; this is where most AI-built projects go wrong)
1. Decisions D-01, D-02, D-03, D-04, D-05, D-07, D-10, D-13 are DECIDED. Confirm the ⚠ items in D-08 (tax details)
   and D-13 (no reviews for menu-only restaurants) before Phase 6.
2. architect → `architecture.md` + ADRs.
3. db-engineer → full `docs/db/schema.md` (ER diagram for **all** entities in SRS §8.1, even if the
   migrations come per phase).
4. architect → `openapi.yaml` for **all** endpoints. You review it like a contract: the frontend will be built from it later.
5. security-reviewer → `threat-model.md`. QA → `docs/qa/test-plan.md` + empty traceability matrix
   listing every requirement ID.
6. You approve → set "Current phase: 1".

## Parallelism guidance
- Phase 0: architect and security-reviewer can work in parallel after architecture.md has a first draft.
- Phases 2–10: backend-engineer and qa-engineer in parallel (different folders). db-engineer goes first.
- Never two backend-engineers on the same module at the same time.
- Agent teams: 3–4 teammates max. Run a plain single session for small fixes.

## Commit discipline
- One branch per phase: `phase-N-<name>`. Commit after each green step. Tag after the gate.
- Never let an agent run `git push --force` or rewrite history.
