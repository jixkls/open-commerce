# F0 Foundation: implementation plan

> 🌐 **English** (translation) · [Português (source)](../../pt-BR/plans/2026-12-18-f0-foundation.md) — if the two differ, the Portuguese version prevails.

> **For agents:** required sub-skill: use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to execute this plan task by task. Steps use checkboxes (`- [ ]`).

**Goal:** get the monorepo ready to receive features. A clean clone, followed by `mise install`, `docker compose` and `./mvnw verify`, must produce a verified modular backend, a typed OpenAPI contract consumed by admin and storefront, smoke E2E tests and a green CI.

**Architecture:** Spring Boot modular monolith (Approach A from §4), with package-based modules verified by Spring Modulith and architecture rules in ArchUnit. Persistence with Spring Data JPA, QueryDSL, Flyway and `ddl-auto=validate`. The frontends (Vite and Next.js) consume a TypeScript client generated from OpenAPI, in a Yarn workspace.

**Stack:** Java 25 (Temurin 25.0.5.1), Spring Boot 4.2.1, Spring Modulith 2.2.0, QueryDSL (`querydsl-bom` 7.8.2), springdoc 3.3.0, MapStruct 1.6.3, PostgreSQL 18, Testcontainers 2, Node 26.15.1 + corepack, Yarn 4, Vite, React, Tailwind, Next.js, openapi-typescript, openapi-fetch, Vitest, Playwright.

**Spec:** `docs/en/design/2026-12-18-open-commerce-design.md`. **Roadmap:** `docs/en/plans/2026-12-18-roadmap.md` (cards F0-1 to F0-11).

## Global constraints
- Base package: `io.github.jixkls.opencommerce`. groupId `io.github.jixkls`, artifactId `open-commerce-backend`.
- **Test fixtures** (fake entities and applications) live **outside** the base package, in `io.github.jixkls.testfixture.*`, so the entity scan and Modulith never pick them up by accident.
- **Native SQL and string JPQL are forbidden.** ArchUnit enforces this (Task 3). The only handwritten SQL lives in `db/migration/V*__*.sql`.
- `spring.jpa.hibernate.ddl-auto=validate` in all profiles.
- **FKs are always `ON DELETE RESTRICT`.** An IT enforces this (Task 4).
- Code, database and API in English; Brazilian terms stay as they are. API prefixes: `/api/store/**`, `/api/admin/**` and `/api/webhooks/**`.
- Errors in `application/problem+json`, with `type` = `https://open-commerce.dev/problems/<code-in-kebab-case>`.
- **Module exposure:** the public part of a module lives in the `<module>.api` subpackage, annotated with `@NamedInterface("api")`. It contains the facade interfaces (`XxxApi`), the public DTOs and the events. Everything else (`controller`, `service`, `repository`, `entity`, `mapper`, `helper`, `integration`, `config`) is internal.
- Every `@Audited` entity gets its `<table>_aud` table in the **same** migration.
- Development requires no external account. F0 has no integrations.
- Every `*IT` runs in `./mvnw verify`, through Failsafe.
- Commits **in English**: `feature(scopeInCamelCase): Objective title`. Code and tests in separate commits (code first, then tests), without breaking the build. No `Co-Authored-By`.

## Review focus
1. **`./mvnw verify` green without running the ITs:** this is the biggest false-positive risk. Expected: the `verify` log lists the `*IT` classes (Task 2, Step 8).
2. **Outdated TypeScript client or non-deterministic spec:** expected: two consecutive exports are identical, and the contract job fails only when the DTO changes without regenerating the client (Tasks 5 and 9).
3. **Module crossing a boundary or forbidden query:** expected: the build breaks (Task 3, negative tests).
4. **Entity and migration out of sync:** expected: the context does not start (Task 4, `SchemaValidationIT`).
5. **Unexpected error leaking details:** expected: 500 with a generic `ProblemDetail` (Task 4, `unexpectedErrorHidesDetails`).

---

### Task 1: Toolchain and monorepo (card F0-1)

**Files:** create `mise.toml`, `package.json` (root), `.yarnrc.yml`, `.gitignore`, `.editorconfig`, `README.md`, `CONTRIBUTING.md`

**Interfaces:**
- Produces: the Yarn workspaces `admin`, `storefront`, `e2e` and `packages/*` (**exact** package names: `admin`, `storefront`, `e2e`, `@open-commerce/api-client`).
- Produces the root scripts:
  - `"ci": "yarn workspaces foreach -A --topological-dev run ci"`;
  - `"api:generate": "yarn workspace @open-commerce/api-client generate"`.
- Each workspace defines its own `ci` (lint, typecheck, test and build).

- [ ] **Step 1:** `mise.toml` with `java = "temurin-25.0.5.1+2.0.LTS"`, `node = "26.15.1"` and `"npm:corepack" = "<latest stable>"`, because Node 26 does not ship corepack.
- [ ] **Step 2:** root `package.json`: `"private": true`, `"packageManager": "yarn@4.<latest stable>"`, `"workspaces": ["admin", "storefront", "e2e", "packages/*"]` and the scripts above. `.yarnrc.yml` with `nodeLinker: node-modules`.
- [ ] **Step 3:** `.gitignore` covering `target/`, `node_modules/`, `.next/`, `dist/`, `.env`, `*.pfx`, `.idea/`, `media/`, `test-results/` and `playwright-report/`.
- [ ] **Step 4:** `README.md` with prerequisites (mise and Docker) and startup commands, noting that integration tests need Docker running. `CONTRIBUTING.md` with the commit and branch conventions (`feature/AUR-<n>-...` for maintainers, `feature/<description>` for external contributors).
- [ ] **Step 5: Verify.** `mise install && corepack enable && mise exec -- java -version && yarn --version`. Expected: `25.0.5.1` and Yarn `4.x`.
- [ ] **Step 6: Commit** `feature(monorepo): Set up monorepo toolchain and workspaces`.

### Task 2: Backend and QueryDSL spike (card F0-2)

**Files:**
- Create:
  - `backend/pom.xml`;
  - Maven Wrapper (`backend/mvnw`, `.mvn/wrapper/`), generated with `mise exec maven@3.9 -- mvn -N wrapper:wrapper -Dmaven=3.9.<latest>`;
  - `backend/src/main/java/io/github/jixkls/opencommerce/OpenCommerceApplication.java`;
  - `.../shared/persistence/QuerydslConfig.java`;
  - `application.yml`;
  - `db/migration/V1__baseline.sql`.
- Test:
  - `backend/src/test/java/io/github/jixkls/opencommerce/TestcontainersConfiguration.java`;
  - `.../shared/persistence/QuerydslCompatibilityIT.java`;
  - fixture `backend/src/test/java/io/github/jixkls/testfixture/spike/SpikeItem.java` and `SpikeItemRepository.java`;
  - test migration `backend/src/test/resources/db/testfixture/spike/V9001__spike_item.sql`.

**Interfaces:**
- Produces `TestcontainersConfiguration`, a `@TestConfiguration(proxyBeanMethods = false)` with an `org.testcontainers.postgresql.PostgreSQLContainer` bean (`postgres:18-alpine`) annotated with `@ServiceConnection`. Every IT `@Import`s it.
- Produces the `JPAQueryFactory` bean in `QuerydslConfig`.

- [ ] **Step 1:** `pom.xml` with parent `spring-boot-starter-parent:4.2.1` and `java.version` 25. In `dependencyManagement`: `io.github.openfeign.querydsl:querydsl-bom:7.8.2`. Dependencies:
  - **main:** `spring-boot-starter-webmvc`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`, `spring-boot-starter-actuator`, `spring-boot-starter-flyway`, `flyway-database-postgresql`, `postgresql`, `io.github.openfeign.querydsl:querydsl-jpa` (BOM version) and `org.mapstruct:mapstruct:1.6.3`;
  - **tests:** `spring-boot-starter-test`, `spring-boot-starter-data-jpa-test`, `spring-boot-starter-webmvc-test`, `spring-boot-testcontainers` and `org.testcontainers:testcontainers-postgresql`.

  In `maven-compiler-plugin`, under `annotationProcessorPaths`, with **explicit** versions via properties:
  - `io.github.openfeign.querydsl:querydsl-apt:7.8`, classifier `jpa` (the apt artifact has no 7.8.2);
  - `jakarta.persistence:jakarta.persistence-api:${jakarta-persistence.version}`;
  - `org.mapstruct:mapstruct-processor:1.6.3`.

  Declare `maven-failsafe-plugin` in `<build><plugins>`, with the `integration-test` and `verify` goals.
- [ ] **Step 2:** `application.yml` with `spring.jpa.hibernate.ddl-auto: validate`, `spring.jpa.open-in-view: false` and `spring.flyway.locations: classpath:db/migration`. `V1__baseline.sql` with only a comment.
- [ ] **Step 3: Write the failing test.** `QuerydslCompatibilityIT` is a `@DataJpaTest` with `@AutoConfigureTestDatabase(replace = NONE)` and `@Import({TestcontainersConfiguration.class, QuerydslConfig.class})`. It has `@EntityScan("io.github.jixkls.testfixture.spike")`, `@EnableJpaRepositories("io.github.jixkls.testfixture.spike")` and the property `spring.flyway.locations=classpath:db/migration,classpath:db/testfixture/spike`. In other words, the spike runs **with Flyway and `validate`**.
  ```java
  @Test void filtersAndOrdersWithGeneratedQClass() {
      repository.saveAll(List.of(new SpikeItem("b", 20), new SpikeItem("a", 10), new SpikeItem("c", 5)));
      var item = QSpikeItem.spikeItem;
      assertThat(queryFactory.select(item.name).from(item).where(item.quantity.goe(10))
          .orderBy(item.name.asc()).fetch()).containsExactly("a", "b");
  }
  @Test void conditionalUpdateRefusesWhenInsufficient() {
      var saved = repository.saveAndFlush(new SpikeItem("x", 3));
      var item = QSpikeItem.spikeItem;
      assertThat(queryFactory.update(item).set(item.quantity, item.quantity.subtract(5))
          .where(item.id.eq(saved.getId()), item.quantity.goe(5)).execute()).isZero();
  }
  @Test void conditionalUpdateAppliesWhenSufficient() {
      var saved = repository.saveAndFlush(new SpikeItem("y", 5));
      var item = QSpikeItem.spikeItem;
      assertThat(queryFactory.update(item).set(item.quantity, item.quantity.subtract(5))
          .where(item.id.eq(saved.getId()), item.quantity.goe(5)).execute()).isEqualTo(1);
      entityManager.clear();
      assertThat(repository.findById(saved.getId()).orElseThrow().getQuantity()).isZero();
  }
  ```
- [ ] **Step 4: Run.** `cd backend && ./mvnw -Dit.test=QuerydslCompatibilityIT verify`. Expected: FAIL, because `QSpikeItem` and `QuerydslConfig` do not exist yet.
- [ ] **Step 5: Implement** `QuerydslConfig`, the `SpikeItem` entity (`id` `Long` with `GENERATED ALWAYS AS IDENTITY` in the migration and `@GeneratedValue(strategy = IDENTITY)`, `name`, `quantity`), the repository and the `V9001` migration.
- [ ] **Step 6: Run.** The same command. Expected: PASS and `QSpikeItem.java` generated in `target/generated-test-sources`.
- [ ] **Step 7: If it fails due to incompatibility with Hibernate 7,** stop, record the exact error on the card and open the plan B card (Criteria API with metamodel, §3).
- [ ] **Step 8: Verify.** `./mvnw verify`. Expected: the Failsafe log shows `Running io.github.jixkls.opencommerce.shared.persistence.QuerydslCompatibilityIT` with 3 tests passing.
- [ ] **Step 9: Commits.** `feature(backend): Create Spring Boot skeleton with Flyway and QueryDSL` and `feature(backend): Add QueryDSL compatibility test with Hibernate 7`.

### Task 3: Modules, boundaries and architecture rules (card F0-3)

**Files:**
- Create: `package-info.java` in `catalog`, `customer`, `cart`, `order`, `payment`, `shipping`, `fiscal`, `marketing`, `content`, `review`, `notification`, `storage`, `channel`, `identity` and `shared`.
- Modify: `pom.xml` (BOM `spring-modulith-bom:2.2.0`, `spring-modulith-starter-core`, `spring-modulith-starter-test`; ArchUnit comes with Modulith).
- Test:
  - `backend/src/test/java/io/github/jixkls/opencommerce/ModularityTest.java`;
  - `.../ArchitectureRulesTest.java`;
  - fixture `backend/src/test/java/io/github/jixkls/testfixture/violation/` with `ViolationFixtureApplication` (`@Modulithic`), module `a` (with `AService`, which imports `b.internal.BSecret`) and module `b`;
  - fixture `.../testfixture/forbidden/ForbiddenQueryRepository.java`.

**Interfaces:**
- Produces `shared` as `@ApplicationModule(type = Type.OPEN)`. The other modules are closed and expose only `<module>.api` (`@NamedInterface("api")` in the subpackage's `package-info`, created when the module has an API).
- Produces the ArchUnit rules, which apply to `io.github.jixkls.opencommerce..`:
  - using the annotations `org.springframework.data.jpa.repository.Query` and `NativeQuery` is forbidden;
  - calling `EntityManager.createNativeQuery`, `createQuery(String)` and `createQuery(String, Class)` is forbidden;
  - depending on `org.springframework.jdbc.core.JdbcTemplate` and `NamedParameterJdbcTemplate` is forbidden.

- [ ] **Step 1: Write the tests.**
  ```java
  // ModularityTest
  @Test void verifiesModuleStructure() {
      var modules = ApplicationModules.of(OpenCommerceApplication.class);
      assertThat(modules.stream().map(ApplicationModule::getIdentifier).map(Object::toString))
          .containsExactlyInAnyOrder("catalog","customer","cart","order","payment","shipping","fiscal",
              "marketing","content","review","notification","storage","channel","identity","shared");
      modules.verify();
  }
  @Test void detectsIllegalCrossModuleAccess() {
      var fixture = ApplicationModules.of(ViolationFixtureApplication.class, new ImportOption.OnlyIncludeTests());
      assertThatThrownBy(fixture::verify).isInstanceOf(Violations.class);
  }
  // ArchitectureRulesTest
  @Test void productionCodeHasNoStringQueries() { NO_STRING_QUERIES.check(productionClasses); }
  @Test void ruleCatchesForbiddenQuery() {
      assertThatThrownBy(() -> NO_STRING_QUERIES.check(classesOf(ForbiddenQueryRepository.class)))
          .isInstanceOf(AssertionError.class);
  }
  ```
- [ ] **Step 2: Run.** `./mvnw -Dtest='ModularityTest,ArchitectureRulesTest' test`. Expected: FAIL.
- [ ] **Step 3: Implement** the `package-info.java` files with `@ApplicationModule(displayName = "...")`, the rules in `ArchitectureRulesTest` (the `NO_STRING_QUERIES` constant and the others) and the fixtures.
- [ ] **Step 4: Run.** Expected: PASS on all of them.
- [ ] **Step 5: Commits.** `feature(modules): Declare application modules with Spring Modulith` and `feature(modules): Add module boundary verification and architecture rules`.

### Task 4: Shared foundation (card F0-4)

**Files:**
- Create in `shared/`:
  - `persistence/BaseEntity.java`, `persistence/AuditRevision.java`, `persistence/AuditRevisionListener.java`;
  - `persistence/CurrentActorProvider.java`, `persistence/SystemActorProvider.java`;
  - `crypto/SecretCipher.java`, `crypto/AesGcmSecretCipher.java`;
  - `web/GlobalExceptionHandler.java`;
  - `error/BusinessException.java`, `error/NotFoundException.java`;
  - `event/EventResubmissionConfig.java`.
- Create the migrations:
  - `db/migration/V2__audit_revision.sql`;
  - `V3__event_publication.sql`;
  - `V4__append_only_guard.sql`.
- Modify: `pom.xml` (`hibernate-envers`, `spring-modulith-starter-jdbc`, `awaitility` in test scope) and `application.yml`.
- Test (fixtures in `io.github.jixkls.testfixture.base`, with the migration `db/testfixture/base/V9100__sample_record.sql`, which creates `sample_record`, `sample_record_aud` and `sample_history`):
  - `shared/persistence/BaseEntityIT.java`;
  - `shared/persistence/SchemaValidationIT.java`;
  - `shared/persistence/ForeignKeyPolicyIT.java`;
  - `shared/persistence/AppendOnlyGuardIT.java`;
  - `shared/crypto/AesGcmSecretCipherTest.java`;
  - `shared/web/GlobalExceptionHandlerTest.java`;
  - `shared/event/EventPublicationIT.java`.

**Interfaces:**
- Produces:
  - `abstract class BaseEntity { UUID id; Instant createdAt; Instant updatedAt; long version; }`, with `@UuidGenerator(style = UuidGenerator.Style.VERSION_7)` and `@Version`. The columns are `id uuid`, `created_at timestamptz` and `updated_at timestamptz`.
  - `AuditRevision` (`@RevisionEntity(AuditRevisionListener.class)`, table `audit_revision`), with `id bigint generated always as identity` (`@GeneratedValue(IDENTITY)`), `revision_timestamp bigint` and `changed_by varchar(100) not null`. Envers uses the `_aud` suffix.
  - `interface CurrentActorProvider { String currentActor(); }`. The default, `SystemActorProvider` (`@ConditionalOnMissingBean`), returns `"system"`.
  - `interface SecretCipher { String encrypt(String plain); String decrypt(String cipherText); }`. The implementation is AES-256-GCM with a random 12-byte IV per value (Base64 output `iv||ciphertext`). The key comes from `opencommerce.security.encryption-key` (32 bytes in Base64), and the application does not start without it outside the `dev`/test profile.
  - `BusinessException(String code, String message)` → 422, and `NotFoundException(String code, String message)` → 404. The `type` is `https://open-commerce.dev/problems/<code>`.
  - The Modulith event registry has the `event_publication` table copied **from `schemas/v2/schema-postgresql.sql`** in the `spring-modulith-events-jdbc` 2.2.0 jar, without the `_archive` table. Scheduled resubmission of failed publications (`FailedEventPublications`) and of old incomplete ones (`IncompleteEventPublications`, older than 5 min) runs every 1 min.
  - The SQL function `forbid_update_delete()` and the convention of creating, on every history table, a `create trigger <table>_append_only before update or delete on <table> for each row execute function forbid_update_delete();`.

- [ ] **Step 1: Write the failing tests.**
  - **`BaseEntityIT`** uses `TransactionTemplate` with one commit per stage and cleans up the data in `@AfterEach`.
    - `assignsUuidV7TimestampsAndVersion`: after the commit, `id.version() == 7` and `version == 0`. After a second commit changing the record: `version == 1` and `updatedAt` greater than before.
    - `recordsEnversRevisionWithActor`: after creating and changing in separate commits, `AuditReaderFactory.get(em).getRevisions(SampleRecord.class, id)` has size 2, and the revision's `changedBy` is `"system"`.
  - **`SchemaValidationIT.contextFailsWhenEntityHasUnmappedColumn`:**
    - runs `new SpringApplicationBuilder(BrokenSchemaApp.class).properties(...).run()`, in an isolated configuration in `testfixture.broken` with an entity whose column does not exist in the migration;
    - the root cause of the failure is `SchemaManagementException`.
  - **`ForeignKeyPolicyIT.noForeignKeyCascadesOrSetsNull`:** queries `information_schema.referential_constraints` with Spring's `JdbcClient`, allowed **only in tests**, and asserts that no `delete_rule` or `update_rule` is `CASCADE` or `SET NULL`. Runs with all migrations.
  - **`AppendOnlyGuardIT`:** `insert` into `sample_history` works; `update` and `delete` throw `DataAccessException` with the message `append-only`.
  - **`AesGcmSecretCipherTest`:**
    - `roundTrip`: the decrypted text equals the original;
    - `sameInputDifferentOutput`: two `encrypt` calls on the same text give different results;
    - `tamperedCipherTextFails`: changing one byte makes `decrypt` throw an exception.
  - **`GlobalExceptionHandlerTest`** (`@WebMvcTest` with a test controller):
    - `businessErrorReturns422ProblemDetail`: `status 422` and `type == "https://open-commerce.dev/problems/sample-error"`;
    - `notFoundReturns404`;
    - `validationErrorReturns400WithFieldErrors`: `errors[0].field == "name"`;
    - `unexpectedErrorHidesDetails`: `status 500`, and `detail` contains neither the exception message nor `at io.github`.
  - **`EventPublicationIT`**, with a test `@ApplicationModuleListener` listener:
    - `completesPublicationAfterCommit`: publishes inside a `TransactionTemplate`, waits with Awaitility until `completedEventPublications.findAll()` contains the event;
    - `failedListenerIsResubmitted`: the listener fails on the first attempt and succeeds on the second; waits with Awaitility until the publication is completed, with scheduled resubmission configured to 1 s in the test.
- [ ] **Step 2: Run.** `./mvnw -Dtest=AesGcmSecretCipherTest,GlobalExceptionHandlerTest -Dit.test='BaseEntityIT,SchemaValidationIT,ForeignKeyPolicyIT,AppendOnlyGuardIT,EventPublicationIT' verify`. Expected: FAIL.
- [ ] **Step 3: Implement** what is in the Interfaces. In `application.yml`:
  - `spring.jpa.properties.org.hibernate.envers.audit_table_suffix: _aud`;
  - `spring.modulith.events.jdbc.schema-initialization.enabled: false`;
  - `management.endpoints.web.exposure.include: health`;
  - `server.forward-headers-strategy: framework`;
  - in the `prod` profile: `logging.structured.format.console: ecs`.
- [ ] **Step 4: Run** the command from Step 2. Expected: PASS. Then `./mvnw verify`. Expected: all green.
- [ ] **Step 5: Commits.** `feature(shared): Add base entity, auditing, persisted events, cipher and error handling` and `feature(shared): Add shared foundation tests`.

### Task 5: OpenAPI contract and `api-client` (card F0-5)

**Files:**
- Create in the backend:
  - `shared/web/MetaController.java`, `shared/web/StoreMetaResponse.java`;
  - `shared/config/StoreProperties.java`;
  - `shared/config/OpenApiConfig.java`;
  - `@ConfigurationPropertiesScan` on `OpenCommerceApplication`.
- Create in `packages/api-client/`:
  - `package.json` (name `@open-commerce/api-client`; `exports` pointing to `./src/index.ts`; scripts `generate`, `test`, `typecheck` and `ci`);
  - `src/index.ts`;
  - the generated, version-controlled `openapi.json` and `src/schema.d.ts`.
- Modify: `pom.xml` (`springdoc-openapi-starter-webmvc-ui:3.3.0`).
- Test: `shared/web/MetaControllerTest.java`, `backend/src/test/java/io/github/jixkls/opencommerce/OpenApiExportIT.java`, `packages/api-client/src/index.test.ts`.

**Interfaces:**
- Produces:
  - `GET /api/store/meta` → `StoreMetaResponse(String name, String currency)`. The values come from `opencommerce.store.name` (default `"open-commerce"`) and `opencommerce.store.currency` (default `"BRL"`).
  - `OpenApiConfig` pins `servers` = `[{url: "/"}]`, and `springdoc.writer-with-order-by-keys: true`, so the spec comes out deterministic.
  - In `@open-commerce/api-client`: `export function createApiClient(baseUrl: string, options?: { fetch?: typeof fetch })`, which returns `openapi-fetch`'s `createClient<paths>`. `baseUrl` must be absolute. Also `export type { paths, components }`.
  - The `generate` script runs `openapi-typescript openapi.json -o src/schema.d.ts`.
  - The package exports TypeScript source, and Next needs `transpilePackages` (Task 8).
- [ ] **Step 1: Write the tests.**
  - `MetaControllerTest.returnsStoreNameAndCurrency`: `$.name == "open-commerce"` and `$.currency == "BRL"`.
  - `OpenApiExportIT.exportsDeterministicSpec`: uses MockMvc on `/v3/api-docs`, confirms that `paths./api/store/meta` exists, that `servers[0].url == "/"` and that two calls return identical bytes; writes the formatted JSON to `../packages/api-client/openapi.json`.
  - `index.test.ts`: with an injected `fetch` returning `{name: "x", currency: "BRL"}`, `createApiClient("http://test", { fetch }).GET("/api/store/meta")` returns `data.name === "x"`; `expectTypeOf(data).toEqualTypeOf<components["schemas"]["StoreMetaResponse"] | undefined>()`.
- [ ] **Step 2: Run.** `./mvnw -Dtest=MetaControllerTest -Dit.test=OpenApiExportIT verify` and `yarn workspace @open-commerce/api-client test`. Expected: FAIL.
- [ ] **Step 3: Implement.** Then run `./mvnw -Dit.test=OpenApiExportIT verify && yarn api:generate`.
- [ ] **Step 4: Run** the commands from Step 2. Expected: PASS. Run the export twice; `git diff --exit-code packages/api-client` shows no difference.
- [ ] **Step 5: Commits.** `feature(apiContract): Expose OpenAPI contract and generate TypeScript client` and `feature(apiContract): Add contract and generated client tests`.

### Task 6: Development compose (card F0-6)

**Files:** create `docker-compose.yml` (root), `backend/src/main/resources/application-dev.yml` and `.env.example`

- [ ] **Step 1:** `docker-compose.yml` with:
  - `postgres:18-alpine`, with a named volume mounted at **`/var/lib/postgresql`** and variables with defaults (`POSTGRES_DB: ${POSTGRES_DB:-opencommerce}`, and the same for user and password), on port `${POSTGRES_PORT:-5432}:5432`;
  - `axllent/mailpit` on ports `${MAILPIT_SMTP_PORT:-1025}` and `${MAILPIT_UI_PORT:-8025}`.

  `application-dev.yml` with `jdbc:postgresql://localhost:${POSTGRES_PORT:5432}/${POSTGRES_DB:opencommerce}`, the credentials with the same defaults, SMTP `localhost:${MAILPIT_SMTP_PORT:1025}` and a development `opencommerce.security.encryption-key`, which is public and only valid in the `dev` profile. `.env.example` lists the same names and documents that the defaults already work.
- [ ] **Step 2: Verify.** Run `docker compose up -d postgres mailpit`, then `cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev`, and then `curl -s localhost:8080/actuator/health`. Expected: `{"status":"UP"}`. If a port is taken, change it through the corresponding variable, **without killing processes**.
- [ ] **Step 3: Commit** `feature(devEnvironment): Add development compose with Postgres and Mailpit`.

### Task 7: Admin skeleton (card F0-7)

**Files:**
- Create `admin/` (`package.json` with name `admin` and dependency `"@open-commerce/api-client": "workspace:*"`; Vite + React + TS + Tailwind v4; ESLint):
  - `admin/src/App.tsx`;
  - `admin/src/lib/api.ts`;
  - `admin/vite.config.ts`, with a proxy from `/api` to `http://localhost:${BACKEND_PORT:-8080}`.
- Test: `admin/src/App.test.tsx` (Vitest, Testing Library, jsdom).

**Interfaces:**
- Consumes: `createApiClient` (Task 5).
- Produces: `getApi(options?)` in `admin/src/lib/api.ts`, which returns `createApiClient(window.location.origin, options)` and is created **on demand**, not at module import.

- [ ] **Step 1: Write the test** `showsStoreNameFromApi`: `vi.mock("./lib/api")` returns a client with an injected `fetch` that responds `{name: "Loja Teste", currency: "BRL"}`, and `App` renders `Loja Teste`.
- [ ] **Step 2: Run.** `yarn workspace admin test`. Expected: FAIL.
- [ ] **Step 3: Implement** `App`, which fetches `/api/store/meta` and shows the name, and the `ci` script (`lint`, `typecheck`, `test` and `build`).
- [ ] **Step 4: Run.** `yarn workspace admin ci`. Expected: PASS.
- [ ] **Step 5: Commits.** `feature(admin): Create admin panel skeleton` and `feature(admin): Add admin skeleton test`.

### Task 8: Storefront skeleton (card F0-8)

**Files:**
- Create `storefront/` (`package.json` with name `storefront` and dependency `"@open-commerce/api-client": "workspace:*"`; Next.js with App Router, TS and Tailwind; ESLint directly, since `next lint` no longer exists):
  - `storefront/next.config.ts`, with `transpilePackages: ["@open-commerce/api-client"]`;
  - `storefront/src/lib/api.ts`;
  - `storefront/src/app/page.tsx`.
- Test: `storefront/src/lib/api.test.ts` and `storefront/src/app/page.test.tsx`.

**Interfaces:**
- Consumes: `createApiClient` (Task 5).
- Produces: `getServerApi()`, which returns `createApiClient(process.env.API_INTERNAL_URL ?? "http://localhost:8080")`. It is only used in server components.

- [ ] **Step 1: Write the tests.**
  - `api.test.ts`: when `API_INTERNAL_URL` is set, `getServerApi` uses it.
  - `page.test.tsx`: with `vi.mock("../lib/api")`, `render(await Page())` contains the store name.
- [ ] **Step 2: Run.** `yarn workspace storefront test`. Expected: FAIL.
- [ ] **Step 3: Implement.** The home page fetches the meta on the server and renders `<h1>{name}</h1>`, with `export const dynamic = "force-dynamic"` only on this skeleton page. Also the `ci` script.
- [ ] **Step 4: Run.** `yarn workspace storefront ci`. Expected: PASS.
- [ ] **Step 5: Commits.** `feature(storefront): Create storefront skeleton with SSR` and `feature(storefront): Add storefront skeleton tests`.

### Task 9: CI and Dependabot (card F0-9)

**Files:** create `.github/workflows/ci.yml`, `.github/dependabot.yml` and `backend/.mvn/maven.config`; modify `backend/pom.xml`, `backend/.mvn/wrapper/maven-wrapper.properties` and `docker-compose.yml`

- [ ] **Step 1:** `ci.yml` with three jobs on `ubuntu-latest`:
  - **backend:** `actions/setup-java` (Temurin 25, `cache: maven`) and `cd backend && ./mvnw -B verify`.
  - **frontend:**
    - `npm i -g corepack@<version from mise.toml> && corepack enable` **before** `actions/setup-node` (Node 26.15.1, `cache: yarn`);
    - `yarn install --immutable`;
    - `yarn ci`.
  - **contract:**
    - installs Java and Node as above;
    - `cd backend && ./mvnw -B -Dit.test=OpenApiExportIT -DskipTests=false verify`;
    - `yarn api:generate`;
    - `git diff --exit-code packages/api-client || (echo "Cliente da API desatualizado: rode ./mvnw -Dit.test=OpenApiExportIT verify && yarn api:generate" && exit 1)`.
- [ ] **Step 2:** `dependabot.yml` with the ecosystems `maven` (`/backend`), `npm` (`/`), `github-actions` (`/`), `docker` (`/backend`, for the Dockerfile) and `docker-compose` (`/`), all weekly and with one group per ecosystem (`groups` with `patterns: ["*"]`), so there is one PR per ecosystem per week.
- [ ] **Step 3: Supply chain protection.**
  - `maven-wrapper.properties`: `distributionSha256Sum` with the SHA-256 of `apache-maven-3.9.16-bin.zip`.
  - `backend/.mvn/maven.config` with `--strict-checksums`: the build fails if the checksum of a downloaded artifact does not match (by default Maven only warns). Applies locally and in CI.
  - `maven-enforcer-plugin` in `pom.xml` with the `requireReleaseDeps` and `banDynamicVersions` rules, so a `SNAPSHOT` dependency or a version range breaks the build. Check the rule names against the plugin version managed by Boot.
  - Every Action in `ci.yml` pinned to the full commit SHA, with the version in a comment (`uses: actions/checkout@<sha> # v7`). Dependabot updates the SHA.
  - Mailpit on a fixed version in `docker-compose.yml`, instead of `latest`.
  - Left out on purpose: PGP signature verification of dependencies (high cost of maintaining the key list) and Docker images pinned by digest (F9).
- [ ] **Step 4: Verify.** On the PR, all three jobs are green. Negative tests, each reverted afterwards:
  - change a field of `StoreMetaResponse` without regenerating: the `contract` job fails with the message;
  - change one character of `distributionSha256Sum`: `./mvnw` fails;
  - add a dependency with version `[1.0,)`: the build fails in the Enforcer;
  - `grep -nE "uses: [^@]+@v[0-9]" .github/workflows/*.yml` finds nothing.
- [ ] **Step 5: Commit** `feature(ci): Add CI pipeline, Dependabot and supply chain checks`.

### Task 10: E2E infrastructure (card F0-10)

**Files:**
- Create:
  - `backend/Dockerfile`, `admin/Dockerfile` and `storefront/Dockerfile` (multi-stage, minimal; F9-1 hardens them later);
  - the `apps` profile in `docker-compose.yml` (root);
  - `e2e/` (`package.json` with name `e2e`, `playwright.config.ts`, `tests/smoke.spec.ts`);
  - the `e2e` job in `ci.yml`.

- [ ] **Step 1: Write the test** `smoke.spec.ts`:
  - the storefront home page shows the store name;
  - the admin page loads without console errors;
  - no request to `/api` returns status ≥ 500 (network analysis with `page.on("response")`).
- [ ] **Step 2: Run.** `docker compose --profile apps up -d --build && yarn workspace e2e test`. Expected: FAIL before the Dockerfiles and the profile exist.
- [ ] **Step 3: Implement** the Dockerfiles, the `apps` profile (backend with the `dev` profile; storefront with `API_INTERNAL_URL=http://backend:8080`) and the `e2e` job in CI, which starts the compose and runs Playwright headless.
- [ ] **Step 4: Run** the command from Step 2. Expected: PASS, locally and in CI.
- [ ] **Step 5: Commits.** `feature(e2e): Add E2E test infrastructure with Playwright` and `feature(e2e): Add E2E smoke test`.

### Task 11: Architecture documentation (card F0-11)

**Files:** create `architecture.md`, `layers.md`, `security.md` and `secrets.md` in `docs/pt-BR/` (source) and the translation of each, with the same name, in `docs/en/`

- [ ] **Step 1:** `architecture.md` with:
  - the module map (§5 of the design);
  - the `<module>.api` convention with `@NamedInterface`;
  - the event flow (publication, registry and resubmission);
  - the OpenAPI contract and client generation.
- [ ] **Step 2:** `layers.md` with the 10 layers from §6. For each layer: responsibility, what it may do, what it may not do, and a short example of correct code and of forbidden code (`@Query` with a string and native SQL, blocked by ArchUnit). Also:
  - the `XRepositoryCustom` + `XRepositoryImpl` convention with `JPAQueryFactory`;
  - the rule of `_aud` in the same migration;
  - the append-only trigger rule on history tables;
  - where test fixtures live (`io.github.jixkls.testfixture`).
- [ ] **Step 3:** `security.md` with the rules that already apply: no secrets in the repository, `SecretCipher`, `ProblemDetail` without details, `RESTRICT` FKs and append-only. The others are listed as pending, each with its card (roadmap).
- [ ] **Step 4:** `secrets.md` with Infisical usage (`infisical login`, `infisical init`, `infisical run -- ./mvnw spring-boot:run`) and the rule that the production encryption key is never the development one.
- [ ] **Step 5: Verify.** Every file path cited in the documents exists (`grep -o` of the paths + `test -e` for each one).
- [ ] **Step 6: Commit** `feature(docs): Document architecture, layers, security and secrets`.
