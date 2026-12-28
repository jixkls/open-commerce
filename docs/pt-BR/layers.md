# Camadas dentro de cada módulo

> 🌐 **Português (fonte)** · [English](../en/layers.md)

Este documento define onde cada tipo de classe entra dentro de um módulo e o que o build permite ou proíbe.

Documentos relacionados: [Arquitetura](architecture.md) · [Segurança](security.md) · [Documento de design (§6)](design/2026-12-18-open-commerce-design.md)

---

## 1. Estrutura real hoje (`shared`)

Hoje, além do `shared`, só os módulos `identity` e `storage` têm classes Java além de `package-info.java`. O `shared` está organizado em seis subpacotes:

| Subpacote existente | Arquivos                                                                                                                                                                                                                                           | Papel                                                                                                            |
| ------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------- |
| `config/`           | `backend/src/main/java/org/opencommerce/shared/config/`: `OpenApiConfig.java`, `SchedulingConfig.java`, `StoreProperties.java`                                                                                                                     | Configuração do SpringDoc/OpenAPI, propriedades (`@ConfigurationProperties`) e agendamento (`@EnableScheduling`) |
| `crypto/`           | `backend/src/main/java/org/opencommerce/shared/crypto/`: `AesGcmSecretCipher.java`, `EncryptionProperties.java`, `SecretCipher.java`                                                                                                               | Cifra AES-256-GCM dos segredos guardados no banco e a chave (`opencommerce.security.encryption-key`)             |
| `error/`            | `backend/src/main/java/org/opencommerce/shared/error/`: `BusinessException.java`, `NotFoundException.java`, `TooManyAttemptsException.java`                                                                                                        | Exceções de regra de negócio (422), de recurso inexistente (404) e de excesso de tentativas (429)                |
| `event/`            | `backend/src/main/java/org/opencommerce/shared/event/`: `EventResubmissionJob.java`, `EventResubmissionProperties.java`                                                                                                                            | Reenvio agendado dos eventos do Spring Modulith que falharam                                                     |
| `persistence/`      | `backend/src/main/java/org/opencommerce/shared/persistence/`: `AuditPersistenceConfig.java`, `AuditRevision.java`, `AuditRevisionListener.java`, `BaseEntity.java`, `CurrentActorProvider.java`, `EntityHistoryReader.java`, `EntityRevision.java`, `FieldChange.java`, `QuerydslConfig.java`, `RevisionKind.java`, `SystemActorProvider.java` | Bean `JPAQueryFactory`, entidade base e auditoria com Envers                                                     |
| `web/`              | `backend/src/main/java/org/opencommerce/shared/web/`: `GlobalExceptionHandler.java`, `MetaController.java`, `StoreMetaResponse.java`                                                                                                               | Endpoint `GET /api/store/meta` com seu DTO e tratamento global de erros em `ProblemDetail`                       |

Os outros 12 módulos ainda contêm apenas o `package-info.java` (listados em [architecture.md](architecture.md)).

> **Diferença intencional para observar:** o design (§6) propõe `controller/` e `dto/` para os módulos de domínio; no `shared` atual, o endpoint e seu record ficam juntos em `web/`. A convenção de camadas abaixo guia o código novo de domínio — desvios justificados podem ser discutidos no PR.

---

## 2. Convenção de camadas para módulos de domínio (design §6)

Conforme os módulos forem ganhando funcionalidade nas próximas fases, cada responsabilidade tem um subpacote esperado:

| Camada         | Pode                                                                                                                                             | Não pode                                                        |
| -------------- | ------------------------------------------------------------------------------------------------------------------------------------------------ | --------------------------------------------------------------- |
| `controller/`  | Receber HTTP, validar DTO de entrada (Bean Validation), chamar `service/` e devolver DTO de resposta                                             | Ter regra de negócio, acessar `repository/`, expor entidade JPA |
| `dto/`         | Records de entrada e saída da API e da API pública do módulo                                                                                     | Conter regra ou lógica de negócio                               |
| `mapper/`      | Converter entidade ↔ DTO (MapStruct está configurado em `backend/pom.xml`)                                                                       | Acessar banco ou conter regra de negócio                        |
| `service/`     | Concentrar regra de negócio e transações (`@Transactional`), orquestrar `repository/`, chamar a API pública de outros módulos e publicar eventos | Conhecer tipos HTTP (request/response)                          |
| `repository/`  | Interfaces Spring Data e consultas QueryDSL                                                                                                      | Ter regra de negócio, SQL nativo ou JPQL em string              |
| `entity/`      | Mapeamento JPA e invariantes simples da própria entidade                                                                                         | Depender de `service/`                                          |
| `helper/`      | Funções puras e sem estado (cálculos, formatação)                                                                                                | Fazer I/O, acessar banco ou chamar HTTP                         |
| `integration/` | Clientes HTTP de APIs externas e adaptadores das interfaces de integração                                                                        | Conter regra de negócio do domínio                              |
| `event/`       | Eventos publicados ou consumidos pelo módulo                                                                                                     | —                                                               |
| `config/`      | Configuração e `@ConfigurationProperties` do módulo                                                                                              | —                                                               |

O teste `ModularityTest.java` não verifica essas camadas internas — hoje ele garante **fronteiras entre módulos**. As regras de acesso a dados abaixo são garantidas automaticamente por `ArchitectureRulesTest.java`.

---

## 3. O que é permitido e proibido (com exemplos e testes)

### Consultas a banco de dados

Garantido por: `backend/src/test/java/org/opencommerce/ArchitectureRulesTest.java` (`productionCodeHasNoStringQueries`).

#### Permitido

- **Métodos derivados do Spring Data** (validados na subida da aplicação):
  ```java
  // Exemplo ilustrativo
  public interface ProductRepository extends JpaRepository<Product, UUID> {
      Optional<Product> findBySlug(String slug);
  }
  ```
- **QueryDSL** com `JPAQueryFactory` (`backend/src/main/java/org/opencommerce/shared/persistence/QuerydslConfig.java`) e classes `Q*` geradas pelo `querydsl-apt`, como no teste `backend/src/test/java/org/opencommerce/shared/persistence/QuerydslCompatibilityIT.java`:
  ```java
  var item = QSpikeItem.spikeItem;
  queryFactory.update(item)
          .set(item.quantity, item.quantity.subtract(5))
          .where(item.id.eq(saved.getId()), item.quantity.goe(5))
          .execute();
  ```
- **Criteria API do JPA** (exemplos validados como permitidos em `ArchitectureRulesTest.criteriaQueryIsAllowed()`): `backend/src/test/java/org/testfixture/forbidden/CriteriaQueryCaller.java` e `backend/src/test/java/org/testfixture/forbidden/CriteriaModificationCaller.java`.
- **SQL escrito à mão apenas em migrações Flyway** em `backend/src/main/resources/db/migration/`, para definir schema — nunca para consultar em código Java.

#### Proibido (quebra o build)

Todas as 13 formas proibidas abaixo têm fixtures correspondentes em `backend/src/test/java/org/testfixture/forbidden/` e são verificadas em `ArchitectureRulesTest.java`:

| Padrão proibido                                                                                                                                                                                                               | Regra em `ArchitectureRulesTest.java` | Fixtures de prova                                                                                                                                                                 |
| ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `@Query`, `@NativeQuery` (Spring Data), `NamedQuery`, `NamedQueries`, `NamedNativeQuery`, `NamedNativeQueries` (Jakarta ou Hibernate)                                                                                         | `NO_STRING_QUERY_ANNOTATIONS`         | `QueryAnnotationRepository.java`, `NativeQueryAnnotationRepository.java`, `NamedQueryEntity.java`, `NamedNativeQueryEntity.java`                                                  |
| `createQuery(String, ...)`, `createNativeQuery(String, ...)`, `createSelectionQuery(String, ...)`, `createMutationQuery(String, ...)` ou qualquer `create\w*Query(String...)` em `EntityManager` ou subtipos (ex.: `Session`) | `NO_STRING_QUERY_CREATION`            | `NativeQueryCaller.java`, `StringQueryCaller.java`, `StringQueryWithoutResultTypeCaller.java`, `SessionQueryCaller.java`, `SelectionQueryCaller.java`, `MutationQueryCaller.java` |
| `JdbcTemplate`, `NamedParameterJdbcTemplate`, `JdbcClient`                                                                                                                                                                    | `NO_JDBC_TEMPLATE`                    | `JdbcTemplateUser.java`, `NamedParameterJdbcTemplateUser.java`, `JdbcClientUser.java`                                                                                             |

Exemplo que falha no build:

```java
// Proibido: JPQL em string via @Query
public interface BadRepository extends JpaRepository<Item, Long> {
    @Query("select i from Item i where i.name = :name")
    List<Item> findAllByName(String name);
}
```

### Acesso entre módulos

Garantido por: `backend/src/test/java/org/opencommerce/ModularityTest.java`.

- **Permitido:** qualquer módulo depender de `shared` (marcado como `OPEN` em `backend/src/main/java/org/opencommerce/shared/package-info.java`) ou da interface pública exposta por outro módulo (raiz do pacote ou subpacote anotado com `@NamedInterface`).
- **Proibido:** importar classes internas de outro módulo — como em `backend/src/test/java/org/testfixture/violation/a/AService.java` acessando `backend/src/test/java/org/testfixture/violation/b/internal/BSecret.java`.

### Guia rápido: onde colocar um arquivo novo?

1. Escolha o **módulo** em [architecture.md](architecture.md).
2. Escolha a **camada** na tabela da seção 2 deste documento.
3. Se criar uma nova tabela ou alterar coluna, adicione uma migração Flyway em `backend/src/main/resources/db/migration/` (lembrando `ON DELETE RESTRICT` nas FKs e `*_aud` quando a entidade for auditada, conforme `V1__baseline.sql`). Entidades novas estendem `BaseEntity`, e toda tabela de histórico recebe os dois triggers de `forbid_update_delete()` descritos em [architecture.md](architecture.md).
4. Se mudar qualquer endpoint HTTP ou DTO de resposta, regenere o cliente TypeScript: exporte o OpenAPI com `cd backend && ./mvnw -B -ntp verify -Dtest=NoSuchTest -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=OpenApiExportIT`, depois rode `yarn api:generate` na raiz do repositório, e commite `packages/api-client/` junto.

### Como auditar uma entidade nova (F1-5)

1. Anote a entidade com `@Audited` (`org.hibernate.envers`) e use `@NotAudited` nos campos que não podem aparecer no histórico (segredos e hashes).
2. Na mesma migração da tabela, crie `<tabela>_aud` com `id`, `rev` (FK para `audit_revision (id)` com `ON DELETE RESTRICT`), `revtype` e as colunas auditadas (anuláveis), mais os dois triggers de `forbid_update_delete()`. Modelo: `sample_record_aud` em `backend/src/test/resources/db/testfixture/base/V9100__sample_record.sql`. `AuditHistoryPolicyIT` falha se faltar a tabela ou os triggers.
3. Em toda escrita feita pelo admin, chame `AdminAuditLog.record(action, entityType, entityId, before, after)` (API pública do `identity`) dentro da transação do `service/`, com o estado antes e depois em `Map` e sem segredos. Fora de transação a chamada falha (`Propagation.MANDATORY`), e sem admin autenticado ela lança `IllegalStateException`.
4. Exponha o histórico em `GET /api/admin/<recurso>/{id}/history`, com o `@RequireModule` do cadastro, usando `EntityHistoryReader.read(Entidade.class, id, snapshot)`; a mesma função `snapshot` pode montar o `before`/`after` do passo 3.
5. Regenere o contrato (passo 4 do guia acima) e mostre o histórico na tela do cadastro com `<EntityHistory id={id} load={...} />` (`admin/src/history/EntityHistory.tsx`), onde `load` busca `GET /api/admin/<recurso>/{id}/history` pelo `getApi()`. O tipo `EntityRevision` fica em `EntityHistory.tsx` até o primeiro endpoint de histórico entrar no contrato.
