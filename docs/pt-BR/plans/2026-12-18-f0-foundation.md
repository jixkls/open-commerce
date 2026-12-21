# F0 Fundação: plano

> 🌐 **Português (fonte)** · [English](../../en/plans/2026-12-18-f0-foundation.md)

> **Como usar este plano:** ele é guia, não roteiro. Diz o objetivo de cada card, as regras firmes e os critérios de aceite. Estrutura de código, nomes, bibliotecas dentro da stack, testes e ordem de trabalho ficam com quem implementa, que explica as escolhas no PR. A revisão dos pares é o controle.

**Objetivo:** deixar o monorepo pronto para receber funcionalidades. Um clone limpo, seguido de `mise install`, `docker compose` e `./mvnw verify`, produz um backend modular verificado, um contrato OpenAPI tipado consumido por admin e storefront, E2E de fumaça e CI verde.

**Arquitetura:** monólito modular Spring Boot (Abordagem A da §4), com módulos por pacote verificados pelo Spring Modulith e regras de arquitetura no ArchUnit. Persistência com Spring Data JPA, QueryDSL, Flyway e `ddl-auto=validate`. Os fronts (Vite e Next.js) consomem um cliente TypeScript gerado do OpenAPI, num workspace Yarn.

**Stack em uso:** Java 25, Spring Boot 4.2.1, Spring Modulith 2.2.0, QueryDSL (fork OpenFeign), springdoc, PostgreSQL 18, Testcontainers 2, Node 26 + corepack, Yarn 4, Vite, React, Tailwind, Next.js, openapi-typescript, openapi-fetch, Vitest, Playwright. As versões exatas estão no roadmap e no código.

**Spec:** `docs/pt-BR/design/2026-12-18-open-commerce-design.md`. **Roadmap:** `docs/pt-BR/plans/2026-12-18-roadmap.md` (cards da F0).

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

## Cards da F0
Os critérios de aceite de cada card estão no roadmap e no Linear; aqui fica só o resumo.

| Card | Situação | PR |
|---|---|---|
| **F0-1** Ambiente de desenvolvimento reproduzível | entregue | #1, #7 |
| **F0-2** Backend inicial | entregue | #1, #4 |
| **F0-3** Módulos e fronteiras | entregue; a lista de módulos pode mudar com o F0-12 | #9 |
| **F0-5** Contrato da API para os fronts | entregue | #10 |
| **F0-6** Serviços locais de desenvolvimento | entregue | #11 |
| **F0-7** Esqueleto do admin | entregue | #12 |
| **F0-8** Esqueleto do storefront | entregue | #13 |
| **F0-9** Integração contínua e dependências | entregue | #8, #14, #15, #17 |
| **F0-10** Testes de ponta a ponta | entregue | #16 |
| **F0-11** Documentação de arquitetura | aberto | |
| **F0-12** Modelagem e base de dados | aberto | |

O **F0-4** (Base compartilhada) foi cancelado: a parte de banco foi para o F0-12; o formato padrão de erros, para o F1-1; a cifra de segredos, para o F1-3; os eventos entre módulos, para o F4-1; logs e health check já estavam no F9-1.

---

## F0-11 Documentação de arquitetura
**Objetivo:** quem chega ao projeto entende como o código está organizado, onde colocar código novo e quais regras o build garante.

**Escopo:** módulos e fronteiras, camadas dentro de um módulo, regras de persistência e histórico que já existirem, segurança (esboço) e tratamento de segredos, em pt-BR e en. O código é a fonte da verdade: documenta o que existe.

## F0-12 Modelagem e base de dados
**Objetivo:** ter um modelo de dados pensado a partir das funcionalidades, revisado pelos pares, e a base de banco que todas as tabelas vão usar, antes das primeiras tabelas de domínio.

**Escopo:** o modelo (formato livre, versionado no repositório) e a base comum do banco, já implementada. Inclui decidir se o estoque é separado por canal ou compartilhado entre Loja e Mercado Livre (§16, item 6, em revisão) e se um pedido com Pix ainda não pago segura a unidade. As tabelas de cada funcionalidade ficam nos cards delas.
