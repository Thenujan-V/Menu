# ADR-0006: Keycloak 18 → 26 staged upgrade path

Status: Accepted
Date: 2026-11-28
Related decisions: D-02, D-20
Related docs: `docs/architecture.md` §3.3, §5

## Context

D-02 fixes Keycloak on **18.0.2** for the MVP because that is the product owner's chosen version. The trade-off is explicit: 18.0.2 is from 2022 and no longer receives security fixes from Red Hat. We must therefore (a) minimize backend coupling to Keycloak's internals so a later upgrade is not a rewrite, and (b) write down a staged plan so the upgrade is scheduled work, not a surprise.

## Decision

### Coupling rules (apply from day one)

1. **No `keycloak-admin-client` jar.** The Keycloak 18.x admin client is built on `javax` / RESTEasy and clashes with Boot 4's Jakarta namespace. We call the Admin REST API directly behind an `IdentityProviderClient` port using Spring `RestClient` (D-02).
2. **No Keycloak adapter.** JWT validation uses `spring-boot-starter-oauth2-resource-server` only. RS256 pinned, issuer pinned.
3. **Only two Keycloak surfaces are coupled:** (a) the OIDC discovery/JWKS URL and the token claims we read (`sub`, `email`, realm roles), (b) a small set of Admin REST endpoints: `POST /users`, `PUT /users/{id}/execute-actions-email`, `PUT /users/{id}` (enable/disable), `DELETE /users/{id}`, `POST /users/{id}/role-mappings/realm`. These are stable across Keycloak major versions.
4. **No use of Keycloak Organizations, Fine-Grained Admin Permissions v2, Client Policies v2, or any 20+ feature.** Multi-tenancy lives in `RestaurantUser` (D-15, D-22), independent of Keycloak.
5. **Image pinned to `quay.io/keycloak/keycloak:18.0.2` (Quarkus distribution)**, no `/auth` context path → issuer `http(s)://<host>/realms/qrmenu`.
6. **Ops mitigations:** admin console not exposed; brute-force detection on; the backend's service account holds only `realm-management.manage-users`; SMTP via Mailpit (dev) / provider (prod).
7. **Password flows go through Keycloak-hosted pages (D-20).** Backend never sees passwords.

### Upgrade plan (executed as a scheduled task, not Phase 11)

1. **Stage A — on 18.0.2 (today):** keep realm export under `infra/keycloak/realm-qrmenu.json` in version control. Any realm config change is a PR, not an admin-console click.
2. **Stage B — Keycloak 23.x pre-flight (post-MVP):** spin a 23.x container next to 18 in a dedicated branch. Run the backend's full integration test suite pointed at 23. Capture any claim-shape or endpoint-shape regressions. Expected: zero, given the coupling rules.
3. **Stage C — Keycloak 25.x (optional):** repeat Stage B.
4. **Stage D — Keycloak 26.x cutover:** blue/green: run 26 alongside 18, migrate the realm via Keycloak's import (or JSON import if migration refuses), rotate backend config (`issuer-uri`, `jwks-uri`) to point to 26, keep 18 warm for 7 days for rollback. Delete 18 after confirmation.
5. **Stage E — adopt Organizations and FGAP v2 (post-cutover, optional):** evaluate whether to move restaurant memberships from `RestaurantUser` into Keycloak Organizations. If adopted, it is a separate ADR; the current design does not require it.

### Non-goals

- We do not plan to move customer sessions to Keycloak. Customers remain anonymous with opaque tokens (ADR-0003, D-04).
- We do not plan to use Keycloak for restaurant roles. They stay in `RestaurantUser` (D-15).

## Consequences

Positive:
- The backend knows Keycloak only through two small ports (`IdentityProviderClient` + OIDC JWKS). An upgrade is a config change + CI pass, not a code refactor.
- Operational risk from running EOL Keycloak is bounded by the mitigations above.

Negative:
- We live with a known-EOL identity provider until the upgrade is executed. Security review (Phase 11) flags this as a High that is mitigated, not eliminated.
- Realm config changes must be done via the versioned JSON, not console clicks, which is extra discipline for the devops-engineer.
