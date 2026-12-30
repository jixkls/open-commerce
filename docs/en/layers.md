# Layers inside each module

> 🌐 [Português (fonte)](../pt-BR/layers.md) · **English (translation)**

This document defines where each kind of class belongs inside a module and what the build allows or forbids.

Related documents: [Architecture](architecture.md) · [Security](security.md) · [Design document (§6)](design/2026-12-18-open-commerce-design.md)

---

## 1. Current layout (`shared`)

Today, besides `shared`, only the `identity` and `storage` modules have Java classes beyond `package-info.java`. `shared` is organized into six subpackages:

| Existing subpackage | Files                                                                                                                                                                                                                                              | Purpose                                                                                                        |
| ------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------- |
| `config/`           | `backend/src/main/java/org/opencommerce/shared/config/`: `OpenApiConfig.java`, `SchedulingConfig.java`, `StoreProperties.java`                                                                                                                     | SpringDoc/OpenAPI setup, `@ConfigurationProperties` and scheduling (`@EnableScheduling`)                       |
| `crypto/`           | `backend/src/main/java/org/opencommerce/shared/crypto/`: `AesGcmSecretCipher.java`, `EncryptionProperties.java`, `SecretCipher.java`                                                                                                               | AES-256-GCM encryption of secrets stored in the database, and its key (`opencommerce.security.encryption-key`) |
| `error/`            | `backend/src/main/java/org/opencommerce/shared/error/`: `BusinessException.java`, `NotFoundException.java`, `TooManyAttemptsException.java`                                                                                                        | Business rule (422), missing resource (404) and too many attempts (429) exceptions                             |
| `event/`            | `backend/src/main/java/org/opencommerce/shared/event/`: `EventResubmissionJob.java`, `EventResubmissionProperties.java`                                                                                                                            | Scheduled resubmission of failed Spring Modulith events                                                        |
| `persistence/`      | `backend/src/main/java/org/opencommerce/shared/persistence/`: `AuditPersistenceConfig.java`, `AuditRevision.java`, `AuditRevisionListener.java`, `BaseEntity.java`, `CurrentActorProvider.java`, `EntityHistoryReader.java`, `EntityRevision.java`, `FieldChange.java`, `QuerydslConfig.java`, `RevisionKind.java`, `SystemActorProvider.java` | `JPAQueryFactory` bean, base entity and Envers auditing                                                        |
| `web/`              | `backend/src/main/java/org/opencommerce/shared/web/`: `GlobalExceptionHandler.java`, `MetaController.java`, `StoreMetaResponse.java`                                                                                                               | `GET /api/store/meta` endpoint with its response record, and global error handling as `ProblemDetail`          |

The other 12 modules currently contain only `package-info.java` (listed in [architecture.md](architecture.md)).

> **Notable difference:** design §6 proposes `controller/` and `dto/` for domain modules; in the current `shared` module, the controller and response record live together under `web/`. The convention below guides new domain code — justified deviations can be discussed in the PR.

---

## 2. Layer convention for domain modules (design §6)

As modules grow in upcoming phases, each responsibility maps to a subpackage:

| Layer          | Allowed                                                                                                                          | Forbidden                                                      |
| -------------- | -------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------- |
| `controller/`  | Handle HTTP, validate input DTOs (Bean Validation), call `service/`, return response DTOs                                        | Business logic, accessing `repository/`, exposing JPA entities |
| `dto/`         | Input/output records for HTTP and the module's public API                                                                        | Business rules or logic                                        |
| `mapper/`      | Convert entity ↔ DTO (MapStruct is configured in `backend/pom.xml`)                                                              | Database access or business logic                              |
| `service/`     | Business rules and transactions (`@Transactional`), calling `repository/`, calling other modules' public APIs, publishing events | Knowing HTTP types (request/response)                          |
| `repository/`  | Spring Data interfaces and QueryDSL queries                                                                                      | Business logic, native SQL, string JPQL                        |
| `entity/`      | JPA mapping and simple invariants of the entity itself                                                                           | Depending on `service/`                                        |
| `helper/`      | Pure, stateless functions (calculations, formatting)                                                                             | I/O, database access, or HTTP calls                            |
| `integration/` | HTTP clients for external APIs and adapters implementing integration interfaces                                                  | Domain business rules                                          |
| `event/`       | Events published or consumed by the module                                                                                       | —                                                              |
| `config/`      | Module configuration and `@ConfigurationProperties`                                                                              | —                                                              |

`ModularityTest.java` does not check internal layers — today it enforces **module boundaries**. The data-access rules below are enforced automatically by `ArchitectureRulesTest.java`.

---

## 3. Allowed vs. forbidden (with examples and tests)

### Database queries

Enforced by: `backend/src/test/java/org/opencommerce/ArchitectureRulesTest.java` (`productionCodeHasNoStringQueries`).

#### Allowed

- **Spring Data derived query methods** (validated on startup):
  ```java
  // Illustrative example
  public interface ProductRepository extends JpaRepository<Product, UUID> {
      Optional<Product> findBySlug(String slug);
  }
  ```
- **QueryDSL** with `JPAQueryFactory` (`backend/src/main/java/org/opencommerce/shared/persistence/QuerydslConfig.java`) and `Q*` classes generated by `querydsl-apt`, as demonstrated in `backend/src/test/java/org/opencommerce/shared/persistence/QuerydslCompatibilityIT.java`:
  ```java
  var item = QSpikeItem.spikeItem;
  queryFactory.update(item)
          .set(item.quantity, item.quantity.subtract(5))
          .where(item.id.eq(saved.getId()), item.quantity.goe(5))
          .execute();
  ```
- **JPA Criteria API** (allowed and tested in `ArchitectureRulesTest.criteriaQueryIsAllowed()`): `backend/src/test/java/org/testfixture/forbidden/CriteriaQueryCaller.java` and `backend/src/test/java/org/testfixture/forbidden/CriteriaModificationCaller.java`.
- **Hand-written SQL only in Flyway migrations** under `backend/src/main/resources/db/migration/`, to define schema — never for queries in Java code.

#### Forbidden (fails the build)

All 13 forbidden forms have corresponding fixtures in `backend/src/test/java/org/testfixture/forbidden/` tested by `ArchitectureRulesTest.java`:

| Forbidden pattern                                                                                                                                                                                                         | Rule in `ArchitectureRulesTest.java` | Proof fixtures                                                                                                                                                                    |
| ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `@Query`, `@NativeQuery` (Spring Data), `NamedQuery`, `NamedQueries`, `NamedNativeQuery`, `NamedNativeQueries` (Jakarta or Hibernate)                                                                                     | `NO_STRING_QUERY_ANNOTATIONS`        | `QueryAnnotationRepository.java`, `NativeQueryAnnotationRepository.java`, `NamedQueryEntity.java`, `NamedNativeQueryEntity.java`                                                  |
| `createQuery(String, ...)`, `createNativeQuery(String, ...)`, `createSelectionQuery(String, ...)`, `createMutationQuery(String, ...)`, or any `create\w*Query(String...)` on `EntityManager` or subtypes (e.g. `Session`) | `NO_STRING_QUERY_CREATION`           | `NativeQueryCaller.java`, `StringQueryCaller.java`, `StringQueryWithoutResultTypeCaller.java`, `SessionQueryCaller.java`, `SelectionQueryCaller.java`, `MutationQueryCaller.java` |
| `JdbcTemplate`, `NamedParameterJdbcTemplate`, `JdbcClient`                                                                                                                                                                | `NO_JDBC_TEMPLATE`                   | `JdbcTemplateUser.java`, `NamedParameterJdbcTemplateUser.java`, `JdbcClientUser.java`                                                                                             |

Example that fails the build:

```java
// Forbidden: string JPQL via @Query
public interface BadRepository extends JpaRepository<Item, Long> {
    @Query("select i from Item i where i.name = :name")
    List<Item> findAllByName(String name);
}
```

### Cross-module access

Enforced by: `backend/src/test/java/org/opencommerce/ModularityTest.java`.

- **Allowed:** depending on `shared` (marked `OPEN` in `backend/src/main/java/org/opencommerce/shared/package-info.java`) or another module's public API (root package or subpackage annotated with `@NamedInterface`).
- **Forbidden:** importing another module's internal classes — as in `backend/src/test/java/org/testfixture/violation/a/AService.java` accessing `backend/src/test/java/org/testfixture/violation/b/internal/BSecret.java`.

### Quick guide: where does a new file go?

1. Pick the **module** in [architecture.md](architecture.md).
2. Pick the **layer** from section 2 above.
3. If adding a table or changing a column, add a Flyway migration under `backend/src/main/resources/db/migration/` (`ON DELETE RESTRICT` on foreign keys and `*_aud` table for audited entities, per `V1__baseline.sql`). New entities extend `BaseEntity`, and every history table gets the two `forbid_update_delete()` triggers described in [architecture.md](architecture.md).
4. If changing any HTTP endpoint or response DTO, regenerate the TypeScript client: export the OpenAPI spec with `cd backend && ./mvnw -B -ntp verify -Dtest=NoSuchTest -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=OpenApiExportIT`, then run `yarn api:generate` from the repository root, and commit `packages/api-client/` in the same PR.

### How to audit a new entity (F1-5)

1. Annotate the entity with `@Audited` (`org.hibernate.envers`) and use `@NotAudited` on fields that must stay out of the history (secrets and hashes).
2. In the same migration as the table, create `<table>_aud` with `id`, `rev` (FK to `audit_revision (id)` with `ON DELETE RESTRICT`), `revtype` and the audited columns (nullable), plus the two `forbid_update_delete()` triggers. Template: `sample_record_aud` in `backend/src/test/resources/db/testfixture/base/V9100__sample_record.sql`. `AuditHistoryPolicyIT` fails if the table or the triggers are missing.
3. On every admin write, call `AdminAuditLog.record(action, entityType, entityId, before, after)` (public API of `identity`) inside the `service/` transaction, with the before and after state as a `Map` and no secrets. Outside a transaction the call fails (`Propagation.MANDATORY`), and without a signed-in admin it throws `IllegalStateException`.
4. Expose the history at `GET /api/admin/<resource>/{id}/history`, with the record's `@RequireModule`, using `EntityHistoryReader.read(Entity.class, id, snapshot)`; the same `snapshot` function can build the `before`/`after` of step 3.
5. Regenerate the contract (step 4 of the guide above) and show the history on the record's screen with `<EntityHistory id={id} load={...} />` (`admin/src/history/EntityHistory.tsx`), where `load` fetches `GET /api/admin/<resource>/{id}/history` through `getApi()`. The `EntityRevision` type lives in `EntityHistory.tsx` until the first history endpoint joins the contract.
