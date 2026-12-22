# Arquitetura do open-commerce

> 🌐 **Português (fonte)** · [English](../en/architecture.md)

Este documento descreve a arquitetura **que existe hoje no código** (branch `develop`). Quando este arquivo divergir do código, vale o código.

Documentos relacionados: [Camadas](layers.md) · [Segurança](security.md) · [Documento de design](design/2026-12-18-open-commerce-design.md) · [Roadmap](plans/2026-12-18-roadmap.md)

---

## 1. Visão geral

O `open-commerce` é um monorepo com um **monólito modular** em Spring Boot, dois frontends TypeScript e testes ponta a ponta:

| Área                     | Caminho                                              | Tecnologia (estado atual)                                                                                                                                                                                |
| ------------------------ | ---------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Backend                  | `backend/`                                           | Java 25, Spring Boot 4.2.1, Spring Modulith 2.2.0, Maven Wrapper (`backend/mvnw`), PostgreSQL, Flyway, Spring Data JPA, QueryDSL (fork `io.github.openfeign.querydsl`), MapStruct 1.6.3, springdoc 3.3.0 |
| Painel admin             | `admin/`                                             | Vite, React, Tailwind CSS                                                                                                                                                                                |
| Storefront de referência | `storefront/`                                        | Next.js (SSR)                                                                                                                                                                                            |
| Cliente da API           | `packages/api-client/`                               | OpenAPI exportado pelo backend (`packages/api-client/openapi.json`) e tipos/cliente TypeScript gerados (`packages/api-client/src/schema.d.ts`, `packages/api-client/src/index.ts`)                       |
| Testes E2E               | `e2e/`                                               | Playwright (`e2e/playwright.config.ts`, `e2e/tests/smoke.spec.ts`)                                                                                                                                       |
| Ambiente local           | `docker-compose.yml`, `mise.toml`, `.env.example`    | `postgres:18-alpine`, `axllent/mailpit:v1.35.1` e perfil opcional `apps` (`backend`, `admin`, `storefront`)                                                                                              |
| Automação e CI           | `.github/workflows/ci.yml`, `.github/dependabot.yml` | GitHub Actions (5 jobs) e Dependabot                                                                                                                                                                     |

A raiz `package.json` gerencia os workspaces JS (`admin`, `storefront`, `e2e`, `packages/*`) com Yarn `4.19.0`. No CI (`.github/workflows/ci.yml`), são usados Node `26.15.1`, corepack `0.37.0` e Java `25` (Temurin), mantidos em sincronia com `mise.toml`.

### O que já existe em execução

- O backend expõe um único endpoint funcional: `GET /api/store/meta`, implementado em `backend/src/main/java/org/opencommerce/shared/web/MetaController.java`, retornando `StoreMetaResponse` (`name` e `currency`) lido de `StoreProperties` (`opencommerce.store`, padrões `"open-commerce"` e `"BRL"`).
- O Actuator expõe apenas `health` (`/actuator/health`), configurado em `backend/src/main/resources/application.yml`.
- O storefront (`storefront/src/app/page.tsx`) e o admin (`admin/src/App.tsx`) consomem `/api/store/meta` para exibir o nome da loja.
- Não há tabelas de domínio ainda. As migrações em `backend/src/main/resources/db/migration/` criam só a base compartilhada: `V1__baseline.sql`, `V2__audit_revision.sql` (revisões do Envers), `V3__event_publication.sql` (eventos do Spring Modulith) e `V4__append_only_guard.sql` (proteção das tabelas de histórico). As tabelas previstas para o Marco 1 estão na [modelagem de dados](design/2026-12-21-database-model.md).

---

## 2. Módulos e fronteiras (Spring Modulith)

O ponto de entrada é `backend/src/main/java/org/opencommerce/OpenCommerceApplication.java`. Cada pacote de primeiro nível dentro de `org.opencommerce` é um módulo declarado com `@ApplicationModule` no seu `package-info.java`.

Hoje existem **15 módulos**. Apenas `shared` está marcado como `ApplicationModule.Type.OPEN` (acessível por todos os outros); os demais 14 são módulos fechados por padrão e ainda contêm apenas o `package-info.java`:

| Módulo         | `displayName`  | Tipo             | Caminho                                                                 | Responsabilidade declarada                                                                                                          |
| -------------- | -------------- | ---------------- | ----------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------- |
| `cart`         | `Cart`         | fechado (padrão) | `backend/src/main/java/org/opencommerce/cart/package-info.java`         | Carrinho de compras                                                                                                                 |
| `catalog`      | `Catalog`      | fechado (padrão) | `backend/src/main/java/org/opencommerce/catalog/package-info.java`      | Produto, variação, categoria, imagens e estoque (mundo Loja)                                                                        |
| `channel`      | `Channel`      | fechado (padrão) | `backend/src/main/java/org/opencommerce/channel/package-info.java`      | Contrato `SalesChannel` para canais de venda externos                                                                               |
| `content`      | `Content`      | fechado (padrão) | `backend/src/main/java/org/opencommerce/content/package-info.java`      | Blog e redirecionamentos 301                                                                                                        |
| `customer`     | `Customer`     | fechado (padrão) | `backend/src/main/java/org/opencommerce/customer/package-info.java`     | Clientes PF/PJ, endereços e conta                                                                                                   |
| `fiscal`       | `Fiscal`       | fechado (padrão) | `backend/src/main/java/org/opencommerce/fiscal/package-info.java`       | Contrato `FiscalIssuer` e implementação `java-nfe` (Sefaz)                                                                          |
| `identity`     | `Identity`     | fechado (padrão) | `backend/src/main/java/org/opencommerce/identity/package-info.java`     | Usuários admin, autenticação de clientes, papéis, 2FA e auditoria                                                                   |
| `marketing`    | `Marketing`    | fechado (padrão) | `backend/src/main/java/org/opencommerce/marketing/package-info.java`    | Cupons e banners                                                                                                                    |
| `notification` | `Notification` | fechado (padrão) | `backend/src/main/java/org/opencommerce/notification/package-info.java` | E-mails transacionais e registro dos enviados                                                                                       |
| `order`        | `Order`        | fechado (padrão) | `backend/src/main/java/org/opencommerce/order/package-info.java`        | Checkout, pedido, máquina de estados, reserva de estoque e devoluções                                                               |
| `payment`      | `Payment`      | fechado (padrão) | `backend/src/main/java/org/opencommerce/payment/package-info.java`      | Contrato `PaymentGateway` e implementação Mercado Pago                                                                              |
| `review`       | `Review`       | fechado (padrão) | `backend/src/main/java/org/opencommerce/review/package-info.java`       | Avaliações de produto e moderação                                                                                                   |
| `shared`       | `Shared`       | `OPEN`           | `backend/src/main/java/org/opencommerce/shared/package-info.java`       | Classes base, erros, segurança e utilidades transversais (contém `config/`, `crypto/`, `error/`, `event/`, `persistence/` e `web/`) |
| `shipping`     | `Shipping`     | fechado (padrão) | `backend/src/main/java/org/opencommerce/shipping/package-info.java`     | Contrato `ShippingProvider`, implementação Melhor Envio e rastreio                                                                  |
| `storage`      | `Storage`      | fechado (padrão) | `backend/src/main/java/org/opencommerce/storage/package-info.java`      | Armazenamento de arquivos (disco local ou S3/R2)                                                                                    |

### Como as fronteiras funcionam hoje

- No Spring Modulith, um módulo fechado expõe apenas o que estiver no pacote raiz do módulo ou em subpacotes anotados com `@NamedInterface`. Ainda **não** há nenhum subpacote `api/` nem anotação `@NamedInterface` no código porque os módulos de domínio ainda não possuem classes.
- Subpacotes internos (por exemplo, `internal`) não podem ser acessados por outros módulos. Um exemplo deliberadamente inválido existe em `backend/src/test/java/org/testfixture/violation/` (`ViolationFixtureApplication.java`, `a/AService.java`, `b/BService.java`, `b/internal/BSecret.java`).
- Quando um módulo precisar expor serviços, DTOs ou eventos a outro módulo, deve fazê-lo apenas pela interface pública do módulo (nunca expondo entidades ou repositórios).
- **Eventos entre módulos:** o Event Publication Registry do Spring Modulith está ativo (`spring-modulith-starter-jdbc` em `backend/pom.xml`, tabela `event_publication` criada por `V3__event_publication.sql`). O evento é gravado na mesma transação de quem o publica; `backend/src/main/java/org/opencommerce/shared/event/EventResubmissionJob.java` reenvia os que falharam, e o monitor de staleness (`spring.modulith.events.staleness` em `backend/src/main/resources/application.yml`) marca como falhos os que ficam travados por mais de 5 minutos. Um listener que passe desse prazo é reenviado em paralelo, então listeners devem ser curtos e idempotentes.

### Como decidir em qual módulo vai código novo

1. Se é transversal e sem regra de negócio de domínio (configuração global, infraestrutura comum, utilitários compartilhados), vai em `shared`.
2. Se pertence a uma área de negócio, use a tabela acima (ex.: regra de cupom vai em `marketing`; regra de frete em `shipping`; envio de e-mail em `notification`; autenticação e papéis em `identity`).
3. Para saber em qual **subpacote/camada** dentro do módulo o arquivo entra, veja [layers.md](layers.md).

---

## 3. Persistência e histórico

### O que já existe no código

- **Schema controlado pelo Flyway:** `spring.flyway.locations: classpath:db/migration` e `spring.jpa.hibernate.ddl-auto: validate` em `backend/src/main/resources/application.yml`. O Hibernate não cria nem altera tabelas; se entidade e schema divergirem, a aplicação não sobe.
- **Open Session in View desligado:** `spring.jpa.open-in-view: false` em `backend/src/main/resources/application.yml`.
- **Migração baseline:** `backend/src/main/resources/db/migration/V1__baseline.sql` executa `SELECT 1;` e documenta em comentário duas convenções para as próximas migrações: chaves estrangeiras sempre com `ON DELETE RESTRICT` e entidades auditadas trazendo sua tabela `*_aud` na mesma migração. `ForeignKeyPolicyIT` impede `CASCADE` e `SET NULL` nas chaves estrangeiras (seção 5); a regra das tabelas `*_aud` ainda não tem teste.
- **Entidade base:** `backend/src/main/java/org/opencommerce/shared/persistence/BaseEntity.java` dá a toda entidade `id` UUIDv7, `created_at`/`updated_at` em UTC e `@Version` (lock otimista).
- **Hibernate Envers:** `hibernate-envers` em `backend/pom.xml`, tabelas de auditoria com sufixo `_aud` (`org.hibernate.envers.audit_table_suffix` em `backend/src/main/resources/application.yml`) e revisões na tabela `audit_revision` (`V2__audit_revision.sql`). `AuditRevisionListener` grava em cada revisão quem fez a mudança, via `CurrentActorProvider`; enquanto não há login, o padrão `SystemActorProvider` grava `system`.
- **Histórico append-only:** `V4__append_only_guard.sql` cria a função `forbid_update_delete()`. Cada tabela de histórico usa dois triggers com ela: `BEFORE UPDATE OR DELETE ... FOR EACH ROW` e `BEFORE TRUNCATE ... FOR EACH STATEMENT`.
- **QueryDSL (fork OpenFeign):** `querydsl-bom` `7.8.2` e `querydsl-apt` `7.8` (classificador `jpa`) em `backend/pom.xml`, junto com o bean `JPAQueryFactory` em `backend/src/main/java/org/opencommerce/shared/persistence/QuerydslConfig.java`. A compatibilidade com Hibernate/Spring Boot 4 e PostgreSQL real é testada em `backend/src/test/java/org/opencommerce/shared/persistence/QuerydslCompatibilityIT.java`, incluindo atualização condicional (`where quantity >= 5`).
- **Proibição de consultas em string:** validada por `backend/src/test/java/org/opencommerce/ArchitectureRulesTest.java` (detalhes em [layers.md](layers.md)).
- **PostgreSQL real nos testes:** `backend/src/test/java/org/opencommerce/TestcontainersConfiguration.java` fornece o banco em container para os testes `*IT`.

### O que está no design, mas ainda não existe no código

- **Tabelas de domínio**, soft delete e as tabelas `*_aud` de cada cadastro entram com as funcionalidades, seguindo a [modelagem de dados](design/2026-12-21-database-model.md).
- O **plano B** do design (§3), caso o QueryDSL apresente limitação futura, é a Criteria API do JPA — já liberada em `ArchitectureRulesTest.java`.

---

## 4. Contrato da API

- `backend/src/main/java/org/opencommerce/shared/config/OpenApiConfig.java` configura o título (`open-commerce API`), versão (`v1`) e servidor `/`.
- `backend/src/main/resources/application.yml` ativa `springdoc.writer-with-order-by-keys: true` e `springdoc.writer-with-default-pretty-printer: true` para saída determinística.
- `backend/src/test/java/org/opencommerce/OpenApiExportIT.java` verifica que duas chamadas seguidas a `/v3/api-docs` geram exatamente os mesmos bytes, valida `/api/store/meta` e `servers[0].url == "/"`, e grava `packages/api-client/openapi.json`.
- O comando `yarn api:generate` (em `package.json`) regenera o cliente TypeScript em `packages/api-client/`, e o job `contract` em `.github/workflows/ci.yml` falha se o conteúdo versionado estiver desatualizado.

---

## 5. Regras garantidas pelo build e pelo CI

| Regra                                                                                                            | Onde é garantida                                                                                                                        | Detalhes                                                                                                                                                                                       |
| ---------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Lista exata dos 15 módulos e respeito às fronteiras                                                              | `backend/src/test/java/org/opencommerce/ModularityTest.java` (`verifiesModuleStructure`, `detectsIllegalCrossModuleAccess`)             | Executa `ApplicationModules.of(OpenCommerceApplication.class).verify()` e prova a detecção de violação com `backend/src/test/java/org/testfixture/violation/ViolationFixtureApplication.java`. |
| Proibido `@Query`, `@NativeQuery`, `NamedQuery` e `NamedNativeQuery` (Jakarta e Hibernate) em produção           | `backend/src/test/java/org/opencommerce/ArchitectureRulesTest.java` (`NO_STRING_QUERY_ANNOTATIONS`, `productionCodeHasNoStringQueries`) | Escopo: `org.opencommerce` sem classes de teste; provado com fixtures em `backend/src/test/java/org/testfixture/forbidden/`.                                                                   |
| Proibido `create...Query(String...)` em `EntityManager` ou subtipos (ex.: `Session`)                             | `backend/src/test/java/org/opencommerce/ArchitectureRulesTest.java` (`NO_STRING_QUERY_CREATION`, `criteriaQueryIsAllowed`)              | Sobrecargas da Criteria API são permitidas e validadas com `CriteriaQueryCaller.java` e `CriteriaModificationCaller.java`.                                                                     |
| Proibido `JdbcTemplate`, `NamedParameterJdbcTemplate` e `JdbcClient` em produção                                 | `backend/src/test/java/org/opencommerce/ArchitectureRulesTest.java` (`NO_JDBC_TEMPLATE`)                                                | Provado com `JdbcTemplateUser.java`, `NamedParameterJdbcTemplateUser.java` e `JdbcClientUser.java`.                                                                                            |
| Compatibilidade do QueryDSL e update condicional atômico no PostgreSQL                                           | `backend/src/test/java/org/opencommerce/shared/persistence/QuerydslCompatibilityIT.java`                                                | Usa Testcontainers, `backend/src/test/java/org/testfixture/spike/` e `backend/src/test/resources/db/testfixture/spike/V9001__spike_item.sql`.                                                  |
| Nenhuma chave estrangeira usa `CASCADE` ou `SET NULL`                                                            | `backend/src/test/java/org/opencommerce/shared/persistence/ForeignKeyPolicyIT.java` (`noForeignKeyCascadesOrSetsNull`)                  | Consulta `information_schema.referential_constraints` e falha se alguma FK usar `CASCADE` ou `SET NULL`.                                                                                       |
| Entidade que diverge do schema impede a subida                                                                   | `backend/src/test/java/org/opencommerce/shared/persistence/SchemaValidationIT.java` (`contextFailsWhenEntityHasUnmappedColumn`)         | Sobe uma aplicação de teste com uma coluna que não existe no banco e exige `SchemaManagementException`.                                                                                        |
| Tabela de histórico recusa `UPDATE`, `DELETE` e `TRUNCATE`                                                       | `backend/src/test/java/org/opencommerce/shared/persistence/AppendOnlyGuardIT.java` (`allowsInsertAndForbidsUpdateAndDelete`)            | Usa a tabela `sample_history` de `backend/src/test/resources/db/testfixture/base/V9100__sample_record.sql`.                                                                                    |
| Entidade base com UUIDv7, datas, versão, revisão do Envers com autor e lock otimista                             | `backend/src/test/java/org/opencommerce/shared/persistence/BaseEntityIT.java`                                                           | `assignsUuidV7TimestampsAndVersion`, `recordsEnversRevisionWithActor` e `concurrentUpdateThrowsOptimisticLockException`.                                                                       |
| Evento é concluído após o commit, o que falhou é reenviado e um listener lento não é reenviado enquanto processa | `backend/src/test/java/org/opencommerce/shared/event/EventPublicationIT.java`                                                           | `completesPublicationAfterCommit`, `failedListenerIsResubmitted` e `slowListenerIsNotResubmittedWhileProcessing`.                                                                              |
| Cifra AES-256-GCM de segredos e chave validada na subida                                                         | `backend/src/test/java/org/opencommerce/shared/crypto/AesGcmSecretCipherTest.java`                                                      | Ida e volta, adulteração detectada, chave com tamanho ou Base64 inválido e aplicação que não sobe sem chave válida fora do `dev`.                                                              |
| Erros da API em `ProblemDetail` (RFC 9457), sem detalhes internos no 500                                         | `backend/src/test/java/org/opencommerce/shared/web/GlobalExceptionHandlerTest.java`                                                     | 422, 404, 400 de validação, JSON malformado (400), rota inexistente (404), método errado (405) e erro inesperado (500).                                                                        |
| Aplicação sobe com `ddl-auto: validate`, Actuator `UP` e todas as migrações Flyway aplicadas                     | `backend/src/test/java/org/opencommerce/OpenCommerceApplicationIT.java`                                                                 | Executado contra PostgreSQL real via Testcontainers.                                                                                                                                           |
| Profile `dev` sobe saudável e envia e-mail ao Mailpit                                                            | `backend/src/test/java/org/opencommerce/DevProfileIT.java`                                                                              | Sobe `axllent/mailpit:v1.35.1` via Testcontainers e valida `/actuator/health` e entrega na API do Mailpit.                                                                                     |
| Contrato de `GET /api/store/meta`                                                                                | `backend/src/test/java/org/opencommerce/shared/web/MetaControllerTest.java`                                                             | Slice `@WebMvcTest` validando `name: "open-commerce"` e `currency: "BRL"`.                                                                                                                     |
| Sem dependências `SNAPSHOT` nem versões dinâmicas no Maven                                                       | `maven-enforcer-plugin` em `backend/pom.xml` (`requireReleaseDeps`, `banDynamicVersions`)                                               | Executado no build Maven nos jobs `compile` e `build` do CI.                                                                                                                                   |
| Testes `*IT` executados no `verify`/`install`                                                                    | `maven-failsafe-plugin` em `backend/pom.xml`                                                                                            | Sem ele, classes `*IT` seriam ignoradas silenciosamente.                                                                                                                                       |
| GitHub Actions fixadas por SHA completo (40 hex)                                                                 | Job `compile` em `.github/workflows/ci.yml`                                                                                             | Varre `uses:` em `.github/workflows/*.yml` antes do build.                                                                                                                                     |
| Lint, typecheck, testes e build dos projetos JS                                                                  | Job `frontend` em `.github/workflows/ci.yml`                                                                                            | Executa `yarn install --immutable` e `yarn ci`.                                                                                                                                                |
| OpenAPI determinístico e cliente TypeScript sincronizado                                                         | `backend/src/test/java/org/opencommerce/OpenApiExportIT.java` + job `contract` em `.github/workflows/ci.yml`                            | Roda `OpenApiExportIT` e `yarn api:generate`; falha se houver diff em `packages/api-client`.                                                                                                   |
| Stack completa em containers, SSR, `/api/store/meta` 200, sem erros `>= 500` nem de console                      | Job `e2e` em `.github/workflows/ci.yml` + `e2e/tests/smoke.spec.ts`                                                                     | Sobe `docker compose --profile apps up -d --build --wait --wait-timeout 600` e roda `yarn workspace e2e test` com `e2e/playwright.config.ts`.                                                  |

No `backend/pom.xml`, o `maven-compiler-plugin` registra três processadores de anotação: `querydsl-apt` (`7.8`, classificador `jpa`), `jakarta.persistence-api` (versão gerenciada pelo parent Spring Boot) e `mapstruct-processor` (`1.6.3`).
