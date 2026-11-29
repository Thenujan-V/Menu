# QR Menu SaaS — Requirements Traceability Matrix

**See also:** `docs/qa/test-plan.md` for the full test strategy, naming conventions and phase gates.

## How slice agents update this file

At the end of each phase, the **qa-engineer** (and only the qa-engineer) fills in the `Test(s)` and
`Status` columns:

- `Test(s)`: the fully-qualified test method name(s) covering the requirement, e.g.
  `AuthTenancyIT#AU01_validRegistrationCreatesExactlyOneKeycloakUserAndRestaurant`.
  Separate multiple tests with a semicolon.
- `Status`: one of:
  - `NOT_IMPLEMENTED` — no test exists yet (default for Phase 0).
  - `COVERED` — at least one passing test exists for every clause of the requirement.
  - `PARTIAL` — some clauses are tested but at least one is missing or the test is `@Tag("pending")`.
  - `FAILING` — test exists and is red. Report the failure in `docs/qa/verdict-phase-{N}.md`.

No other agent edits these two columns. Requirements themselves (descriptions, feature-file links)
may be corrected by the qa-engineer if the feature file changes.

---

## 01 · Foundation (feature file: `docs/features/01-foundation.md`)

| Requirement ID | Feature file | Description | Test(s) | Status |
|---|---|---|---|---|
| F-AC1 | 01-foundation | `./mvnw verify` runs in CI with Testcontainers and passes | `ApplicationContextIT#AC1_contextLoads_actuatorHealthIsUp` | FAILING — BUG-001 (pom.xml missing spring-boot-flyway; test @Disabled) |
| F-AC2 | 01-foundation | ArchUnit test fails if `menu` imports `order.infrastructure`, or a controller returns an entity | `ModuleBoundariesTest` (unit suite) | COVERED |
| F-AC3 | 01-foundation | Calling a tenant-scoped repository without a tenant set throws `TenantNotResolvedException` | `TenantEnforcementIT#AC3_noTenantSet_throwsTenantNotResolvedException; TenantEnforcementIT#AC3_tenantSet_insertAndLoadSucceed; TenantEnforcementIT#AC3_differentTenant_rowFilteredOut` | FAILING — BUG-001 (test @Disabled) |
| F-AC4 | 01-foundation | Outbox event in a rolled-back tx is never published; committed one is published exactly once even when relay restarts mid-batch | `OutboxRelayIT#AC4a_rolledBackTx_noOutboxRowAndNothingPublished; OutboxRelayIT#AC4b_committedTx_publishedExactlyOnce; OutboxRelayIT#AC4c_relayCrashMidBatch_atLeastOnce_consumerDedup; OutboxRelayIT#AC4_multipleBatchEvents_allPublishedOnce` | FAILING — BUG-001 (test @Disabled) |
| F-AC5 | 01-foundation | Image validator rejects >5 MB, SVG, PNG renamed .jpg, polyglot file; accepts jpeg/png/webp and strips EXIF | `ImageValidatorTest` (unit suite) | COVERED |
| F-AC6 | 01-foundation | Rate limiter returns 429 with `Retry-After` after the configured limit | `RateLimitIT#AC6_rateLimitExceeded_returns429WithRetryAfterAndProblemDetail` | FAILING — BUG-001 (test @Disabled) |
| F-AC7 | 01-foundation | `/actuator/health` reports DOWN when MySQL is down | `HealthCheckIT#AC7_mysqlDown_healthIsDown; HealthCheckIT#AC7_mysqlUp_healthIsUp` | FAILING — BUG-001 (test @Disabled) |
| F-AC8 | 01-foundation | Storage contract test passes against LOCAL, S3 (MinIO) and AZURE_BLOB (Azurite); `../` path traversal is impossible | `LocalStorageContractIT` (7 tests PASSING); `AzureBlobStorageContractIT` (7 tests PASSING); `S3StorageContractIT` (7 tests @Disabled — BUG-002 Docker Hub auth) | PARTIAL |

---

## 02 · Authentication, authorisation & multi-tenancy (feature file: `docs/features/02-auth-tenancy.md`)

| Requirement ID | Feature file | Description | Test(s) | Status |
|---|---|---|---|---|
| AU-01 | 02-auth-tenancy | Valid registration creates exactly one Keycloak user, one restaurant, and one OWNER membership | `AuthTenancyIT#AU01_validRegistrationCreatesOwner`; `AuthTenancyIT#AU01_duplicateEmailReturns409EmailTaken`; `RegistrationConcurrencyTest#AU01_twoSimultaneousRegistrationsSameEmail_exactlyOneSucceeds`; `RegistrationConcurrencyTest#AU01_tenSimultaneousRegistrationsSameEmail_exactlyOneSucceeds`; `RegistrationConcurrencyTest#AU01_concurrentRegistration_dbHasExactlyOneUserAndRestaurant`; `RegistrationConcurrencyTest#AU01_concurrentRegistration_losersReturn409NotError`; `RegistrationConcurrencyTest#AU01_concurrentRegistration_409BodyContainsEmailTakenCode` | PARTIAL — AC1 and concurrency tests un-pended (RegistrationService + NoopIDP implemented; DB unique index enforces dedup); blocked from running by BUG-003 (JDK 21 not in env; pom.xml missing spring-boot-webmvc-test) |
| AU-01b | 02-auth-tenancy | Keycloak failure leaves zero DB rows; DB failure leaves zero Keycloak users (compensation) | `AuthTenancyIT#AU01b_keycloakFailureLeavesNoDbRows`; `AuthTenancyIT#AU01b_dbFailureLeavesNoKeycloakUsers`; `KeycloakCompensationIT#AU01b_keycloakDuplicateEmailLeavesNoDbRows`; `KeycloakCompensationIT#AU01b_dbFailureTriggersKeycloakCompensation`; `KeycloakCompensationIT#AU01b_keycloakDownLeavesNoDbRows` | PARTIAL — @Tag("pending"); requires real Keycloak container + fleshed-out qrmenu-test-realm.json |
| AU-02 | 02-auth-tenancy | Login and logout are Keycloak-hosted flows; backend has no password endpoints | `AuthSecurityTest#D20_loginEndpointDoesNotExist`; `AuthSecurityTest#D20_resetPasswordEndpointDoesNotExist` | PARTIAL — tests un-pended (paths are unmapped, no JWT needed); blocked from running by BUG-003 |
| AU-03 | 02-auth-tenancy | Unverified owner receives `403 EMAIL_NOT_VERIFIED` on all restaurant endpoints | `AuthTenancyIT#AU03_unverifiedOwnerGets403EmailNotVerified` | PARTIAL — @Tag("pending"); requires oauth2-enabled=true + live Keycloak issuer (IT profile keeps it false) |
| AU-04 | 02-auth-tenancy | Password reset is a Keycloak-hosted flow; backend never proxies passwords | `AuthSecurityTest#D20_resetPasswordEndpointDoesNotExist` | PARTIAL — test un-pended; blocked from running by BUG-003 |
| AU-05 | 02-auth-tenancy | CASHIER calling a MANAGER endpoint returns 403; KITCHEN cannot accept orders | `AuthTenancyIT#AU05_cashierCallingManagerEndpoint403`; `AuthTenancyIT#AU05_kitchenCannotAcceptOrders`; `AuthSecurityTest#AU05_cashierCannotInviteStaff`; `AuthSecurityTest#AU05_cashierCannotUpdateStaff`; `AuthSecurityTest#AU05_kitchenCannotAcceptOrder`; `AuthSecurityTest#AU05_kitchenCanReadOrders` | PARTIAL — @Tag("pending"); requires oauth2-enabled=true + real JWTs |
| AU-06 | 02-auth-tenancy | OWNER (or MANAGER for CASHIER/KITCHEN only) can create staff; creating a role equal to or higher than own is forbidden | `AuthTenancyIT#AU06_managerCannotCreateOwner`; `AuthTenancyIT#AU06_managerCannotCreateManager`; `AuthTenancyIT#AU06_ownerCannotRemoveLastOwner`; `AuthSecurityTest#AU06_managerCannotCreateOwner`; `AuthSecurityTest#AU06_managerCannotCreateManager`; `AuthSecurityTest#AU06_managerCanCreateCashier`; `AuthSecurityTest#AU06_managerCanCreateKitchen`; `AuthSecurityTest#AU06_ownerCannotRemoveLastOwner` | PARTIAL — @Tag("pending"); requires oauth2-enabled=true + real JWTs; error code corrected to LAST_OWNER |
| AU-07 | 02-auth-tenancy | Deactivating a cashier blocks their next request within the cache TTL (≤ 60 s, 0 s if evicted) | `AuthTenancyIT#AU07_deactivatingCashierBlocksWithinTtl`; `CrossTenantSecurityTest#AU07_deactivatedStaff_validJwtStillBlocked` | PARTIAL — @Tag("pending"); requires oauth2-enabled=true + real JWTs |
| AU-08 | 02-auth-tenancy | User of Restaurant A sending `X-Restaurant-Id: B` receives 403; no Restaurant B data in response or logs | `AuthTenancyIT#AU08_crossTenantRestaurantIdHeader403NoLeak`; `CrossTenantSecurityTest#AU08_crossTenant_xRestaurantIdHeaderSwap_returns403`; `CrossTenantSecurityTest#NNR01_restaurantIdInPathAloneDoesNotAuthorize`; `CrossTenantSecurityTest#AU08_errorResponseDoesNotLeakCrossTenantData` | PARTIAL — @Tag("pending"); StaffMembershipFilter is implemented but requires oauth2-enabled=true to exercise |
| AU-09 | 02-auth-tenancy | Customer-session token on any `/api/**` staff endpoint returns 401 | `AuthTenancyIT#AU09_customerSessionTokenOnStaffEndpoint401`; `AuthTenancyIT#AU09_xCustomerSessionHeaderOnStaffEndpoint401`; `CrossTenantSecurityTest#AU09_customerSessionAsBearerOnStaffEndpoint_returns401`; `CrossTenantSecurityTest#AU09_xCustomerSessionOnStaffChain_returns401` | PARTIAL — @Tag("pending"); StaffMembershipFilter handles X-Customer-Session but test cannot run without JDK 21 (BUG-003) |
| SA-01 | 02-auth-tenancy | PLATFORM_ADMIN endpoints reject restaurant users; restaurant endpoints without membership reject a platform admin | `AuthTenancyIT#SA01_restaurantUserCallsPlatformAdminEndpoint403`; `AuthTenancyIT#SA01_platformAdminVsRestaurantSeparation`; `CrossTenantSecurityTest#SA01_platformAdminNoImplicitTenantAccess`; `CrossTenantSecurityTest#SA01_platformAdminWithXRestaurantIdStillDenied` | PARTIAL — @Tag("pending"); requires oauth2-enabled=true + PLATFORM_ADMIN realm role in JWT |

---

## 03 · Restaurant profile & branding (feature file: `docs/features/03-restaurant-profile.md`)

| Requirement ID | Feature file | Description | Test(s) | Status |
|---|---|---|---|---|
| RE-01 | 03-restaurant-profile | Restaurant entity exists with all profile fields (name, description, address, phone, email, timezone, currency, language) | — (covered by schema migration V7; endpoint GET /api/restaurants/me tested indirectly via AC1 tests) | NOT_IMPLEMENTED |
| RE-02 | 03-restaurant-profile | Only OWNER/MANAGER can update profile; changes are audited (who, what changed) | `RestaurantProfileIT#RE02_onlyOwnerManagerCanUpdateProfile_cashierBlocked`; `RestaurantProfileIT#RE02_onlyOwnerManagerCanUpdateProfile_kitchenBlocked`; `RestaurantProfileIT#RE02_ownerCanUpdateProfile`; `RestaurantProfileIT#RE02_managerCanUpdateProfile`; `RestaurantProfileIT#RE02_profileUpdatesAreAudited` | PARTIAL — @Tag("pending"); endpoints not yet implemented by backend-engineer |
| RE-03 | 03-restaurant-profile | Logo upload goes through image validator; replacing deletes old object asynchronously | `RestaurantProfileIT#RE03_logoUploadGoesThroughImageValidator_rejectsNonImageBytes`; `RestaurantProfileIT#RE03_logoUploadGoesThroughImageValidator_rejectsOver5MB`; `RestaurantProfileIT#RE03_logoUploadGoesThroughImageValidator_acceptsValidJpeg` | PARTIAL — @Tag("pending") |
| RE-04 | 03-restaurant-profile | Cover upload goes through image validator; replacing deletes old object asynchronously | `RestaurantProfileIT#RE04_coverUploadReplacesOldObjectAsynchronously` | PARTIAL — @Tag("pending") |
| RE-05 | 03-restaurant-profile | Opening hours are validated (no overlaps, end > start, explicit overnight ranges) | `RestaurantProfileIT#RE05_openingHoursValidation_overlappingRanges`; `RestaurantProfileIT#RE05_openingHoursValidation_endNotAfterStart_withoutCrossesMidnight`; `RestaurantProfileIT#RE05_openingHoursValidation_closedDayWithRanges`; `RestaurantProfileIT#RE05_openingHoursValidation_validMultiRangeDay`; `RestaurantProfileIT#RE05_openingHoursValidation_crossMidnightExplicitlyMarked` | PARTIAL — @Tag("pending") |
| RE-06 | 03-restaurant-profile | Currency is ISO 4217, default LKR | — (schema default 'LKR' tested via V7 migration; API endpoint deferred to full profile GET test) | NOT_IMPLEMENTED |
| RE-07 | 03-restaurant-profile | Language field, default `en` | — (schema default 'en' in V7; API endpoint not yet implemented) | NOT_IMPLEMENTED |
| RE-08 | 03-restaurant-profile | Service charge and tax are independent and switchable; turning service charge off removes it from new quotes while tax remains; existing orders are unaffected | `RestaurantProfileIT#RE08_toggleServiceChargeOffKeepsTax`; `RestaurantProfileIT#RE08_toggleServiceChargeAudited` | PARTIAL — @Tag("pending"); PricingCalculator.quote() with snapshot invariance deferred to Phase 6 (orders not yet persistable) |
| RE-09 | 03-restaurant-profile | Duplicate or reserved slug returns 409/422; old slug resolves (redirect) to new one; QR codes are unaffected | `RestaurantProfileIT#RE09_slugRegexEnforced_tooShort`; `RestaurantProfileIT#RE09_slugRegexEnforced_tooLong`; `RestaurantProfileIT#RE09_slugRegexEnforced_uppercaseLetters`; `RestaurantProfileIT#RE09_slugRegexEnforced_nonAllowedChars`; `RestaurantProfileIT#RE09_duplicateSlugRejected`; `RestaurantProfileIT#RE09_reservedSlugRejected_admin`; `RestaurantProfileIT#RE09_reservedSlugRejected_api`; `RestaurantProfileIT#RE09_reservedSlugRejected_www`; `RestaurantProfileIT#RE09_oldSlugRedirectsToCurrent`; `RestaurantProfileIT#RE09_retiredSlugCannotBeReclaimedByOtherRestaurant` | PARTIAL — @Tag("pending") |
| RE-10 | 03-restaurant-profile | Publish fails with exact list of missing requirements; unpublished slug returns 404 on the public API | `RestaurantProfileIT#RE10_publishFailsWithMissingRequirementsList_noLogo`; `RestaurantProfileIT#RE10_publishFailsWithMissingRequirementsList_noOpeningHours`; `RestaurantProfileIT#RE10_unpublishedSlugReturns404OnPublicApi` | PARTIAL — @Tag("pending"); public-menu 404 check deferred to Phase 5 (public menu endpoint not wired) |
| AC6/RE-02 | 03-restaurant-profile | Restaurant B cannot read or modify Restaurant A's profile (tenant isolation) | `RestaurantProfileSecurityTest#RestaurantA_cannotReadOrModifyRestaurantB_profile_getBlocked`; `RestaurantProfileSecurityTest#RestaurantA_cannotReadOrModifyRestaurantB_profile_putBlocked`; `RestaurantProfileSecurityTest#RestaurantA_cannotReadOrModifyRestaurantB_openingHours_putBlocked`; `RestaurantProfileSecurityTest#RestaurantA_cannotReadOrModifyRestaurantB_slug_putBlocked`; `RestaurantProfileSecurityTest#RestaurantA_cannotReadOrModifyRestaurantB_publish_blocked`; `RestaurantProfileSecurityTest#security_crossTenant_errorBodyDoesNotLeakRestaurantAData` | PARTIAL — @Tag("pending") |
| DB-RE-03 | 03-restaurant-profile | DB-level CHECK constraints enforce rate bounds, provider pairs, published/published_at pair, opening-hours day range, max_parties range; UNIQUE(slug) in history | `RestaurantProfileSecurityTest#dbConstraint_serviceChargeRateOver100_rejectedByDb`; `RestaurantProfileSecurityTest#dbConstraint_publishedWithoutPublishedAt_rejectedByDb`; `RestaurantProfileSecurityTest#dbConstraint_logoProviderWithoutKey_rejectedByDb`; `RestaurantProfileSecurityTest#dbConstraint_openingHoursDayOfWeekZero_rejectedByDb`; `RestaurantProfileSecurityTest#dbConstraint_openingHoursDayOfWeekEight_rejectedByDb`; `RestaurantProfileSecurityTest#dbConstraint_maxPartiesZero_rejectedByDb`; `RestaurantProfileSecurityTest#dbConstraint_slugHistoryUniquePreventsDuplication` | PARTIAL — DB constraints live but endpoints pending |

---

## 04 · Menu & food management (feature file: `docs/features/04-menu-management.md`)

| Requirement ID | Feature file | Description | Test(s) | Status |
|---|---|---|---|---|
| ME-01 | 04-menu-management | Category CRUD with name, description, display_order | | NOT_IMPLEMENTED |
| ME-02 | 04-menu-management | Category update validates name uniqueness per restaurant | | NOT_IMPLEMENTED |
| ME-03 | 04-menu-management | Deleting a non-empty category returns 409 `CATEGORY_NOT_EMPTY` | | NOT_IMPLEMENTED |
| ME-04 | 04-menu-management | Category reorder takes full ordered ID list in one call | | NOT_IMPLEMENTED |
| ME-05 | 04-menu-management | Create food item validates price > 0, variant default rules, add-on min ≤ max | | NOT_IMPLEMENTED |
| ME-06 | 04-menu-management | Update food item validates same rules as create | | NOT_IMPLEMENTED |
| ME-07 | 04-menu-management | Archiving an item that has orders keeps old orders and reviews readable with original names and prices | | NOT_IMPLEMENTED |
| ME-08 | 04-menu-management | 11th image returns 422; invalid image returns 422 with reason; image reorder works | | NOT_IMPLEMENTED |
| ME-09 | 04-menu-management | Food item has dietary labels (vegetarian, vegan, halal, gluten-free, etc.) | | NOT_IMPLEMENTED |
| ME-10 | 04-menu-management | Ingredients are per-restaurant free-text, displayed to customers | | NOT_IMPLEMENTED |
| ME-11 | 04-menu-management | Allergens are from the platform-wide master list (14 EU allergens seeded) | | NOT_IMPLEMENTED |
| ME-12 | 04-menu-management | Restaurant can add custom allergens beyond the platform list | | NOT_IMPLEMENTED |
| ME-13 | 04-menu-management | Variants (e.g. Regular/Large) with absolute price; exactly one default; customer must pick one when variants exist | | NOT_IMPLEMENTED |
| ME-14 | 04-menu-management | Add-on groups with name, min/max selections, required flag; add-ons have name, price ≥ 0, available | | NOT_IMPLEMENTED |
| ME-15 | 04-menu-management | Marking an item unavailable is reflected by the public menu API on the next request (cache evicted) | | NOT_IMPLEMENTED |
| ME-16 | 04-menu-management | Featured flag on food items | | NOT_IMPLEMENTED |
| ME-17 | 04-menu-management | Best-seller flag (manual in MVP) | | NOT_IMPLEMENTED |
| ME-18 | 04-menu-management | Preparation time in minutes stored and returned | | NOT_IMPLEMENTED |
| ME-19 | 04-menu-management | Staff search/filter: by name, category, availability, featured; paginated | | NOT_IMPLEMENTED |

---

## 05 · Tables & QR codes (feature file: `docs/features/05-tables-qr.md`)

| Requirement ID | Feature file | Description | Test(s) | Status |
|---|---|---|---|---|
| QR-01 | 05-tables-qr | Table CRUD with label (unique per restaurant), capacity, status ACTIVE/INACTIVE | | NOT_IMPLEMENTED |
| QR-02 | 05-tables-qr | Table label is unique per restaurant | | NOT_IMPLEMENTED |
| QR-03 | 05-tables-qr | Deactivating a table causes its token to return 423 and blocks new dining sessions | | NOT_IMPLEMENTED |
| QR-04 | 05-tables-qr | 10,000 generated tokens: all unique, ≥ 22 base64url chars, raw tokens never stored | | NOT_IMPLEMENTED |
| QR-05 | 05-tables-qr | QR image in PNG and SVG (ZXing), error correction M, quiet zone, optional label below | | NOT_IMPLEMENTED |
| QR-06 | 05-tables-qr | Download all QR codes as a ZIP or printable PDF | | NOT_IMPLEMENTED |
| QR-07 | 05-tables-qr | After regeneration old token returns 410, new token resolves, existing live session remains ACTIVE | | NOT_IMPLEMENTED |
| QR-08 | 05-tables-qr | Resolve endpoint returns restaurant info + table label + ordering availability; error responses per §5.11 table | | NOT_IMPLEMENTED |
| QR-09 | 05-tables-qr | Resolve endpoint is rate limited per IP | | NOT_IMPLEMENTED |

---

## 06 · Parties (dining sessions) & customer sessions (feature file: `docs/features/06-dining-customer-sessions.md`)

| Requirement ID | Feature file | Description | Test(s) | Status |
|---|---|---|---|---|
| QR-10 | 06-dining-customer-sessions | First-scan race: 2, 10, 100 simultaneous scans of a table with no party → exactly one party A, no duplicate labels | | NOT_IMPLEMENTED |
| QR-11 | 06-dining-customer-sessions | 50 simultaneous `new-party` calls on a table capped at 4 → exactly 3 new parties (B, C, D), rest get `409 TABLE_FULL` | | NOT_IMPLEMENTED |
| QR-12 | 06-dining-customer-sessions | 20 simultaneous joins into 3A → 20 distinct customer sessions all in 3A | | NOT_IMPLEMENTED |

---

## 07 · Public customer menu API (feature file: `docs/features/07-public-menu.md`)

| Requirement ID | Feature file | Description | Test(s) | Status |
|---|---|---|---|---|
| CU-01 | 07-public-menu | Menu browsable via QR (after join) or restaurant URL; URL-only visitors can browse but cannot order | | NOT_IMPLEMENTED |
| CU-02 | 07-public-menu | Unpublished or suspended restaurant returns 404 / `423 RESTAURANT_UNAVAILABLE` | | NOT_IMPLEMENTED |
| CU-03 | 07-public-menu | Menu payload (one call, cached): restaurant info, open/closed now, categories ordered, item summaries | | NOT_IMPLEMENTED |
| CU-04 | 07-public-menu | Item detail includes all images, ingredients, allergens, spice, portion, prep time, variants, add-on groups, rating, first page of published reviews | | NOT_IMPLEMENTED |
| CU-05 | 07-public-menu | Response contains no internal IDs, cost data, or staff info | | NOT_IMPLEMENTED |
| CU-06 | 07-public-menu | Cache eviction: price update → next menu call shows new price | | NOT_IMPLEMENTED |
| CU-07 | 07-public-menu | Search by name/description/ingredient is case- and accent-insensitive within one restaurant; never returns another restaurant's items | | NOT_IMPLEMENTED |
| CU-08 | 07-public-menu | Filter by category, dietary label, exclude allergens, price range, available only | | NOT_IMPLEMENTED |
| CU-09 | 07-public-menu | Rating avg + count exclude removed or moderated reviews; only published reviews are listed | | NOT_IMPLEMENTED |
| CU-10 | 07-public-menu | Rating display is consistent with published review count | | NOT_IMPLEMENTED |
| CU-11 | 07-public-menu | Image URLs use size variants (thumb 400 px, full 1200 px) | | NOT_IMPLEMENTED |
| CU-12 | 07-public-menu | Ratings and reviews are hidden for restaurants without an active Ordering subscription | | NOT_IMPLEMENTED |
| CU-13 | 07-public-menu | Recommendations: featured items + most ordered in the last 30 days (no AI) | | NOT_IMPLEMENTED |
| CU-14 | 07-public-menu | Unavailable item is in payload with `available=false`; archived item is absent | | NOT_IMPLEMENTED |
| CU-15 | 07-public-menu | Public menu API p95 < 500 ms with 200 items and 50 concurrent users | | NOT_IMPLEMENTED |

---

## 08 · Cart & order submission (feature file: `docs/features/08-cart-ordering.md`)

| Requirement ID | Feature file | Description | Test(s) | Status |
|---|---|---|---|---|
| OR-01 | 08-cart-ordering | One server-side cart per customer session; add item validates belonging, availability, variant/add-on rules | | NOT_IMPLEMENTED |
| OR-02 | 08-cart-ordering | Cart stores unit price at add time so price changes can be detected | | NOT_IMPLEMENTED |
| OR-03 | 08-cart-ordering | Cart item quantity bounded 1..50 (configurable); special instructions ≤ 300 chars plain text | | NOT_IMPLEMENTED |
| OR-04 | 08-cart-ordering | Order submission validates: restaurant ACTIVE + published + ordering enabled + active Ordering subscription | | NOT_IMPLEMENTED |
| OR-05 | 08-cart-ordering | Order submission validates: party ACTIVE (CLOSING → `423 SESSION_CLOSING`), table active, cart not empty | | NOT_IMPLEMENTED |
| OR-06 | 08-cart-ordering | Totals match D-08 for the full matrix: service charge on/off × tax on/off × custom rates × rounding | | NOT_IMPLEMENTED |
| OR-07 | 08-cart-ordering | `GET /api/public/quote` returns current totals for cart without ordering (checkout screen) | | NOT_IMPLEMENTED |
| OR-08 | 08-cart-ordering | Unavailable item between add and submit → `409 ITEMS_UNAVAILABLE`; cart unchanged, no order created | | NOT_IMPLEMENTED |
| OR-09 | 08-cart-ordering | Price change between add and submit → `409 ORDER_PRICE_CHANGED` with new quote; resubmit with same key and new total stores order with new price | | NOT_IMPLEMENTED |
| OR-10 | 08-cart-ordering | Order numbers unique per restaurant per day under 50 concurrent submissions | | NOT_IMPLEMENTED |
| OR-11 | 08-cart-ordering | After an order, renaming/repricing/archiving the item does not change the stored order snapshots | | NOT_IMPLEMENTED |
| OR-12 | 08-cart-ordering | Same idempotency key ×20 in parallel → exactly 1 order and 20 identical responses; retry after lost response returns same order | | NOT_IMPLEMENTED |
| OR-13 | 08-cart-ordering | `GET /api/public/orders` returns only this customer session's orders; `GET /api/public/orders/{id}` returns only own orders | | NOT_IMPLEMENTED |
| OR-14 | 08-cart-ordering | Waiter request (`WAITER` type) sends notification to staff; rate limited 1/min per customer session per type | | NOT_IMPLEMENTED |
| OR-15 | 08-cart-ordering | Bill request (`BILL` type) sends notification to staff; rate limited 1/min per customer session per type | | NOT_IMPLEMENTED |

---

## 09 · Cashier order management, payments & bills (feature file: `docs/features/09-cashier-orders-payments.md`)

| Requirement ID | Feature file | Description | Test(s) | Status |
|---|---|---|---|---|
| CA-01 | 09-cashier-orders-payments | Pending queue: `GET /api/orders?status=PENDING` oldest first, includes table + party label + time waiting; 5 parallel accepts → status ACCEPTED, exactly 1 history row | | NOT_IMPLEMENTED |
| CA-02 | 09-cashier-orders-payments | Accept and reject simultaneously by two cashiers → one wins, one gets `409 INVALID_TRANSITION`; consistent history | | NOT_IMPLEMENTED |
| CA-03 | 09-cashier-orders-payments | Forward skips allowed (e.g. ACCEPTED→SERVED); backward transitions are not allowed | | NOT_IMPLEMENTED |
| CA-04 | 09-cashier-orders-payments | Accept already-ACCEPTED order → 200 with current state, no new history row (idempotency) | | NOT_IMPLEMENTED |
| CA-05 | 09-cashier-orders-payments | Reject without a reason → 422; rejected order visible in history with reason | | NOT_IMPLEMENTED |
| CA-06 | 09-cashier-orders-payments | KITCHEN sees only ACCEPTED/PREPARING orders and cannot see payment data | | NOT_IMPLEMENTED |
| CA-07 | 09-cashier-orders-payments | Search/filter orders by order number, table, status, date range; paginated | | NOT_IMPLEMENTED |
| CA-08 | 09-cashier-orders-payments | Filter orders by party; combined session view | | NOT_IMPLEMENTED |
| CA-09 | 09-cashier-orders-payments | Order status history is recorded and queryable | | NOT_IMPLEMENTED |
| CA-10 | 09-cashier-orders-payments | Cancel by party: cancel-open-orders cancels PENDING/ACCEPTED/PREPARING, leaves READY untouched, writes history rows + audit row; other parties unaffected | | NOT_IMPLEMENTED |
| CA-11 | 09-cashier-orders-payments | Session view: all orders of a dining session + combined totals | | NOT_IMPLEMENTED |
| CA-12 | 09-cashier-orders-payments | Payment recording: method, amount, reference, recorded_by, linked to session; audited | | NOT_IMPLEMENTED |
| CA-13 | 09-cashier-orders-payments | Bill summary per party: only non-rejected/non-cancelled orders; line items; correct service charge and tax from snapshots | | NOT_IMPLEMENTED |
| CA-14 | 09-cashier-orders-payments | Printable receipt is a simple HTML/PDF endpoint | | NOT_IMPLEMENTED |

---

## 10 · Real-time notifications (feature file: `docs/features/10-notifications.md`)

| Requirement ID | Feature file | Description | Test(s) | Status |
|---|---|---|---|---|
| NT-01 | 10-notifications | Cashier subscribed to their restaurant receives ORDER_CREATED within 2 s of commit | | NOT_IMPLEMENTED |
| NT-02 | 10-notifications | Customer receives ORDER_STATUS_CHANGED events for their own orders via `/user/queue/orders` | | NOT_IMPLEMENTED |
| NT-03 | 10-notifications | ORDER_STATUS_CHANGED payload includes table label, party label, status, no PII | | NOT_IMPLEMENTED |
| NT-04 | 10-notifications | SERVICE_REQUESTED (waiter/bill) event delivered to cashier topic | | NOT_IMPLEMENTED |
| NT-05 | 10-notifications | SESSION_STATUS_CHANGED event delivered to cashier topic | | NOT_IMPLEMENTED |
| NT-06 | 10-notifications | Notification history is persisted per user (read/unread); queryable | | NOT_IMPLEMENTED |
| NT-07 | 10-notifications | Reconnect recovery: disconnect cashier, create 3 orders, reconnect → recovery endpoint returns exactly those 3 (no gaps, no duplicates); with Redis/WebSocket down order submission still succeeds | | NOT_IMPLEMENTED |

---

## 11 · Reviews, ratings & moderation (feature file: `docs/features/11-reviews-moderation.md`)

| Requirement ID | Feature file | Description | Test(s) | Status |
|---|---|---|---|---|
| RV-01 | 11-reviews-moderation | Review has rating 1–5 (integer), text 0–1000 chars, display name ≤ 40 (default "Guest"), 0–4 photos | | NOT_IMPLEMENTED |
| RV-02 | 11-reviews-moderation | Review text stored raw UTF-8; HTML escaping at render time | | NOT_IMPLEMENTED |
| RV-03 | 11-reviews-moderation | Only restaurants with active Ordering subscription have reviews; menu-only → `403 ORDERING_NOT_SUBSCRIBED` | | NOT_IMPLEMENTED |
| RV-04 | 11-reviews-moderation | Eligibility: caller's customer session submitted the order; order is SERVED or COMPLETED; within review window (7 days after eligibility); READY/PREPARING → 403 NOT_ELIGIBLE | | NOT_IMPLEMENTED |
| RV-05 | 11-reviews-moderation | One review per order item; duplicate review (including under 10 parallel requests) → `409 REVIEW_ALREADY_EXISTS` | | NOT_IMPLEMENTED |
| RV-06 | 11-reviews-moderation | 20 concurrent reviews on one food item → `rating_count = 20`, sum correct; rating_sum/count consistent under concurrency | | NOT_IMPLEMENTED |
| RV-07 | 11-reviews-moderation | Cancelled/rejected order → 403; another session's order → 403 NOT_ELIGIBLE | | NOT_IMPLEMENTED |
| RV-08 | 11-reviews-moderation | Oversized or invalid review image → 422; no partial review saved | | NOT_IMPLEMENTED |
| RV-09 | 11-reviews-moderation | Edit: one edit within 48 h of posting replaces text/rating and recalculates aggregate atomically | | NOT_IMPLEMENTED |
| RV-10 | 11-reviews-moderation | Helpful votes (Could — out of MVP unless time allows) | | NOT_IMPLEMENTED |
| RV-11 | 11-reviews-moderation | Restaurant response: one public reply per review by OWNER/MANAGER, editable, audited | | NOT_IMPLEMENTED |
| RV-12 | 11-reviews-moderation | Report: any customer session or staff can report; reasons enum + text; rate limited; ≥ N reports auto-hides pending moderation | | NOT_IMPLEMENTED |
| RV-13 | 11-reviews-moderation | Moderation: PLATFORM_ADMIN queue; actions: keep, remove review, remove single photo; each action audited with reason; removing review updates aggregate | | NOT_IMPLEMENTED |

---

## 12 · Restaurant analytics (feature file: `docs/features/12-analytics.md`)

| Requirement ID | Feature file | Description | Test(s) | Status |
|---|---|---|---|---|
| AN-01 | 12-analytics | Today's order count, today's sales, pending count, completed count on dashboard; "today" uses restaurant-local time (D-24) | | NOT_IMPLEMENTED |
| AN-02 | 12-analytics | Rejected/cancelled orders excluded from sales totals | | NOT_IMPLEMENTED |
| AN-03 | 12-analytics | Most ordered items by quantity from order item snapshots | | NOT_IMPLEMENTED |
| AN-04 | 12-analytics | Highest/lowest rated items (minimum 3 reviews threshold) | | NOT_IMPLEMENTED |
| AN-05 | 12-analytics | Review stats: count, average, distribution 1–5 | | NOT_IMPLEMENTED |
| AN-06 | 12-analytics | Date-range reports, max 366 days | | NOT_IMPLEMENTED |
| AN-07 | 12-analytics | CSV export of analytics data | | NOT_IMPLEMENTED |
| AN-08 | 12-analytics | Analytics cached in Redis 60 s per restaurant + query | | NOT_IMPLEMENTED |
| AN-09 | 12-analytics | Date-range query over 1 year / 50 k orders responds in < 1 s | | NOT_IMPLEMENTED |

---

## 13 · Platform administration & subscriptions (feature file: `docs/features/13-platform-admin-subscriptions.md`)

| Requirement ID | Feature file | Description | Test(s) | Status |
|---|---|---|---|---|
| SA-02 | 13-platform-admin-subscriptions | List/search/filter restaurants by status, plan, registration date | | NOT_IMPLEMENTED |
| SA-03 | 13-platform-admin-subscriptions | Detail view of a restaurant | | NOT_IMPLEMENTED |
| SA-04 | 13-platform-admin-subscriptions | Approve or reject restaurant (when D-11 requiresApproval is on) | | NOT_IMPLEMENTED |
| SA-05 | 13-platform-admin-subscriptions | Suspend or activate restaurant with reason; suspension takes effect immediately (public menu unavailable, ordering disabled) | | NOT_IMPLEMENTED |
| SA-06 | 13-platform-admin-subscriptions | Subscription plan CRUD: name, pricing, trial days, limits, feature flags; seed MENU (Starter) and ORDERING (Professional, Enterprise) plans | | NOT_IMPLEMENTED |
| SA-07 | 13-platform-admin-subscriptions | Manual subscription assignment per product (MENU / ORDERING); status TRIAL/ACTIVE/EXPIRED/SUSPENDED; history kept; daily expiry job is idempotent if run twice | | NOT_IMPLEMENTED |
| SA-08 | 13-platform-admin-subscriptions | Platform stats: restaurant counts by status, total orders (today/period), active subscriptions | | NOT_IMPLEMENTED |
| SA-09 | 13-platform-admin-subscriptions | Subscription revenue records (manual entries) | | NOT_IMPLEMENTED |
| SA-10 | 13-platform-admin-subscriptions | PLATFORM_ADMIN moderation queue for reviews and images | | NOT_IMPLEMENTED |
| SA-11 | 13-platform-admin-subscriptions | Moderation actions: keep, remove review, remove single photo | | NOT_IMPLEMENTED |
| SA-12 | 13-platform-admin-subscriptions | Every admin action → `audit_log` row (actor, action, target, before/after, reason, IP, time); audit rows never updated or deleted; every mutating call creates an audit row | | NOT_IMPLEMENTED |

---

## SRS Non-negotiable rules (from `CLAUDE.md §"Non-negotiable rules"`)

These eleven rules are cross-cutting and are tested across multiple suites. Each row maps to the
primary test(s) that prove compliance.

| Rule # | Source | Description | Test(s) | Status |
|---|---|---|---|---|
| NNR-01 | CLAUDE.md rule 1 | Every tenant-owned row has `restaurant_id`; every query is tenant-scoped; restaurant ID from request body or path alone is never trusted for authorization | `CrossTenantSecurityTest#NNR01_restaurantIdInPathAloneDoesNotAuthorize`; `TenantGuardSecurityTest#NNR01_restaurantIdInRequestBodyIgnored`; `TenantGuardSecurityTest#D22_requireTenant_throwsWhenEmpty`; `TenantGuardSecurityTest#D22_requireTenant_returnsValueWhenSet`; `TenantGuardSecurityTest#D22_platformSentinelRecognised`; `TenantGuardSecurityTest#D22_clearRemovesTenantValue` | PARTIAL — filter-layer tests @Tag("pending") / BUG-003; TenantContext unit tests (4 tests, no @Tag("pending")) COVERED pending JDK 21 |
| NNR-02 | CLAUDE.md rule 2 | Prices, taxes and totals are computed only on the backend; orders store full snapshots; a client-sent price, total or restaurant ID in the body is ignored or rejected | | NOT_IMPLEMENTED |
| NNR-03 | CLAUDE.md rule 3 | Order submission requires an `Idempotency-Key`; same key → same order, never a duplicate; two concurrent submissions with same key → exactly one order | | NOT_IMPLEMENTED |
| NNR-04 | CLAUDE.md rule 4 | Party labels are unique per table among ACTIVE/CLOSING sessions; enforced in the DB + table-row lock, never in Java alone | | NOT_IMPLEMENTED |
| NNR-04b | CLAUDE.md rule 4b | Ordering, dining sessions, cashier and reviews require an active Ordering subscription (D-13) | | NOT_IMPLEMENTED |
| NNR-04c | CLAUDE.md rule 4c | Service charge and tax are separate, each switchable and adjustable per restaurant; snapshotted on every order | | NOT_IMPLEMENTED |
| NNR-05 | CLAUDE.md rule 5 | Persist first, then publish via outbox; a missed WebSocket message never loses an order | | NOT_IMPLEMENTED |
| NNR-06 | CLAUDE.md rule 6 | Order status changes go through one state machine; each successful transition writes exactly one history row | | NOT_IMPLEMENTED |
| NNR-07 | CLAUDE.md rule 7 | QR tokens are ≥128-bit SecureRandom, URL-safe; they identify a table and grant nothing else; stored only as SHA-256 hash | | NOT_IMPLEMENTED |
| NNR-08 | CLAUDE.md rule 8 | Public endpoints validate restaurant ↔ table ↔ dining session ↔ customer session ↔ order chain; no cross-entity confusion | | NOT_IMPLEMENTED |
| NNR-09 | CLAUDE.md rule 9 | Uploads: check magic bytes, allow-list (jpeg/png/webp), max 5 MB, re-encode, strip EXIF | | NOT_IMPLEMENTED |
| NNR-10 | CLAUDE.md rule 10 | Sensitive admin and staff actions write `audit_log`; moderation actions always audited | | NOT_IMPLEMENTED |
| NNR-11 | CLAUDE.md rule 11 | Tokens, passwords and full customer-session IDs are never logged | `AuthSecurityTest#NNR11_registrationResponseDoesNotContainPassword` | PARTIAL — test un-pended (no JWT needed); blocked from running by BUG-003 (JDK 21 / pom missing spring-boot-webmvc-test) |
