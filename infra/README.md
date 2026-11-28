# infra — Local dev stack

## Prerequisites

- Docker Desktop (or Docker Engine + Compose plugin) >= 24
- Ports free: 3306, 6379, 8081, 8025, 1025 (+ 9000/9001 for s3 profile; 10000-10002 for azure profile)

## First-time setup

```bash
cp infra/.env.example infra/.env
# Edit infra/.env — change every "changeme_*" value.
```

## Commands

```bash
# Start core services (MySQL, Redis, Keycloak, Mailpit)
docker compose -f infra/docker-compose.yml up -d

# Start core + MinIO (S3-compatible storage)
docker compose -f infra/docker-compose.yml --profile s3 up -d

# Start core + Azurite (Azure Blob emulator)
docker compose -f infra/docker-compose.yml --profile azure up -d

# Stop everything (keep volumes)
docker compose -f infra/docker-compose.yml down

# Stop and wipe all volumes (destructive)
docker compose -f infra/docker-compose.yml down -v

# Run the backend in dev mode (from repo root)
cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev

# Run all tests (Testcontainers spins its own containers)
cd backend && ./mvnw verify

# Run only the concurrency suite
cd backend && ./mvnw test -Dtest='*Concurrency*'
```

## Service URLs

| Service        | URL / address               | Notes                           |
|----------------|-----------------------------|---------------------------------|
| Backend        | http://localhost:8080       | Spring Boot app                 |
| Actuator       | http://localhost:8080/actuator/health | health + readiness    |
| Swagger UI     | http://localhost:8080/swagger-ui.html | dev/test only          |
| Keycloak admin | http://localhost:8081       | Realm: `qrmenu`                 |
| Mailpit UI     | http://localhost:8025       | Captured dev emails             |
| MySQL          | localhost:3306              | DB: `qrmenu`, user: `qrmenu`    |
| Redis          | localhost:6379              |                                 |
| MinIO console  | http://localhost:9001       | profile `s3` only               |
| Azurite        | http://localhost:10000      | profile `azure` only            |

## Storage providers

Set `APP_STORAGE_PROVIDER` in `infra/.env` (or override in `application-dev.yml`):

| Value         | Required env vars                                                                 | Dev setup                  |
|---------------|-----------------------------------------------------------------------------------|----------------------------|
| `LOCAL`       | `APP_STORAGE_LOCAL_ROOT`, `APP_STORAGE_PUBLIC_BASE_URL`                           | Default; no extra services |
| `S3`          | `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `APP_S3_BUCKET`, `APP_S3_REGION`, `APP_S3_ENDPOINT` (MinIO) | `--profile s3` |
| `AZURE_BLOB`  | `AZURE_STORAGE_CONNECTION_STRING`, `APP_AZURE_STORAGE_CONTAINER`                 | `--profile azure`          |

## Keycloak

- Realm `qrmenu` is auto-imported from `infra/keycloak/realm-qrmenu.json` on first start.
- Dev admin: `platform-admin@qrmenu.local` / `PlatformAdmin123!`
- Test client `qrmenu-test` has direct-access grants for integration tests. It must not exist in production.
- Backend confidential client: `qrmenu-backend` (secret in `infra/.env` → `KC_BACKEND_CLIENT_SECRET`).

## Secrets management

All secrets come from env vars. `.env` is git-ignored. For CI, set secrets as GitHub Actions repository secrets and reference them in the workflow.
