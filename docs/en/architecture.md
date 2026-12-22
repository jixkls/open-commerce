# open-commerce architecture

> 🌐 [Português (fonte)](../pt-BR/architecture.md) · **English (translation)**

This document describes the architecture **that currently exists in the code** (`develop` branch). Whenever this file diverges from the code, the code is the source of truth.

Related documents: [Layers](layers.md) · [Security](security.md) · [Design document](design/2026-12-18-open-commerce-design.md) · [Roadmap](plans/2026-12-18-roadmap.md)

---

## 1. Overview

`open-commerce` is a monorepo with a Spring Boot **modular monolith**, two TypeScript frontends, and end-to-end tests:

| Area                 | Path                                                 | Technology (current state)                                                                                                                                                                               |
| -------------------- | ---------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Backend              | `backend/`                                           | Java 25, Spring Boot 4.2.1, Spring Modulith 2.2.0, Maven Wrapper (`backend/mvnw`), PostgreSQL, Flyway, Spring Data JPA, QueryDSL (`io.github.openfeign.querydsl` fork), MapStruct 1.6.3, springdoc 3.3.0 |
| Admin panel          | `admin/`                                             | Vite, React, Tailwind CSS                                                                                                                                                                                |
| Reference storefront | `storefront/`                                        | Next.js (SSR)                                                                                                                                                                                            |
| API client           | `packages/api-client/`                               | OpenAPI spec exported by the backend (`packages/api-client/openapi.json`) and generated TypeScript types/client (`packages/api-client/src/schema.d.ts`, `packages/api-client/src/index.ts`)              |
| E2E tests            | `e2e/`                                               | Playwright (`e2e/playwright.config.ts`, `e2e/tests/smoke.spec.ts`)                                                                                                                                       |
| Local environment    | `docker-compose.yml`, `mise.toml`, `.env.example`    | `postgres:18-alpine`, `axllent/mailpit:v1.35.1`, and optional `apps` profile (`backend`, `admin`, `storefront`)                                                                                          |
| Automation & CI      | `.github/workflows/ci.yml`, `.github/dependabot.yml` | GitHub Actions (5 jobs) and Dependabot                                                                                                                                                                   |

The root `package.json` manages the JS workspaces (`admin`, `storefront`, `e2e`, `packages/*`) with Yarn `4.19.0`. CI (`.github/workflows/ci.yml`) runs Node `26.15.1`, corepack `0.37.0`, and Java `25` (Temurin), kept in sync with `mise.toml`.

### What actually runs today

- The backend exposes a single functional endpoint: `GET /api/store/meta`, implemented in `backend/src/main/java/org/opencommerce/shared/web/MetaController.java`, returning `StoreMetaResponse` (`name` and `currency`) read from `StoreProperties` (`opencommerce.store`, defaults `"open-commerce"` and `"BRL"`).
- Actuator exposes only `health` (`/actuator/health`), configured in `backend/src/main/resources/application.yml`.
- The storefront (`storefront/src/app/page.tsx`) and admin (`admin/src/App.tsx`) consume `/api/store/meta` to display the store name.
- There are no domain tables yet. The migrations in `backend/src/main/resources/db/migration/` only create the shared foundation: `V1__baseline.sql`, `V2__audit_revision.sql` (Envers revisions), `V3__event_publication.sql` (Spring Modulith events) and `V4__append_only_guard.sql` (protection for history tables). The tables planned for Milestone 1 are in the [data model](design/2026-12-21-database-model.md).

---

## 2. Modules and boundaries (Spring Modulith)

The entry point is `backend/src/main/java/org/opencommerce/OpenCommerceApplication.java`. Every top-level package under `org.opencommerce` is a module declared via `@ApplicationModule` in its `package-info.java`.

There are **15 modules** today. Only `shared` is marked `ApplicationModule.Type.OPEN` (accessible to all others); the remaining 14 are closed by default and currently contain only `package-info.java`:

| Module         | `displayName`  | Type             | Path                                                                    | Declared responsibility                                                                                                                    |
| -------------- | -------------- | ---------------- | ----------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------ |
| `cart`         | `Cart`         | closed (default) | `backend/src/main/java/org/opencommerce/cart/package-info.java`         | Shopping cart                                                                                                                              |
| `catalog`      | `Catalog`      | closed (default) | `backend/src/main/java/org/opencommerce/catalog/package-info.java`      | Product, variant, category, images and stock (Store world)                                                                                 |
| `channel`      | `Channel`      | closed (default) | `backend/src/main/java/org/opencommerce/channel/package-info.java`      | `SalesChannel` contract for external sales channels                                                                                        |
| `content`      | `Content`      | closed (default) | `backend/src/main/java/org/opencommerce/content/package-info.java`      | Blog and 301 redirects                                                                                                                     |
| `customer`     | `Customer`     | closed (default) | `backend/src/main/java/org/opencommerce/customer/package-info.java`     | Individual and business customers, addresses and account                                                                                   |
| `fiscal`       | `Fiscal`       | closed (default) | `backend/src/main/java/org/opencommerce/fiscal/package-info.java`       | `FiscalIssuer` contract and its `java-nfe` implementation (Sefaz)                                                                          |
| `identity`     | `Identity`     | closed (default) | `backend/src/main/java/org/opencommerce/identity/package-info.java`     | Admin users, customer authentication, roles, 2FA and audit                                                                                 |
| `marketing`    | `Marketing`    | closed (default) | `backend/src/main/java/org/opencommerce/marketing/package-info.java`    | Coupons and banners                                                                                                                        |
| `notification` | `Notification` | closed (default) | `backend/src/main/java/org/opencommerce/notification/package-info.java` | Transactional e-mails and the log of the ones sent                                                                                         |
| `order`        | `Order`        | closed (default) | `backend/src/main/java/org/opencommerce/order/package-info.java`        | Checkout, order, state machine, stock reservation and returns                                                                              |
| `payment`      | `Payment`      | closed (default) | `backend/src/main/java/org/opencommerce/payment/package-info.java`      | `PaymentGateway` contract and its Mercado Pago implementation                                                                              |
| `review`       | `Review`       | closed (default) | `backend/src/main/java/org/opencommerce/review/package-info.java`       | Product reviews and moderation                                                                                                             |
| `shared`       | `Shared`       | `OPEN`           | `backend/src/main/java/org/opencommerce/shared/package-info.java`       | Base classes, errors, security and cross-cutting utilities (contains `config/`, `crypto/`, `error/`, `event/`, `persistence/`, and `web/`) |
| `shipping`     | `Shipping`     | closed (default) | `backend/src/main/java/org/opencommerce/shipping/package-info.java`     | `ShippingProvider` contract, its Melhor Envio implementation and tracking                                                                  |
| `storage`      | `Storage`      | closed (default) | `backend/src/main/java/org/opencommerce/storage/package-info.java`      | File storage (local disk or S3/R2)                                                                                                         |

### How boundaries work today

- In Spring Modulith, a closed module only exposes types in its root package or subpackages annotated with `@NamedInterface`. There are **no** `api/` subpackages or `@NamedInterface` declarations in the repository yet because domain modules have no classes yet.
- Internal subpackages (for example, `internal`) cannot be accessed by other modules. A deliberately invalid fixture lives in `backend/src/test/java/org/testfixture/violation/` (`ViolationFixtureApplication.java`, `a/AService.java`, `b/BService.java`, `b/internal/BSecret.java`).
- When a module needs to expose services, DTOs, or events to another module, it must do so through its public API (never exposing entities or repositories).
- **Events between modules:** Spring Modulith's Event Publication Registry is active (`spring-modulith-starter-jdbc` in `backend/pom.xml`, `event_publication` table created by `V3__event_publication.sql`). An event is stored in the same transaction as the code that publishes it; `backend/src/main/java/org/opencommerce/shared/event/EventResubmissionJob.java` resubmits the failed ones, and the staleness monitor (`spring.modulith.events.staleness` in `backend/src/main/resources/application.yml`) marks as failed the ones stuck for more than 5 minutes. A listener that runs past that window is resubmitted in parallel, so listeners must be short and idempotent.

### How to pick the right module for new code

1. Cross-cutting code without domain business rules (global config, shared infrastructure, common utilities) goes into `shared`.
2. Domain features follow the table above (e.g., coupon rules in `marketing`; shipping rules in `shipping`; e-mail delivery in `notification`; authentication and roles in `identity`).
3. To choose the **subpackage/layer** inside that module, see [layers.md](layers.md).

---

## 3. Persistence and history

### What exists in the code today

- **Flyway owns the schema:** `spring.flyway.locations: classpath:db/migration` and `spring.jpa.hibernate.ddl-auto: validate` in `backend/src/main/resources/application.yml`. Hibernate never creates or alters tables; startup fails if entities and schema diverge.
- **Open Session in View disabled:** `spring.jpa.open-in-view: false` in `backend/src/main/resources/application.yml`.
- **Baseline migration:** `backend/src/main/resources/db/migration/V1__baseline.sql` runs `SELECT 1;` and documents two rules in comments for future migrations: foreign keys always use `ON DELETE RESTRICT`, and audited entities ship their `*_aud` table in the same migration. `ForeignKeyPolicyIT` forbids `CASCADE` and `SET NULL` on foreign keys (section 5); the `*_aud` rule has no test yet.
- **Base entity:** `backend/src/main/java/org/opencommerce/shared/persistence/BaseEntity.java` gives every entity a UUIDv7 `id`, UTC `created_at`/`updated_at` and `@Version` (optimistic locking).
- **Hibernate Envers:** `hibernate-envers` in `backend/pom.xml`, audit tables with the `_aud` suffix (`org.hibernate.envers.audit_table_suffix` in `backend/src/main/resources/application.yml`) and revisions in the `audit_revision` table (`V2__audit_revision.sql`). `AuditRevisionListener` records on each revision who made the change, through `CurrentActorProvider`; until login exists, the default `SystemActorProvider` records `system`.
- **Append-only history:** `V4__append_only_guard.sql` creates the `forbid_update_delete()` function. Each history table uses two triggers with it: `BEFORE UPDATE OR DELETE ... FOR EACH ROW` and `BEFORE TRUNCATE ... FOR EACH STATEMENT`.
- **QueryDSL (OpenFeign fork):** `querydsl-bom` `7.8.2` and `querydsl-apt` `7.8` (classifier `jpa`) in `backend/pom.xml`, plus the `JPAQueryFactory` bean in `backend/src/main/java/org/opencommerce/shared/persistence/QuerydslConfig.java`. Compatibility with Hibernate/Spring Boot 4 and real PostgreSQL is verified by `backend/src/test/java/org/opencommerce/shared/persistence/QuerydslCompatibilityIT.java`, including conditional updates (`where quantity >= 5`).
- **No string queries:** enforced by `backend/src/test/java/org/opencommerce/ArchitectureRulesTest.java` (details in [layers.md](layers.md)).
- **Real PostgreSQL in tests:** `backend/src/test/java/org/opencommerce/TestcontainersConfiguration.java` provides the container database used by `*IT` tests.

### Planned in the design, not in the code yet

- **Domain tables**, soft deletes and the `*_aud` table of each master record arrive with the features, following the [data model](design/2026-12-21-database-model.md).
- The **fallback plan** in design §3, if QueryDSL hits a limitation later, is the JPA Criteria API — already allowed by `ArchitectureRulesTest.java`.

---

## 4. API contract

- `backend/src/main/java/org/opencommerce/shared/config/OpenApiConfig.java` sets the title (`open-commerce API`), version (`v1`), and server `/`.
- `backend/src/main/resources/application.yml` enables `springdoc.writer-with-order-by-keys: true` and `springdoc.writer-with-default-pretty-printer: true` for deterministic output.
- `backend/src/test/java/org/opencommerce/OpenApiExportIT.java` asserts that two consecutive `/v3/api-docs` calls produce identical bytes, checks `/api/store/meta` and `servers[0].url == "/"`, and writes `packages/api-client/openapi.json`.
- `yarn api:generate` (in `package.json`) regenerates the TypeScript client under `packages/api-client/`, and the `contract` job in `.github/workflows/ci.yml` fails if the committed client is out of date.

---

## 5. Rules enforced by the build and CI

| Rule                                                                                                               | Enforced by                                                                                                                             | Details                                                                                                                                                                                         |
| ------------------------------------------------------------------------------------------------------------------ | --------------------------------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Exact list of 15 modules and boundary integrity                                                                    | `backend/src/test/java/org/opencommerce/ModularityTest.java` (`verifiesModuleStructure`, `detectsIllegalCrossModuleAccess`)             | Runs `ApplicationModules.of(OpenCommerceApplication.class).verify()` and proves violation detection against `backend/src/test/java/org/testfixture/violation/ViolationFixtureApplication.java`. |
| No `@Query`, `@NativeQuery`, `NamedQuery`, or `NamedNativeQuery` (Jakarta or Hibernate) in production code         | `backend/src/test/java/org/opencommerce/ArchitectureRulesTest.java` (`NO_STRING_QUERY_ANNOTATIONS`, `productionCodeHasNoStringQueries`) | Scope: `org.opencommerce` excluding tests; proven with fixtures in `backend/src/test/java/org/testfixture/forbidden/`.                                                                          |
| No `create...Query(String...)` on `EntityManager` or subtypes (e.g. `Session`)                                     | `backend/src/test/java/org/opencommerce/ArchitectureRulesTest.java` (`NO_STRING_QUERY_CREATION`, `criteriaQueryIsAllowed`)              | Criteria API overloads are allowed and verified with `CriteriaQueryCaller.java` and `CriteriaModificationCaller.java`.                                                                          |
| No `JdbcTemplate`, `NamedParameterJdbcTemplate`, or `JdbcClient` in production code                                | `backend/src/test/java/org/opencommerce/ArchitectureRulesTest.java` (`NO_JDBC_TEMPLATE`)                                                | Proven with `JdbcTemplateUser.java`, `NamedParameterJdbcTemplateUser.java`, and `JdbcClientUser.java`.                                                                                          |
| QueryDSL compatibility and atomic conditional update on PostgreSQL                                                 | `backend/src/test/java/org/opencommerce/shared/persistence/QuerydslCompatibilityIT.java`                                                | Uses Testcontainers, `backend/src/test/java/org/testfixture/spike/`, and `backend/src/test/resources/db/testfixture/spike/V9001__spike_item.sql`.                                               |
| No foreign key uses `CASCADE` or `SET NULL`                                                                        | `backend/src/test/java/org/opencommerce/shared/persistence/ForeignKeyPolicyIT.java` (`noForeignKeyCascadesOrSetsNull`)                  | Queries `information_schema.referential_constraints` and fails if any FK uses `CASCADE` or `SET NULL`.                                                                                          |
| An entity that diverges from the schema prevents startup                                                           | `backend/src/test/java/org/opencommerce/shared/persistence/SchemaValidationIT.java` (`contextFailsWhenEntityHasUnmappedColumn`)         | Starts a test application with a column missing from the database and requires `SchemaManagementException`.                                                                                     |
| History tables reject `UPDATE`, `DELETE` and `TRUNCATE`                                                            | `backend/src/test/java/org/opencommerce/shared/persistence/AppendOnlyGuardIT.java` (`allowsInsertAndForbidsUpdateAndDelete`)            | Uses the `sample_history` table from `backend/src/test/resources/db/testfixture/base/V9100__sample_record.sql`.                                                                                 |
| Base entity with UUIDv7, timestamps, version, Envers revision with author and optimistic locking                   | `backend/src/test/java/org/opencommerce/shared/persistence/BaseEntityIT.java`                                                           | `assignsUuidV7TimestampsAndVersion`, `recordsEnversRevisionWithActor` and `concurrentUpdateThrowsOptimisticLockException`.                                                                      |
| An event completes after commit, a failed one is resubmitted, and a slow listener is not resubmitted while it runs | `backend/src/test/java/org/opencommerce/shared/event/EventPublicationIT.java`                                                           | `completesPublicationAfterCommit`, `failedListenerIsResubmitted` and `slowListenerIsNotResubmittedWhileProcessing`.                                                                             |
| AES-256-GCM encryption of secrets and key validated at startup                                                     | `backend/src/test/java/org/opencommerce/shared/crypto/AesGcmSecretCipherTest.java`                                                      | Round trip, tampering detected, key with invalid length or Base64, and an application that does not start without a valid key outside `dev`.                                                    |
| API errors as `ProblemDetail` (RFC 9457), no internal details on 500                                               | `backend/src/test/java/org/opencommerce/shared/web/GlobalExceptionHandlerTest.java`                                                     | 422, 404, validation 400, malformed JSON (400), unknown route (404), wrong method (405) and unexpected error (500).                                                                             |
| Startup with `ddl-auto: validate`, Actuator `UP`, and every Flyway migration applied                               | `backend/src/test/java/org/opencommerce/OpenCommerceApplicationIT.java`                                                                 | Runs against real PostgreSQL via Testcontainers.                                                                                                                                                |
| `dev` profile starts healthy and delivers e-mail to Mailpit                                                        | `backend/src/test/java/org/opencommerce/DevProfileIT.java`                                                                              | Starts `axllent/mailpit:v1.35.1` via Testcontainers and verifies `/actuator/health` plus Mailpit API delivery.                                                                                  |
| `GET /api/store/meta` contract                                                                                     | `backend/src/test/java/org/opencommerce/shared/web/MetaControllerTest.java`                                                             | `@WebMvcTest` slice checking `name: "open-commerce"` and `currency: "BRL"`.                                                                                                                     |
| No `SNAPSHOT` dependencies or dynamic Maven versions                                                               | `maven-enforcer-plugin` in `backend/pom.xml` (`requireReleaseDeps`, `banDynamicVersions`)                                               | Runs during Maven builds in the `compile` and `build` CI jobs.                                                                                                                                  |
| `*IT` integration tests run during `verify`/`install`                                                              | `maven-failsafe-plugin` in `backend/pom.xml`                                                                                            | Without it, `*IT` tests would be skipped silently.                                                                                                                                              |
| GitHub Actions pinned by full 40-hex commit SHA                                                                    | `compile` job in `.github/workflows/ci.yml`                                                                                             | Scans `uses:` lines in `.github/workflows/*.yml` before compiling.                                                                                                                              |
| JS workspace lint, typecheck, tests, and build                                                                     | `frontend` job in `.github/workflows/ci.yml`                                                                                            | Runs `yarn install --immutable` and `yarn ci`.                                                                                                                                                  |
| Deterministic OpenAPI and up-to-date TypeScript client                                                             | `backend/src/test/java/org/opencommerce/OpenApiExportIT.java` + `contract` job in `.github/workflows/ci.yml`                            | Runs `OpenApiExportIT` and `yarn api:generate`; fails on any diff in `packages/api-client`.                                                                                                     |
| Full containerized stack, SSR, `/api/store/meta` 200, no `>= 500` API responses or console errors                  | `e2e` job in `.github/workflows/ci.yml` + `e2e/tests/smoke.spec.ts`                                                                     | Runs `docker compose --profile apps up -d --build --wait --wait-timeout 600` and `yarn workspace e2e test` with `e2e/playwright.config.ts`.                                                     |

In `backend/pom.xml`, `maven-compiler-plugin` configures three annotation processors: `querydsl-apt` (`7.8`, classifier `jpa`), `jakarta.persistence-api` (version managed by the Spring Boot parent), and `mapstruct-processor` (`1.6.3`).
