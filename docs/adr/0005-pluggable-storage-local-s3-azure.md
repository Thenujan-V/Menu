# ADR-0005: Pluggable file storage (LOCAL / S3 / AZURE_BLOB)

Status: Accepted
Date: 2026-11-28
Related decisions: D-17
Related docs: `docs/architecture.md` §3.6, SRS §10.2, §13, CLAUDE.md non-negotiable #9

## Context

Different operators will host the system on different clouds. The SRS suggests AWS S3 / Cloudflare R2, but we don't want to bake AWS into the domain. D-17 fixes the shape: three adapters behind a port, selected by config, no code change to switch. Uploads must go through the backend (validate, re-encode, strip EXIF) — no direct-to-cloud uploads.

## Decision

- Port: `StorageService { StorageKey put(InputStream, kind, contentType, tenant); SignedUrl signedGet(key, Duration); void delete(key); }` in `lk.qrmenu.shared.storage`.
- Adapters selected by `app.storage.provider` with `@ConditionalOnProperty`:
  - **LOCAL** (`app.storage.local.root`): Docker volume, served by the backend at `/media/{key}` with HMAC-signed short-lived URLs.
  - **S3**: AWS SDK v2 (also works with MinIO).
  - **AZURE_BLOB**: Azure Storage Blob SDK.
- Keys are backend-generated: `{restaurantPublicId}/{kind}/{ulid}.{ext}`. DB stores `(provider, key)`, never full URLs. Public URLs built at read time from `app.storage.public-base-url` / CDN.
- Upload pipeline (`ImageUploadValidator`):
  1. Enforce 5 MB max (CLAUDE.md #9).
  2. Check magic bytes; allow-list = `image/jpeg, image/png, image/webp`.
  3. Re-encode via `javax.imageio` to canonical format and strip EXIF (metadata removal).
  4. Produce thumb (256 wide) + full (1600 max) sizes.
  5. Hand to `StorageService.put(...)`.
- Deletion is async via outbox event `MEDIA_DELETE_REQUESTED`, so a failed delete never breaks the business tx.
- Moderation uses short-lived signed URLs (S3 pre-signed / Azure SAS / LOCAL HMAC) so leaked URLs expire quickly.
- Testcontainers coverage: temp dir for LOCAL, MinIO for S3, Azurite for Azure.

## Consequences

Positive:
- Switching provider is a config change. Migrating existing data is a scripted copy + DB update of the `provider` column.
- All image safety concerns (XSS via SVG, malformed JPEGs, EXIF leak) are centralized in one component.
- Local-dev onboarding doesn't require cloud credentials.

Negative:
- Three adapters to maintain; three Testcontainers in CI (slower). Acceptable; they run in parallel.
- Re-encoding removes some image quality. Acceptable for menu photos; original is never stored.
- Signed URLs need a reliable clock on the backend and the client within the signing TTL. Standard assumption.
