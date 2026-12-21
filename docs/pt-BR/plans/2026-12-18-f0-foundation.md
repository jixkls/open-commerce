# F0 Fundação: plano

> 🌐 **Português (fonte)** · [English](../../en/plans/2026-12-18-f0-foundation.md)

> **Como usar este plano:** ele é guia, não roteiro. Diz o objetivo de cada card, as regras firmes e os critérios de aceite. Estrutura de código, nomes, bibliotecas dentro da stack, testes e ordem de trabalho ficam com quem implementa, que explica as escolhas no PR. A revisão dos pares é o controle.

**Objetivo:** deixar o monorepo pronto para receber funcionalidades. Um clone limpo, seguido de `mise install`, `docker compose` e `./mvnw verify`, produz um backend modular verificado, um contrato OpenAPI tipado consumido por admin e storefront, E2E de fumaça e CI verde.

**Arquitetura:** monólito modular Spring Boot (Abordagem A da §4), com módulos por pacote verificados pelo Spring Modulith e regras de arquitetura no ArchUnit. Persistência com Spring Data JPA, QueryDSL, Flyway e `ddl-auto=validate`. Os fronts (Vite e Next.js) consomem um cliente TypeScript gerado do OpenAPI, num workspace Yarn.

**Stack em uso:** Java 25, Spring Boot 4.2.1, Spring Modulith 2.2.0, QueryDSL (fork OpenFeign), springdoc, PostgreSQL 18, Testcontainers 2, Node 26 + corepack, Yarn 4, Vite, React, Tailwind, Next.js, openapi-typescript, openapi-fetch, Vitest, Playwright. As versões exatas estão no roadmap e no código.

**Spec:** `docs/pt-BR/design/2026-12-18-open-commerce-design.md`. **Roadmap:** `docs/pt-BR/plans/2026-12-18-roadmap.md` (cards F0-1 a F0-12).

## Regras firmes
Decisões do mantenedor (spec §16) que valem para toda a F0:
- **Proibido SQL nativo e JPQL em string.** O ArchUnit já garante isso. O único SQL escrito à mão fica nas migrações Flyway.
- `ddl-auto=validate` em todos os perfis: o schema vem só das migrações.
- **FKs nunca usam `CASCADE` nem `SET NULL`**, e as restrições ficam no banco, não só na aplicação (§7.2.1).
- Histórico append-only, sem event sourcing (§7.5).
- Código, banco e API em inglês; termos brasileiros ficam como estão.
- O desenvolvimento não exige conta externa.
- Commits e PRs em inglês, no formato do `CONTRIBUTING.pt-BR.md`.

## Convenções já estabelecidas no código
O código é a fonte da verdade; estas convenções vieram dos cards já entregues e podem evoluir por PR.
- Pacote base `io.github.jixkls.opencommerce`; fixtures de teste fora dele, em `io.github.jixkls.testfixture.*`.
- A parte pública de cada módulo fica no subpacote `<modulo>.api` (`@NamedInterface("api")`); o resto é interno.
- Prefixos de API: `/api/store/**`, `/api/admin/**` e `/api/webhooks/**`.
- Todo `*IT` roda no `./mvnw verify`, pelo Failsafe.

## Pontos de revisão
1. **`./mvnw verify` verde sem rodar os testes de integração:** o log precisa listar os `*IT`.
2. **Cliente TypeScript desatualizado:** o job de contrato falha quando a API muda sem regenerar o cliente.
3. **Módulo atravessando fronteira ou consulta proibida:** o build quebra.
4. **Entidade e migração divergentes:** a aplicação não sobe.
5. **Erro inesperado vazando detalhes:** a resposta 500 é genérica.

---

## Cards entregues
| Card | O que entregou | PR |
|---|---|---|
| **F0-1** Toolchain e monorepo | `mise`, workspaces Yarn, scripts na raiz, README e CONTRIBUTING | #1, #7 |
| **F0-2** Backend e spike do QueryDSL | Spring Boot com Flyway, QueryDSL compatível com Hibernate 7 e Failsafe | #1, #4 |
| **F0-3** Módulos e fronteiras | 15 módulos verificados pelo Modulith e regras ArchUnit, com testes negativos | #9 |
| **F0-5** Contrato OpenAPI e `api-client` | Spec determinístico, `/api/store/meta` e cliente TypeScript gerado | #10 |
| **F0-6** Compose de desenvolvimento | Postgres e Mailpit com valores padrão e perfil `dev` | #11 |
| **F0-7** Esqueleto do admin | Vite + React + Tailwind consumindo o cliente gerado | #12 |
| **F0-8** Esqueleto do storefront | Next.js com SSR consumindo o cliente gerado | #13 |
| **F0-9** CI e Dependabot | Jobs de backend, fronts e contrato; Dependabot; proteção contra supply chain | #8, #14, #15, #17 |
| **F0-10** Infraestrutura de E2E | Playwright com backend, admin e storefront no compose, local e no CI | #16 |

---

## F0-4 Base compartilhada
**Objetivo:** deixar pronto o que todo módulo vai precisar para gravar dados com histórico e integridade, antes da primeira tabela de domínio.

**O que precisa existir:**
- Uma base comum para as entidades: identificador que não seja sequencial nem fácil de adivinhar, datas de criação e alteração, e proteção contra alteração simultânea. Os detalhes seguem o modelo de dados do F0-12.
- Histórico de alterações com o autor de cada mudança.
- Tabelas de histórico que o banco não deixa alterar nem apagar.
- Eventos entre módulos que não se perdem quando um listener falha.
- Segredos guardados cifrados no banco (ex.: tokens de integração).
- Erros da API num formato padrão, sem vazar detalhes internos.
- Logs estruturados em produção e um health check.

**Critérios de aceite:**
- Duas alterações simultâneas do mesmo registro: a segunda é recusada.
- Toda alteração commitada gera histórico com o autor.
- Alterar ou apagar uma linha de tabela de histórico falha no banco.
- Um evento cujo listener falhou é reprocessado até concluir.
- O segredo gravado no banco não é legível.
- Um erro inesperado devolve 500 sem stack trace nem mensagem interna.
- Nenhuma FK do schema usa `CASCADE` ou `SET NULL` (teste automatizado).

**Sugestões (não obrigatórias):**
- Envers para o histórico das entidades, com a tabela `_aud` criada na mesma migração da entidade.
- Registro de eventos JDBC do Spring Modulith, com reprocessamento agendado das publicações que falharam.
- `ProblemDetail` do Spring para os erros (`application/problem+json`).
- AES-GCM com IV aleatório para os segredos, com a chave vinda da configuração e obrigatória fora do perfil `dev`.
- Um trigger no banco que recusa `UPDATE` e `DELETE` nas tabelas de histórico.

**Dicas (armadilhas já conhecidas):**
- O Envers só grava no commit: o teste precisa de commits reais, não de transação revertida.
- `@ApplicationModuleListener` é assíncrono: o teste precisa esperar o listener (ex.: Awaitility).
- No Modulith 2.2, o schema do registro JDBC é o v2 (`schemas/v2/schema-postgresql.sql` do `spring-modulith-events-jdbc`), não o v1.

## F0-11 Documentação de arquitetura
**Objetivo:** documentar a arquitetura para que quem chega ao projeto entenda como o código está organizado, onde colocar código novo e quais regras o build garante.

**O que precisa existir:**
- Visão geral dos módulos e das fronteiras entre eles.
- As camadas dentro de um módulo (§6), com exemplos do que é permitido e do que é proibido.
- As regras de persistência e histórico que já existirem no código.
- Segurança (esboço, completado nas fases seguintes) e como os segredos são tratados (Infisical).

**Critérios de aceite:**
- Cada regra que o build garante (testes de arquitetura, de módulos e de banco) aparece na documentação, com o teste que a garante.
- Alguém novo no projeto consegue dizer em que pacote e camada vai um código novo só lendo os documentos.
- Todos os caminhos citados nos documentos existem.
- Os documentos existem em `docs/pt-BR/` (fonte) e em `docs/en/` (tradução), com o mesmo nome de arquivo.

**Sugestões (não obrigatórias):** dividir em `architecture.md`, `layers.md`, `security.md` e `secrets.md`. O código é a fonte da verdade: documentar o que existe, não o que o plano previa.

## F0-12 Modelagem de dados
**Objetivo:** desenhar do zero o modelo de dados do sistema, a partir das funcionalidades que vão existir (roadmap e spec), antes das primeiras tabelas de domínio. A modelagem é livre: quem faz decide estrutura, nomes, tipos, status e relações. A qualidade vem da revisão dos pares no PR.

**O que precisa existir:**
- Um modelo que atenda as funcionalidades do Marco 1 sem fechar portas para o Marco 2.
- Uma representação que os pares consigam revisar (diagrama, documento ou os dois; formato livre), versionada no repositório.
- O porquê de cada escolha que não seja óbvia: por que uma tabela existe, o que cada status significa, o que fica de fora.

**Regras firmes:** as da spec §7.2.1 (nada com histórico é apagado; FKs sem `CASCADE`; restrições no banco; todo produto tem categoria principal), histórico append-only sem event sourcing (§7.5) e clientes PF e PJ desde o início.

**Pontos já conversados (ponto de partida, não obrigação):**
- estoque único por SKU, compartilhado entre Loja e Mercado Livre: uma venda em qualquer canal baixa o mesmo saldo. Isso coloca em revisão a decisão 6 da §16;
- sem margem de segurança no estoque enviado ao Mercado Livre;
- estoque nunca negativo; no lugar, aviso de estoque baixo;
- vendas simultâneas tratadas com lock otimista, idempotência e deduplicação;
- em aberto: um pedido com Pix ainda não pago segura a unidade ou não.

**Critérios de aceite:**
- Cada funcionalidade do Marco 1 no roadmap tem onde guardar seus dados no modelo.
- Todo status ou enum vem com o significado de cada valor.
- O modelo respeita as regras firmes acima.
- O PR é revisado e aprovado pelos pares.
- A §7 da spec (pt-BR e en) aponta para o modelo no lugar do esboço antigo.
