# Security (initial outline)

> 🌐 [Português (fonte)](../pt-BR/security.md) · **English (translation)**

This document lists the security controls **that already exist in the code** in phase F0 and the **planned outline** for upcoming phases, per §10 of the [design document](design/2026-12-18-open-commerce-design.md). It will be expanded as authentication, checkout, payments, and deployment land in the repository.

Related documents: [Architecture](architecture.md) · [Layers](layers.md) · [Design document (§10)](design/2026-12-18-open-commerce-design.md)

---

## 1. What exists in the code today (F0)

| Control                             | Where                                                                                  | Current behavior                                                                                                                                                                                                                                               |
| ----------------------------------- | -------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Mandatory credentials outside `dev` | `backend/src/main/resources/application.yml`                                           | `POSTGRES_HOST`, `POSTGRES_DB`, `POSTGRES_USER`, and `POSTGRES_PASSWORD` have no defaults outside the `dev` profile (`POSTGRES_PORT` defaults to `5432`), preventing production from starting with local credentials by mistake.                               |
| Local defaults isolated in `dev`    | `backend/src/main/resources/application-dev.yml`, `.env.example`, `docker-compose.yml` | Hold local development values only (no real secrets). `application-dev.yml` warns never to use that profile in production.                                                                                                                                     |
| Minimal Actuator surface            | `backend/src/main/resources/application.yml`                                           | Exposes `health` only (`management.endpoints.web.exposure.include: health`).                                                                                                                                                                                   |
| Proxy headers                       | `backend/src/main/resources/application.yml`                                           | `server.forward-headers-strategy: framework` enabled for running behind a reverse proxy.                                                                                                                                                                       |
| Prevention of string-based SQL/JPQL | `backend/src/test/java/org/opencommerce/ArchitectureRulesTest.java`                    | Blocks `@Query`, `@NativeQuery`, `Named(Native)Query`, `create...Query(String...)`, `JdbcTemplate`, `NamedParameterJdbcTemplate`, and `JdbcClient` in production code.                                                                                         |
| Pinned Maven dependencies           | `backend/pom.xml`                                                                      | `maven-enforcer-plugin` bans `SNAPSHOT` dependencies and dynamic versions.                                                                                                                                                                                     |
| SHA-pinned GitHub Actions           | `.github/workflows/ci.yml` (`compile` job)                                             | CI fails if any `uses:` entry is not pinned to a full 40-hex commit SHA.                                                                                                                                                                                       |
| Least-privilege CI permissions      | `.github/workflows/ci.yml`                                                             | `permissions: contents: read`.                                                                                                                                                                                                                                 |
| Automated dependency updates        | `.github/dependabot.yml`                                                               | Configured in the repository to track updates.                                                                                                                                                                                                                 |
| Secrets encrypted in the database   | `backend/src/main/java/org/opencommerce/shared/crypto/AesGcmSecretCipher.java`         | `SecretCipher` encrypts with AES-256-GCM (random IV per value; tampering is detected on read). The key comes from `OPENCOMMERCE_ENCRYPTION_KEY` (32 bytes, Base64): there is no default outside `dev`, and the application does not start without a valid key. |
| Errors without internal details     | `backend/src/main/java/org/opencommerce/shared/web/GlobalExceptionHandler.java`        | Error responses as `ProblemDetail` (RFC 9457); an unexpected error returns 500 with a generic message, and the details stay in the log only.                                                                                                                   |

---

## 2. Secrets handling (decision)

- **Development secrets manager:** **Infisical** (maintainer decision recorded in design §3, §10, and §16). No Infisical config file lives in the repository yet; sandbox/environment credentials are meant to be injected via `infisical run -- ...`.
- **No secrets in version control:** passwords, API tokens, signing keys, and the A1 certificate are never committed to the repository or to `.env.example` (which contains names and local development defaults only).
- **Secrets stored in the database:** integration tokens (such as OAuth/refresh tokens) and the 2FA secret are stored encrypted with `SecretCipher` (section 1); the tables that hold them arrive in later phases. The A1 certificate must be mounted via secrets manager/environment rather than stored in plain text in the database.

---

## 3. Planned controls (NOT yet implemented)

None of the items below exist in `backend/pom.xml` or in the current code of the `develop` branch; they arrive in subsequent phases per the [roadmap](plans/2026-12-18-roadmap.md) and [design §10](design/2026-12-18-open-commerce-design.md):

- **Authentication and sessions:** server-side sessions (`HttpOnly`, `Secure`, `SameSite=Lax` cookie, CSRF protection, separate cookies for admin and customer), no JWT.
- **Admin:** password login, mandatory 2FA (TOTP), progressive lockout on failed attempts, roles (`owner`, `admin`, `operator`), and audit trail for admin actions.
- **Customer:** passwordless checkout and order access (6-digit e-mail code, short expiry, attempt and rate limits), plus ownership checks on every customer resource.
- **Price and stock integrity:** server-side recalculation of price, discount, shipping, and totals; atomic stock deduction/reservation under concurrency (concept proven in `backend/src/test/java/org/opencommerce/shared/persistence/QuerydslCompatibilityIT.java`); idempotent order creation.
- **Webhooks:** signature verification, confirmation by querying the provider API, and idempotency per event; webhook routes exempt from anti-bot challenges.
- **Input, rich text, and uploads:** Bean Validation on all DTOs, HTML sanitization against stored XSS, and content validation + image re-encoding (stripping EXIF).
- **Production infrastructure (phase F9):** VPS accepting traffic only from Cloudflare on ports 80/443 with _Full (strict)_ SSL, real client IP via `CF-Connecting-IP` in Nginx, `limit_req` on sensitive routes, HSTS/CSP/`X-Content-Type-Options`/`Referrer-Policy` headers, daily backups to a private bucket, and a pre-go-live security audit.
- **LGPD:** personal data export and anonymization while preserving historical and fiscal records.
