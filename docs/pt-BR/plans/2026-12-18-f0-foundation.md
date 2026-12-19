# F0 Fundação: plano de implementação

> 🌐 **Português (fonte)** · [English](../../en/plans/2026-12-18-f0-foundation.md)

> **Para agentes:** sub-skill obrigatória: use superpowers:subagent-driven-development (recomendado) ou superpowers:executing-plans para executar este plano tarefa por tarefa. Os passos usam checkbox (`- [ ]`).

**Objetivo:** deixar o monorepo pronto para receber funcionalidades. Um clone limpo, seguido de `mise install`, `docker compose` e `./mvnw verify`, deve produzir um backend modular verificado, um contrato OpenAPI tipado consumido por admin e storefront, E2E de fumaça e CI verde.

**Arquitetura:** monólito modular Spring Boot (Abordagem A da §4), com módulos por pacote verificados pelo Spring Modulith e regras de arquitetura no ArchUnit. Persistência com Spring Data JPA, QueryDSL, Flyway e `ddl-auto=validate`. Os fronts (Vite e Next.js) consomem um cliente TypeScript gerado do OpenAPI, num workspace Yarn.

**Stack:** Java 25 (Temurin 25.0.5.1), Spring Boot 4.2.1, Spring Modulith 2.2.0, QueryDSL (`querydsl-bom` 7.8.2), springdoc 3.3.0, MapStruct 1.6.3, PostgreSQL 18, Testcontainers 2, Node 26.15.1 + corepack, Yarn 4, Vite, React, Tailwind, Next.js, openapi-typescript, openapi-fetch, Vitest, Playwright.

**Spec:** `docs/pt-BR/design/2026-12-18-open-commerce-design.md`. **Roadmap:** `docs/pt-BR/plans/2026-12-18-roadmap.md` (cards F0-1 a F0-11).

## Restrições globais
- Pacote base: `io.github.jixkls.opencommerce`. groupId `io.github.jixkls`, artifactId `open-commerce-backend`.
- **Fixtures de teste** (entidades e aplicações falsas) ficam **fora** do pacote base, em `io.github.jixkls.testfixture.*`, para o scan de entidades e o Modulith nunca as pegarem por acidente.
- **Proibido SQL nativo e JPQL em string.** O ArchUnit garante isso (Tarefa 3). O único SQL escrito à mão fica em `db/migration/V*__*.sql`.
- `spring.jpa.hibernate.ddl-auto=validate` em todos os perfis.
- **FKs sempre `ON DELETE RESTRICT`.** Um IT garante isso (Tarefa 4).
- Código, banco e API em inglês; termos brasileiros ficam como estão. Prefixos de API: `/api/store/**`, `/api/admin/**` e `/api/webhooks/**`.
- Erros em `application/problem+json`, com `type` = `https://open-commerce.dev/problems/<codigo-em-kebab-case>`.
- **Exposição dos módulos:** a parte pública de um módulo fica no subpacote `<modulo>.api`, anotado com `@NamedInterface("api")`. Ele contém as interfaces de fachada (`XxxApi`), os DTOs públicos e os eventos. Todo o resto (`controller`, `service`, `repository`, `entity`, `mapper`, `helper`, `integration`, `config`) é interno.
- Toda entidade `@Audited` leva a tabela `<tabela>_aud` na **mesma** migração.
- O desenvolvimento não exige conta externa. A F0 não tem integrações.
- Todo `*IT` roda no `./mvnw verify`, pelo Failsafe.
- Commits **em inglês**: `feature(scopeInCamelCase): Objective title`. Código e testes em commits separados (primeiro o código, depois os testes), sem quebrar o build. Sem `Co-Authored-By`.

## Pontos de revisão
1. **`./mvnw verify` verde sem rodar os ITs:** esse é o maior risco de falso positivo. Esperado: o log do `verify` lista os `*IT` (Tarefa 2, Passo 8).
2. **Cliente TypeScript desatualizado ou spec não determinístico:** esperado: duas exportações seguidas iguais, e o job de contrato falha só quando o DTO muda sem regenerar o cliente (Tarefas 5 e 9).
3. **Módulo atravessando fronteira ou consulta proibida:** esperado: o build quebra (Tarefa 3, testes negativos).
4. **Entidade e migração divergentes:** esperado: o contexto não sobe (Tarefa 4, `SchemaValidationIT`).
5. **Erro inesperado vazando detalhes:** esperado: 500 em `ProblemDetail` genérico (Tarefa 4, `unexpectedErrorHidesDetails`).

---

### Tarefa 1: Toolchain e monorepo (card F0-1)

**Arquivos:** criar `mise.toml`, `package.json` (raiz), `.yarnrc.yml`, `.gitignore`, `.editorconfig`, `README.md`, `CONTRIBUTING.md`

**Interfaces:**
- Produz: os workspaces Yarn `admin`, `storefront`, `e2e` e `packages/*` (nomes de pacote **exatos**: `admin`, `storefront`, `e2e`, `@open-commerce/api-client`).
- Produz os scripts da raiz:
  - `"ci": "yarn workspaces foreach -A --topological-dev run ci"`;
  - `"api:generate": "yarn workspace @open-commerce/api-client generate"`.
- Cada workspace define o próprio `ci` (lint, typecheck, test e build).

- [ ] **Passo 1:** `mise.toml` com `java = "temurin-25.0.5.1+2.0.LTS"`, `node = "26.15.1"` e `"npm:corepack" = "<última estável>"`, porque o Node 26 não traz o corepack.
- [ ] **Passo 2:** `package.json` na raiz: `"private": true`, `"packageManager": "yarn@4.<última estável>"`, `"workspaces": ["admin", "storefront", "e2e", "packages/*"]` e os scripts acima. `.yarnrc.yml` com `nodeLinker: node-modules`.
- [ ] **Passo 3:** `.gitignore` cobrindo `target/`, `node_modules/`, `.next/`, `dist/`, `.env`, `*.pfx`, `.idea/`, `media/`, `test-results/` e `playwright-report/`.
- [ ] **Passo 4:** `README.md` com pré-requisitos (mise e Docker) e comandos de subida, avisando que os testes de integração precisam do Docker rodando. `CONTRIBUTING.md` com as convenções de commit e de branch (`feature/AUR-<n>-...` para mantenedores, `feature/<descricao>` para colaboradores externos).
- [ ] **Passo 5: Verificar.** `mise install && corepack enable && mise exec -- java -version && yarn --version`. Esperado: `25.0.5.1` e Yarn `4.x`.
- [ ] **Passo 6: Commit** `feature(monorepo): Set up monorepo toolchain and workspaces`.

### Tarefa 2: Backend e spike do QueryDSL (card F0-2)

**Arquivos:**
- Criar:
  - `backend/pom.xml`;
  - Maven Wrapper (`backend/mvnw`, `.mvn/wrapper/`), gerado com `mise exec maven@3.9 -- mvn -N wrapper:wrapper -Dmaven=3.9.<última>`;
  - `backend/src/main/java/io/github/jixkls/opencommerce/OpenCommerceApplication.java`;
  - `.../shared/persistence/QuerydslConfig.java`;
  - `application.yml`;
  - `db/migration/V1__baseline.sql`.
- Teste:
  - `backend/src/test/java/io/github/jixkls/opencommerce/TestcontainersConfiguration.java`;
  - `.../shared/persistence/QuerydslCompatibilityIT.java`;
  - fixture `backend/src/test/java/io/github/jixkls/testfixture/spike/SpikeItem.java` e `SpikeItemRepository.java`;
  - migração de teste `backend/src/test/resources/db/testfixture/spike/V9001__spike_item.sql`.

**Interfaces:**
- Produz `TestcontainersConfiguration`, uma `@TestConfiguration(proxyBeanMethods = false)` com um bean `org.testcontainers.postgresql.PostgreSQLContainer` (`postgres:18-alpine`) anotado com `@ServiceConnection`. Todo IT faz `@Import` dela.
- Produz o bean `JPAQueryFactory` em `QuerydslConfig`.

- [ ] **Passo 1:** `pom.xml` com parent `spring-boot-starter-parent:4.2.1` e `java.version` 25. Em `dependencyManagement`: `io.github.openfeign.querydsl:querydsl-bom:7.8.2`. Dependências:
  - **principais:** `spring-boot-starter-webmvc`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`, `spring-boot-starter-actuator`, `spring-boot-starter-flyway`, `flyway-database-postgresql`, `postgresql`, `io.github.openfeign.querydsl:querydsl-jpa` (versão do BOM) e `org.mapstruct:mapstruct:1.6.3`;
  - **testes:** `spring-boot-starter-test`, `spring-boot-starter-data-jpa-test`, `spring-boot-starter-webmvc-test`, `spring-boot-testcontainers` e `org.testcontainers:testcontainers-postgresql`.

  No `maven-compiler-plugin`, em `annotationProcessorPaths`, com versões **explícitas** via propriedades:
  - `io.github.openfeign.querydsl:querydsl-apt:7.8`, classifier `jpa` (o apt não tem 7.8.2);
  - `jakarta.persistence:jakarta.persistence-api:${jakarta-persistence.version}`;
  - `org.mapstruct:mapstruct-processor:1.6.3`.

  Declarar o `maven-failsafe-plugin` em `<build><plugins>`, com os goals `integration-test` e `verify`.
- [ ] **Passo 2:** `application.yml` com `spring.jpa.hibernate.ddl-auto: validate`, `spring.jpa.open-in-view: false` e `spring.flyway.locations: classpath:db/migration`. `V1__baseline.sql` só com um comentário.
- [ ] **Passo 3: Escrever o teste que falha.** `QuerydslCompatibilityIT` é um `@DataJpaTest` com `@AutoConfigureTestDatabase(replace = NONE)` e `@Import({TestcontainersConfiguration.class, QuerydslConfig.class})`. Ele tem `@EntityScan("io.github.jixkls.testfixture.spike")`, `@EnableJpaRepositories("io.github.jixkls.testfixture.spike")` e a propriedade `spring.flyway.locations=classpath:db/migration,classpath:db/testfixture/spike`. Ou seja, o spike roda **com Flyway e `validate`**.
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
- [ ] **Passo 4: Rodar.** `cd backend && ./mvnw -Dit.test=QuerydslCompatibilityIT verify`. Esperado: FAIL, porque `QSpikeItem` e `QuerydslConfig` ainda não existem.
- [ ] **Passo 5: Implementar** `QuerydslConfig`, a entidade `SpikeItem` (`id` `Long` com `GENERATED ALWAYS AS IDENTITY` na migração e `@GeneratedValue(strategy = IDENTITY)`, `name`, `quantity`), o repositório e a migração `V9001`.
- [ ] **Passo 6: Rodar.** O mesmo comando. Esperado: PASS e `QSpikeItem.java` gerado em `target/generated-test-sources`.
- [ ] **Passo 7: Se falhar por incompatibilidade com o Hibernate 7,** parar, registrar o erro exato no card e abrir o card do plano B (Criteria API com metamodel, §3).
- [ ] **Passo 8: Verificar.** `./mvnw verify`. Esperado: o log do Failsafe mostra `Running io.github.jixkls.opencommerce.shared.persistence.QuerydslCompatibilityIT` com 3 testes passando.
- [ ] **Passo 9: Commits.** `feature(backend): Create Spring Boot skeleton with Flyway and QueryDSL` e `feature(backend): Add QueryDSL compatibility test with Hibernate 7`.

### Tarefa 3: Módulos, fronteiras e regras de arquitetura (card F0-3)

**Arquivos:**
- Criar: `package-info.java` em `catalog`, `customer`, `cart`, `order`, `payment`, `shipping`, `fiscal`, `marketing`, `content`, `review`, `notification`, `storage`, `channel`, `identity` e `shared`.
- Modificar: `pom.xml` (BOM `spring-modulith-bom:2.2.0`, `spring-modulith-starter-core`, `spring-modulith-starter-test`; o ArchUnit vem com o Modulith).
- Teste:
  - `backend/src/test/java/io/github/jixkls/opencommerce/ModularityTest.java`;
  - `.../ArchitectureRulesTest.java`;
  - fixture `backend/src/test/java/io/github/jixkls/testfixture/violation/` com `ViolationFixtureApplication` (`@Modulithic`), o módulo `a` (com `AService`, que importa `b.internal.BSecret`) e o módulo `b`;
  - fixture `.../testfixture/forbidden/ForbiddenQueryRepository.java`.

**Interfaces:**
- Produz o `shared` como `@ApplicationModule(type = Type.OPEN)`. Os demais módulos são fechados e expõem só `<modulo>.api` (`@NamedInterface("api")` no `package-info` do subpacote, criado quando o módulo tiver API).
- Produz as regras ArchUnit, que valem para `io.github.jixkls.opencommerce..`:
  - proibido usar as anotações `org.springframework.data.jpa.repository.Query` e `NativeQuery`;
  - proibido chamar `EntityManager.createNativeQuery`, `createQuery(String)` e `createQuery(String, Class)`;
  - proibido depender de `org.springframework.jdbc.core.JdbcTemplate` e `NamedParameterJdbcTemplate`.

- [ ] **Passo 1: Escrever os testes.**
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
- [ ] **Passo 2: Rodar.** `./mvnw -Dtest='ModularityTest,ArchitectureRulesTest' test`. Esperado: FAIL.
- [ ] **Passo 3: Implementar** os `package-info.java` com `@ApplicationModule(displayName = "...")`, as regras em `ArchitectureRulesTest` (constante `NO_STRING_QUERIES` e as demais) e os fixtures.
- [ ] **Passo 4: Rodar.** Esperado: PASS em todos.
- [ ] **Passo 5: Commits.** `feature(modules): Declare application modules with Spring Modulith` e `feature(modules): Add module boundary verification and architecture rules`.

### Tarefa 4: Base compartilhada (card F0-4)

**Arquivos:**
- Criar em `shared/`:
  - `persistence/BaseEntity.java`, `persistence/AuditRevision.java`, `persistence/AuditRevisionListener.java`;
  - `persistence/CurrentActorProvider.java`, `persistence/SystemActorProvider.java`;
  - `crypto/SecretCipher.java`, `crypto/AesGcmSecretCipher.java`;
  - `web/GlobalExceptionHandler.java`;
  - `error/BusinessException.java`, `error/NotFoundException.java`;
  - `event/EventResubmissionConfig.java`.
- Criar as migrações:
  - `db/migration/V2__audit_revision.sql`;
  - `V3__event_publication.sql`;
  - `V4__append_only_guard.sql`.
- Modificar: `pom.xml` (`hibernate-envers`, `spring-modulith-starter-jdbc`, `awaitility` no escopo de teste) e `application.yml`.
- Teste (fixtures em `io.github.jixkls.testfixture.base`, com a migração `db/testfixture/base/V9100__sample_record.sql`, que cria `sample_record`, `sample_record_aud` e `sample_history`):
  - `shared/persistence/BaseEntityIT.java`;
  - `shared/persistence/SchemaValidationIT.java`;
  - `shared/persistence/ForeignKeyPolicyIT.java`;
  - `shared/persistence/AppendOnlyGuardIT.java`;
  - `shared/crypto/AesGcmSecretCipherTest.java`;
  - `shared/web/GlobalExceptionHandlerTest.java`;
  - `shared/event/EventPublicationIT.java`.

**Interfaces:**
- Produz:
  - `abstract class BaseEntity { UUID id; Instant createdAt; Instant updatedAt; long version; }`, com `@UuidGenerator(style = UuidGenerator.Style.VERSION_7)` e `@Version`. As colunas são `id uuid`, `created_at timestamptz` e `updated_at timestamptz`.
  - `AuditRevision` (`@RevisionEntity(AuditRevisionListener.class)`, tabela `audit_revision`), com `id bigint generated always as identity` (`@GeneratedValue(IDENTITY)`), `revision_timestamp bigint` e `changed_by varchar(100) not null`. O Envers usa o sufixo `_aud`.
  - `interface CurrentActorProvider { String currentActor(); }`. O padrão, `SystemActorProvider` (`@ConditionalOnMissingBean`), devolve `"system"`.
  - `interface SecretCipher { String encrypt(String plain); String decrypt(String cipherText); }`. A implementação é AES-256-GCM com IV aleatório de 12 bytes por valor (saída em Base64 `iv||ciphertext`). A chave vem de `opencommerce.security.encryption-key` (32 bytes em Base64), e a aplicação não sobe sem ela fora do perfil `dev`/teste.
  - `BusinessException(String code, String message)` → 422, e `NotFoundException(String code, String message)` → 404. O `type` é `https://open-commerce.dev/problems/<code>`.
  - O registro de eventos do Modulith tem a tabela `event_publication` copiada **de `schemas/v2/schema-postgresql.sql`** do jar `spring-modulith-events-jdbc` 2.2.0, sem a tabela `_archive`. O reenvio agendado das publicações com falha (`FailedEventPublications`) e das antigas incompletas (`IncompleteEventPublications`, mais antigas que 5 min) roda a cada 1 min.
  - A função SQL `forbid_update_delete()` e a convenção de criar, em toda tabela de histórico, um `create trigger <tabela>_append_only before update or delete on <tabela> for each row execute function forbid_update_delete();`.

- [ ] **Passo 1: Escrever os testes que falham.**
  - **`BaseEntityIT`** usa `TransactionTemplate` com um commit por etapa e limpa os dados no `@AfterEach`.
    - `assignsUuidV7TimestampsAndVersion`: depois do commit, `id.version() == 7` e `version == 0`. Depois de um segundo commit alterando o registro: `version == 1` e `updatedAt` maior que antes.
    - `recordsEnversRevisionWithActor`: depois de criar e alterar em commits separados, `AuditReaderFactory.get(em).getRevisions(SampleRecord.class, id)` tem tamanho 2, e `changedBy` da revisão é `"system"`.
  - **`SchemaValidationIT.contextFailsWhenEntityHasUnmappedColumn`:**
    - roda `new SpringApplicationBuilder(BrokenSchemaApp.class).properties(...).run()`, numa configuração isolada em `testfixture.broken` com uma entidade cuja coluna não existe na migração;
    - a causa raiz da falha é `SchemaManagementException`.
  - **`ForeignKeyPolicyIT.noForeignKeyCascadesOrSetsNull`:** consulta `information_schema.referential_constraints` com o `JdbcClient` do Spring, permitido **só em teste**, e afirma que nenhuma `delete_rule` ou `update_rule` é `CASCADE` ou `SET NULL`. Roda com todas as migrações.
  - **`AppendOnlyGuardIT`:** `insert` em `sample_history` funciona; `update` e `delete` lançam `DataAccessException` com a mensagem `append-only`.
  - **`AesGcmSecretCipherTest`:**
    - `roundTrip`: o texto decifrado é igual ao original;
    - `sameInputDifferentOutput`: dois `encrypt` do mesmo texto dão resultados diferentes;
    - `tamperedCipherTextFails`: alterar um byte faz o `decrypt` lançar exceção.
  - **`GlobalExceptionHandlerTest`** (`@WebMvcTest` com controller de teste):
    - `businessErrorReturns422ProblemDetail`: `status 422` e `type == "https://open-commerce.dev/problems/sample-error"`;
    - `notFoundReturns404`;
    - `validationErrorReturns400WithFieldErrors`: `errors[0].field == "name"`;
    - `unexpectedErrorHidesDetails`: `status 500`, e `detail` não contém a mensagem da exceção nem `at io.github`.
  - **`EventPublicationIT`**, com um listener de teste `@ApplicationModuleListener`:
    - `completesPublicationAfterCommit`: publica dentro de um `TransactionTemplate`, espera com Awaitility até `completedEventPublications.findAll()` conter o evento;
    - `failedListenerIsResubmitted`: o listener falha na primeira tentativa e passa na segunda; espera com Awaitility até a publicação ficar concluída, com o reenvio agendado configurado para 1 s no teste.
- [ ] **Passo 2: Rodar.** `./mvnw -Dtest=AesGcmSecretCipherTest,GlobalExceptionHandlerTest -Dit.test='BaseEntityIT,SchemaValidationIT,ForeignKeyPolicyIT,AppendOnlyGuardIT,EventPublicationIT' verify`. Esperado: FAIL.
- [ ] **Passo 3: Implementar** o que está nas Interfaces. No `application.yml`:
  - `spring.jpa.properties.org.hibernate.envers.audit_table_suffix: _aud`;
  - `spring.modulith.events.jdbc.schema-initialization.enabled: false`;
  - `management.endpoints.web.exposure.include: health`;
  - `server.forward-headers-strategy: framework`;
  - no perfil `prod`: `logging.structured.format.console: ecs`.
- [ ] **Passo 4: Rodar** o comando do Passo 2. Esperado: PASS. Depois, `./mvnw verify`. Esperado: tudo verde.
- [ ] **Passo 5: Commits.** `feature(shared): Add base entity, auditing, persisted events, cipher and error handling` e `feature(shared): Add shared foundation tests`.

### Tarefa 5: Contrato OpenAPI e `api-client` (card F0-5)

**Arquivos:**
- Criar no backend:
  - `shared/web/MetaController.java`, `shared/web/StoreMetaResponse.java`;
  - `shared/config/StoreProperties.java`;
  - `shared/config/OpenApiConfig.java`;
  - `@ConfigurationPropertiesScan` em `OpenCommerceApplication`.
- Criar em `packages/api-client/`:
  - `package.json` (name `@open-commerce/api-client`; `exports` apontando para `./src/index.ts`; scripts `generate`, `test`, `typecheck` e `ci`);
  - `src/index.ts`;
  - os gerados e versionados `openapi.json` e `src/schema.d.ts`.
- Modificar: `pom.xml` (`springdoc-openapi-starter-webmvc-ui:3.3.0`).
- Teste: `shared/web/MetaControllerTest.java`, `backend/src/test/java/io/github/jixkls/opencommerce/OpenApiExportIT.java`, `packages/api-client/src/index.test.ts`.

**Interfaces:**
- Produz:
  - `GET /api/store/meta` → `StoreMetaResponse(String name, String currency)`. Os valores vêm de `opencommerce.store.name` (padrão `"open-commerce"`) e `opencommerce.store.currency` (padrão `"BRL"`).
  - `OpenApiConfig` fixa `servers` = `[{url: "/"}]`, e `springdoc.writer-with-order-by-keys: true`, para o spec sair determinístico.
  - Em `@open-commerce/api-client`: `export function createApiClient(baseUrl: string, options?: { fetch?: typeof fetch })`, que retorna o `createClient<paths>` do `openapi-fetch`. O `baseUrl` precisa ser absoluto. Também `export type { paths, components }`.
  - O script `generate` roda `openapi-typescript openapi.json -o src/schema.d.ts`.
  - O pacote exporta TypeScript fonte, e o Next precisa de `transpilePackages` (Tarefa 8).
- [ ] **Passo 1: Escrever os testes.**
  - `MetaControllerTest.returnsStoreNameAndCurrency`: `$.name == "open-commerce"` e `$.currency == "BRL"`.
  - `OpenApiExportIT.exportsDeterministicSpec`: usa MockMvc no `/v3/api-docs`, confirma que `paths./api/store/meta` existe, que `servers[0].url == "/"` e que duas chamadas devolvem bytes idênticos; grava o JSON formatado em `../packages/api-client/openapi.json`.
  - `index.test.ts`: com `fetch` injetado devolvendo `{name: "x", currency: "BRL"}`, `createApiClient("http://test", { fetch }).GET("/api/store/meta")` devolve `data.name === "x"`; `expectTypeOf(data).toEqualTypeOf<components["schemas"]["StoreMetaResponse"] | undefined>()`.
- [ ] **Passo 2: Rodar.** `./mvnw -Dtest=MetaControllerTest -Dit.test=OpenApiExportIT verify` e `yarn workspace @open-commerce/api-client test`. Esperado: FAIL.
- [ ] **Passo 3: Implementar.** Depois rodar `./mvnw -Dit.test=OpenApiExportIT verify && yarn api:generate`.
- [ ] **Passo 4: Rodar** os comandos do Passo 2. Esperado: PASS. Rodar a exportação duas vezes; `git diff --exit-code packages/api-client` fica sem diferença.
- [ ] **Passo 5: Commits.** `feature(apiContract): Expose OpenAPI contract and generate TypeScript client` e `feature(apiContract): Add contract and generated client tests`.

### Tarefa 6: Compose de desenvolvimento (card F0-6)

**Arquivos:** criar `docker-compose.yml` (raiz), `backend/src/main/resources/application-dev.yml` e `.env.example`

- [ ] **Passo 1:** `docker-compose.yml` com:
  - `postgres:18-alpine`, com volume nomeado montado em **`/var/lib/postgresql`** e variáveis com padrão (`POSTGRES_DB: ${POSTGRES_DB:-opencommerce}`, e o mesmo para usuário e senha), na porta `${POSTGRES_PORT:-5432}:5432`;
  - `axllent/mailpit` nas portas `${MAILPIT_SMTP_PORT:-1025}` e `${MAILPIT_UI_PORT:-8025}`.

  `application-dev.yml` com `jdbc:postgresql://localhost:${POSTGRES_PORT:5432}/${POSTGRES_DB:opencommerce}`, as credenciais com os mesmos padrões, SMTP `localhost:${MAILPIT_SMTP_PORT:1025}` e uma `opencommerce.security.encryption-key` de desenvolvimento, que é pública e só vale no perfil `dev`. O `.env.example` lista os mesmos nomes e documenta que os padrões já funcionam.
- [ ] **Passo 2: Verificar.** Rodar `docker compose up -d postgres mailpit`, depois `cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev`, e então `curl -s localhost:8080/actuator/health`. Esperado: `{"status":"UP"}`. Se uma porta estiver ocupada, trocar pela variável correspondente, **sem matar processos**.
- [ ] **Passo 3: Commit** `feature(devEnvironment): Add development compose with Postgres and Mailpit`.

### Tarefa 7: Esqueleto do admin (card F0-7)

**Arquivos:**
- Criar `admin/` (`package.json` com name `admin` e dependência `"@open-commerce/api-client": "workspace:*"`; Vite + React + TS + Tailwind v4; ESLint):
  - `admin/src/App.tsx`;
  - `admin/src/lib/api.ts`;
  - `admin/vite.config.ts`, com proxy de `/api` para `http://localhost:${BACKEND_PORT:-8080}`.
- Teste: `admin/src/App.test.tsx` (Vitest, Testing Library, jsdom).

**Interfaces:**
- Consome: `createApiClient` (Tarefa 5).
- Produz: `getApi(options?)` em `admin/src/lib/api.ts`, que retorna `createApiClient(window.location.origin, options)` e é criado **sob demanda**, não na importação do módulo.

- [ ] **Passo 1: Escrever o teste** `showsStoreNameFromApi`: `vi.mock("./lib/api")` devolve um cliente com `fetch` injetado que responde `{name: "Loja Teste", currency: "BRL"}`, e o `App` renderiza `Loja Teste`.
- [ ] **Passo 2: Rodar.** `yarn workspace admin test`. Esperado: FAIL.
- [ ] **Passo 3: Implementar** o `App`, que busca `/api/store/meta` e mostra o nome, e o script `ci` (`lint`, `typecheck`, `test` e `build`).
- [ ] **Passo 4: Rodar.** `yarn workspace admin ci`. Esperado: PASS.
- [ ] **Passo 5: Commits.** `feature(admin): Create admin panel skeleton` e `feature(admin): Add admin skeleton test`.

### Tarefa 8: Esqueleto do storefront (card F0-8)

**Arquivos:**
- Criar `storefront/` (`package.json` com name `storefront` e dependência `"@open-commerce/api-client": "workspace:*"`; Next.js com App Router, TS e Tailwind; ESLint direto, já que o `next lint` não existe mais):
  - `storefront/next.config.ts`, com `transpilePackages: ["@open-commerce/api-client"]`;
  - `storefront/src/lib/api.ts`;
  - `storefront/src/app/page.tsx`.
- Teste: `storefront/src/lib/api.test.ts` e `storefront/src/app/page.test.tsx`.

**Interfaces:**
- Consome: `createApiClient` (Tarefa 5).
- Produz: `getServerApi()`, que retorna `createApiClient(process.env.API_INTERNAL_URL ?? "http://localhost:8080")`. Ele só é usado em componentes de servidor.

- [ ] **Passo 1: Escrever os testes.**
  - `api.test.ts`: quando `API_INTERNAL_URL` está definida, `getServerApi` a usa.
  - `page.test.tsx`: com `vi.mock("../lib/api")`, `render(await Page())` contém o nome da loja.
- [ ] **Passo 2: Rodar.** `yarn workspace storefront test`. Esperado: FAIL.
- [ ] **Passo 3: Implementar.** A home busca o meta no servidor e renderiza `<h1>{name}</h1>`, com `export const dynamic = "force-dynamic"` só nesta página de esqueleto. Também o script `ci`.
- [ ] **Passo 4: Rodar.** `yarn workspace storefront ci`. Esperado: PASS.
- [ ] **Passo 5: Commits.** `feature(storefront): Create storefront skeleton with SSR` e `feature(storefront): Add storefront skeleton tests`.

### Tarefa 9: CI e Dependabot (card F0-9)

**Arquivos:** criar `.github/workflows/ci.yml`, `.github/dependabot.yml` e `backend/.mvn/maven.config`; alterar `backend/pom.xml`, `backend/.mvn/wrapper/maven-wrapper.properties` e `docker-compose.yml`

- [ ] **Passo 1:** `ci.yml` com três jobs em `ubuntu-latest`:
  - **backend:** `actions/setup-java` (Temurin 25, `cache: maven`) e `cd backend && ./mvnw -B verify`.
  - **frontend:**
    - `npm i -g corepack@<versão do mise.toml> && corepack enable` **antes** do `actions/setup-node` (Node 26.15.1, `cache: yarn`);
    - `yarn install --immutable`;
    - `yarn ci`.
  - **contract:**
    - instala Java e Node como acima;
    - `cd backend && ./mvnw -B -Dit.test=OpenApiExportIT -DskipTests=false verify`;
    - `yarn api:generate`;
    - `git diff --exit-code packages/api-client || (echo "Cliente da API desatualizado: rode ./mvnw -Dit.test=OpenApiExportIT verify && yarn api:generate" && exit 1)`.
- [ ] **Passo 2:** `dependabot.yml` com os ecossistemas `maven` (`/backend`), `npm` (`/`), `github-actions` (`/`), `docker` (`/backend`, para o Dockerfile) e `docker-compose` (`/`), todos semanais e com um grupo por ecossistema (`groups` com `patterns: ["*"]`), para chegar um PR por ecossistema por semana.
- [ ] **Passo 3: Proteção contra supply chain.**
  - `maven-wrapper.properties`: `distributionSha256Sum` com o SHA-256 do `apache-maven-3.9.16-bin.zip`.
  - `backend/.mvn/maven.config` com `--strict-checksums`: o build falha se o checksum de um artefato baixado não bate (por padrão o Maven só avisa). Vale local e no CI.
  - `maven-enforcer-plugin` no `pom.xml` com as regras `requireReleaseDeps` e `banDynamicVersions`, para que dependência `SNAPSHOT` ou com faixa de versão quebre o build. Conferir os nomes das regras na versão do plugin gerenciada pelo Boot.
  - Toda Action do `ci.yml` fixada pelo SHA completo do commit, com a versão em comentário (`uses: actions/checkout@<sha> # v7`). O Dependabot atualiza o SHA.
  - Mailpit em versão fixa no `docker-compose.yml`, no lugar de `latest`.
  - Ficam fora, de propósito: verificação de assinaturas PGP das dependências (custo alto de manutenção da lista de chaves) e imagens Docker fixadas por digest (F9).
- [ ] **Passo 4: Verificar.** No PR, os três jobs ficam verdes. Testes negativos, revertidos depois de cada um:
  - alterar um campo de `StoreMetaResponse` sem regenerar: o job `contract` falha com a mensagem;
  - alterar um caractere do `distributionSha256Sum`: o `./mvnw` falha;
  - adicionar uma dependência com versão `[1.0,)`: o build falha no Enforcer;
  - `grep -nE "uses: [^@]+@v[0-9]" .github/workflows/*.yml` não encontra nada.
- [ ] **Passo 5: Commit** `feature(ci): Add CI pipeline, Dependabot and supply chain checks`.

### Tarefa 10: Infraestrutura de E2E (card F0-10)

**Arquivos:**
- Criar:
  - `backend/Dockerfile`, `admin/Dockerfile` e `storefront/Dockerfile` (multi-stage, mínimos; a F9-1 endurece depois);
  - o perfil `apps` em `docker-compose.yml` (raiz);
  - `e2e/` (`package.json` com name `e2e`, `playwright.config.ts`, `tests/smoke.spec.ts`);
  - o job `e2e` no `ci.yml`.

- [ ] **Passo 1: Escrever o teste** `smoke.spec.ts`:
  - a home do storefront mostra o nome da loja;
  - a página do admin carrega sem erro no console;
  - nenhuma requisição para `/api` devolve status ≥ 500 (análise de rede com `page.on("response")`).
- [ ] **Passo 2: Rodar.** `docker compose --profile apps up -d --build && yarn workspace e2e test`. Esperado: FAIL antes dos Dockerfiles e do perfil.
- [ ] **Passo 3: Implementar** os Dockerfiles, o perfil `apps` (backend com perfil `dev`; storefront com `API_INTERNAL_URL=http://backend:8080`) e o job `e2e` no CI, que sobe o compose e roda o Playwright headless.
- [ ] **Passo 4: Rodar** o comando do Passo 2. Esperado: PASS, local e no CI.
- [ ] **Passo 5: Commits.** `feature(e2e): Add E2E test infrastructure with Playwright` e `feature(e2e): Add E2E smoke test`.

### Tarefa 11: Documentação de arquitetura (card F0-11)

**Arquivos:** criar `architecture.md`, `layers.md`, `security.md` e `secrets.md` em `docs/pt-BR/` (fonte) e a tradução de cada um, com o mesmo nome, em `docs/en/`

- [ ] **Passo 1:** `architecture.md` com:
  - o mapa dos módulos (§5 do design);
  - a convenção `<modulo>.api` com `@NamedInterface`;
  - o fluxo de eventos (publicação, registro e reenvio);
  - o contrato OpenAPI e a geração do cliente.
- [ ] **Passo 2:** `layers.md` com as 10 camadas da §6. Para cada camada: responsabilidade, o que pode, o que não pode e um exemplo curto de código correto e de código proibido (`@Query` com string e SQL nativo, barrados pelo ArchUnit). Também:
  - a convenção `XRepositoryCustom` + `XRepositoryImpl` com `JPAQueryFactory`;
  - a regra do `_aud` na mesma migração;
  - a regra do trigger append-only nas tabelas de histórico;
  - onde ficam os fixtures de teste (`io.github.jixkls.testfixture`).
- [ ] **Passo 3:** `security.md` com as regras que já valem: sem segredos no repositório, `SecretCipher`, `ProblemDetail` sem detalhes, FKs `RESTRICT` e append-only. As demais ficam como pendentes, com o card de cada uma (roadmap).
- [ ] **Passo 4:** `secrets.md` com o uso do Infisical (`infisical login`, `infisical init`, `infisical run -- ./mvnw spring-boot:run`) e com a regra de que a chave de cifra de produção nunca é a de desenvolvimento.
- [ ] **Passo 5: Verificar.** Todo caminho de arquivo citado nos documentos existe (`grep -o` dos caminhos + `test -e` para cada um).
- [ ] **Passo 6: Commit** `feature(docs): Document architecture, layers, security and secrets`.
