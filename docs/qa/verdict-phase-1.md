# QA Verdict — Phase 1

Date: 2026-11-28
Tester: qa-engineer
Command: `cd backend && JAVA_HOME="C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot" PATH="$JAVA_HOME/bin:$PATH" ./mvnw -B -ntp verify`

## Final BUILD line

```
Tests run: 32, Failures: 0, Errors: 0, Skipped: 18
BUILD SUCCESS
Total time: 48.704 s
```

## AC Pass/Fail table

| Requirement | Test class / method | Result |
|---|---|---|
| F-AC1 — context loads, /actuator/health UP | `ApplicationContextIT#AC1_contextLoads_actuatorHealthIsUp` | SKIP (BUG-001) |
| F-AC2 — ArchUnit module boundaries | `ModuleBoundariesTest` (unit suite) | PASS |
| F-AC3a — no tenant → TenantNotResolvedException | `TenantEnforcementIT#AC3_noTenantSet_throwsTenantNotResolvedException` | SKIP (BUG-001) |
| F-AC3b — tenant set → persist and load | `TenantEnforcementIT#AC3_tenantSet_insertAndLoadSucceed` | SKIP (BUG-001) |
| F-AC3c — different tenant → row filtered | `TenantEnforcementIT#AC3_differentTenant_rowFilteredOut` | SKIP (BUG-001) |
| F-AC4a — rolled-back TX → no outbox row | `OutboxRelayIT#AC4a_rolledBackTx_noOutboxRowAndNothingPublished` | SKIP (BUG-001) |
| F-AC4b — committed TX → published once | `OutboxRelayIT#AC4b_committedTx_publishedExactlyOnce` | SKIP (BUG-001) |
| F-AC4c — relay crash → at-least-once + dedup | `OutboxRelayIT#AC4c_relayCrashMidBatch_atLeastOnce_consumerDedup` | SKIP (BUG-001) |
| F-AC4d — batch publish | `OutboxRelayIT#AC4_multipleBatchEvents_allPublishedOnce` | SKIP (BUG-001) |
| F-AC5 — image validator | `ImageValidatorTest` (unit suite, 7 tests) | PASS |
| F-AC6 — rate limiter 429 | `RateLimitIT#AC6_rateLimitExceeded_returns429WithRetryAfterAndProblemDetail` | SKIP (BUG-001) |
| F-AC7a — health UP when MySQL running | `HealthCheckIT#AC7_mysqlUp_healthIsUp` | SKIP (BUG-001) |
| F-AC7b — health DOWN when MySQL stopped | `HealthCheckIT#AC7_mysqlDown_healthIsDown` | SKIP (BUG-001) |
| F-AC8 LOCAL adapter | `LocalStorageContractIT` (7 tests) | PASS |
| F-AC8 AZURE_BLOB adapter | `AzureBlobStorageContractIT` (7 tests) | PASS |
| F-AC8 S3 adapter | `S3StorageContractIT` (7 tests) | SKIP (BUG-002) |

## Verdict

**FAIL** — Phase 1 acceptance criteria are NOT all passing.

- 2 of 8 ACs fully covered and green (F-AC2, F-AC5).
- 1 of 8 ACs partially covered and green (F-AC8: LOCAL + Azure pass; S3 skipped — BUG-002).
- 5 of 8 ACs are blocked by BUG-001 (missing pom.xml dependency).

## Bugs to resolve before PASS verdict

| ID | Severity | Owner | Description |
|---|---|---|---|
| BUG-001 | CRITICAL | backend-engineer | `backend/pom.xml` missing `org.springframework.boot:spring-boot-flyway`; `FlywayAutoConfiguration` absent; all Spring-context ITs fail with `missing table [audit_log]`. Fix: add the dependency (no version needed, BOM manages it). |
| BUG-002 | MEDIUM | devops-engineer | `minio/minio` image cannot be pulled on this runner (Docker Hub auth). Fix: provide Docker Hub credentials or mirror the image. |

## Notes on test infrastructure

- `application-it.yml` in `src/test/resources/` is correctly configured (Flyway enabled, locations correct, ddl-auto=validate). No change needed.
- `AbstractIntegrationTest` MySQL + Redis container wiring is correct. No change needed.
- MinIO image tag was updated from `latest` to `RELEASE.2024-11-07T00-52-20Z` (pinned, matching docker-compose).
- Once BUG-001 is fixed, remove `@Disabled` from: ApplicationContextIT, HealthCheckIT, OutboxRelayIT, RateLimitIT, TenantEnforcementIT.
- Once BUG-002 is fixed, remove `@Disabled` from S3StorageContractIT.
