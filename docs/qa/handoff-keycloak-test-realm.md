# Keycloak Test Realm Handoff

**File:** `backend/src/test/resources/keycloak/qrmenu-test-realm.json`
**Loaded by:** `dasniko/testcontainers-keycloak:4.4.1` auto-import in `AbstractIntegrationTest`.
**Realm:** `qrmenu` — `sslRequired=none`, `bruteForceProtected=false`, `accessTokenLifespan=300s`.

---

## Clients

| clientId | Type | directAccessGrants | Secret | Purpose |
|---|---|---|---|---|
| `qrmenu-backend` | confidential | false | `qrmenu-backend-test-secret` | Service account for Admin REST API calls (D-02). Service account has `realm-management` roles: `manage-users`, `view-users`, `query-users`. |
| `qrmenu-test-cli` | confidential | **true** | `qrmenu-test-cli-secret` | Password-grant JWT minting for IT tests. TEST ONLY — not in prod realm. |

---

## Test users

| Username / email | Password | emailVerified | Realm role | Used in |
|---|---|---|---|---|
| `owner-a@qrmenu.test` | `pw` | true | none | AC1 / AC9 happy paths |
| `owner-unverified@qrmenu.test` | `pw` | **false** | none | AC3 (EMAIL_NOT_VERIFIED) |
| `manager-a@qrmenu.test` | `pw` | true | none | AC9 role-escalation tests |
| `cashier-a@qrmenu.test` | `pw` | true | none | AC4 / AC5 |
| `kitchen-a@qrmenu.test` | `pw` | true | none | AC4 (KITCHEN can't accept) |
| `owner-b@qrmenu.test` | `pw` | true | none | AC6 cross-tenant (Restaurant B) |
| `platform-admin@qrmenu.test` | `pw` | true | `PLATFORM_ADMIN` | AC7 / SA-01 |

Restaurant roles (OWNER, MANAGER, CASHIER, KITCHEN) live in the app DB (`restaurant_users`), not in Keycloak tokens. Only `PLATFORM_ADMIN` is a realm role.

---

## How to wire it in tests

### Testcontainers auto-import

`dasniko/testcontainers-keycloak` picks up the realm JSON automatically when the classpath resource path is passed to the container constructor:

```java
static final KeycloakContainer keycloak = new KeycloakContainer("quay.io/keycloak/keycloak:18.0.2")
    .withRealmImportFile("keycloak/qrmenu-test-realm.json");
```

The issuer in Spring config must reference the dynamic port:

```java
@DynamicPropertySource
static void keycloakProps(DynamicPropertyRegistry r) {
    r.add("spring.security.oauth2.resourceserver.jwt.issuer-uri",
          () -> keycloak.getAuthServerUrl() + "/realms/qrmenu");
    r.add("app.keycloak.server-url",    keycloak::getAuthServerUrl);
    r.add("app.keycloak.client-id",     () -> "qrmenu-backend");
    r.add("app.keycloak.client-secret", () -> "qrmenu-backend-test-secret");
}
```

### Minting a JWT for a test user (password grant)

```java
String token = RestAssured.given()
    .contentType("application/x-www-form-urlencoded")
    .formParam("grant_type", "password")
    .formParam("client_id",     "qrmenu-test-cli")
    .formParam("client_secret", "qrmenu-test-cli-secret")
    .formParam("username", "owner-a@qrmenu.test")
    .formParam("password", "pw")
    .post(keycloak.getAuthServerUrl() + "/realms/qrmenu/protocol/openid-connect/token")
    .jsonPath().getString("access_token");
```

### KeycloakCompensationIT

`KeycloakCompensationIT` (AC2) uses `qrmenu-backend` service-account credentials to call the Admin REST API (`/admin/realms/qrmenu/users`) directly — the same path the production `IdentityProviderClient` uses. The `client_credentials` grant against `qrmenu-backend` / `qrmenu-backend-test-secret` returns a token scoped with `manage-users`, `view-users`, `query-users` on `realm-management`.

### AC3 — unverified owner

`owner-unverified@qrmenu.test` has `emailVerified=false` in the realm. The backend checks `email_verified` claim on the first authenticated call and returns `403 EMAIL_NOT_VERIFIED`. No need to manipulate Keycloak state mid-test.

### AC6 — cross-tenant

Seed `owner-b@qrmenu.test` as OWNER of `restaurant_b` in `V9999__test_seed.sql`. Authenticate with that user and send `X-Restaurant-Id: <restaurant_a_id>` — expect `403`.

### AC7 — PLATFORM_ADMIN isolation

`platform-admin@qrmenu.test` has realm role `PLATFORM_ADMIN` in the token. Restaurant endpoints that check for an active membership must return `403` when no matching `restaurant_users` row exists for that user.
