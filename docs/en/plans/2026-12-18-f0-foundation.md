# F0 Foundation: plan

> 🌐 **English** (translation) · [Português (source)](../../pt-BR/plans/2026-12-18-f0-foundation.md) — if the two differ, the Portuguese version prevails.

> **How to use this plan:** it is a guide, not a script. It gives each card's goal, the firm rules and the acceptance criteria. Code structure, names, libraries within the stack, tests and the order of work are up to whoever implements the card, who explains their choices in the PR. Peer review is the quality gate.

**Goal:** get the monorepo ready to receive features. A clean clone, followed by `mise install`, `docker compose` and `./mvnw verify`, produces a verified modular backend, a typed OpenAPI contract consumed by admin and storefront, smoke E2E tests and a green CI.

**Architecture:** Spring Boot modular monolith (Approach A from §4), with package-based modules verified by Spring Modulith and architecture rules in ArchUnit. Persistence with Spring Data JPA, QueryDSL, Flyway and `ddl-auto=validate`. The frontends (Vite and Next.js) consume a TypeScript client generated from OpenAPI, in a Yarn workspace.

**Stack in use:** Java 25, Spring Boot 4.2.1, Spring Modulith 2.2.0, QueryDSL (OpenFeign fork), springdoc, PostgreSQL 18, Testcontainers 2, Node 26 + corepack, Yarn 4, Vite, React, Tailwind, Next.js, openapi-typescript, openapi-fetch, Vitest, Playwright. Exact versions are in the roadmap and in the code.

**Spec:** `docs/en/design/2026-12-18-open-commerce-design.md`. **Roadmap:** `docs/en/plans/2026-12-18-roadmap.md` (F0 cards).

## Firm rules
Maintainer decisions (spec §16) that apply to all of F0:
- **Native SQL and string JPQL are forbidden.** ArchUnit already enforces this. The only handwritten SQL lives in the Flyway migrations.
- `ddl-auto=validate` in all profiles: the schema comes only from migrations.
- **FKs never use `CASCADE` or `SET NULL`**, and constraints live in the database, not only in the application (§7.2.1).
- Append-only history, without event sourcing (§7.5).
- Code, database and API in English; Brazilian terms stay as they are.
- Development requires no external account.
- Commits and PRs in English, in the format described in `CONTRIBUTING.md`.

## Conventions already established in the code
The code is the source of truth; these conventions came from the cards already delivered and can evolve through PRs.
- Base package `io.github.jixkls.opencommerce`; test fixtures outside it, in `io.github.jixkls.testfixture.*`.
- The public part of each module lives in the `<module>.api` subpackage (`@NamedInterface("api")`); everything else is internal.
- API prefixes: `/api/store/**`, `/api/admin/**` and `/api/webhooks/**`.
- Every `*IT` runs in `./mvnw verify`, through Failsafe.

## Review focus
1. **`./mvnw verify` green without running the integration tests:** the log must list the `*IT` classes.
2. **Outdated TypeScript client:** the contract job fails when the API changes without regenerating the client.
3. **Module crossing a boundary or forbidden query:** the build breaks.
4. **Entity and migration out of sync:** the application does not start.
5. **Unexpected error leaking details:** the 500 response is generic.

---

## F0 cards
The acceptance criteria of each card are in the roadmap and in Linear; this is only a summary.

| Card | Status | PR |
|---|---|---|
| **F0-1** Reproducible development environment | delivered | #1, #7 |
| **F0-2** Initial backend | delivered | #1, #4 |
| **F0-3** Modules and boundaries | delivered; the module list may change with F0-12 | #9 |
| **F0-5** API contract for the frontends | delivered | #10 |
| **F0-6** Local development services | delivered | #11 |
| **F0-7** Admin skeleton | delivered | #12 |
| **F0-8** Storefront skeleton | delivered | #13 |
| **F0-9** Continuous integration and dependencies | delivered | #8, #14, #15, #17 |
| **F0-10** End-to-end tests | delivered | #16 |
| **F0-11** Architecture documentation | open | |
| **F0-12** Data modeling and database foundation | open | |

**F0-4** (Shared foundation) was canceled: the database part moved to F0-12; the standard error format, to F1-1; secret encryption, to F1-3; events between modules, to F4-1; logs and the health check were already in F9-1.

---

## F0-11 Architecture documentation
**Goal:** newcomers understand how the code is organized, where new code goes and which rules the build enforces.

**Scope:** modules and boundaries, layers inside a module, the persistence and history rules that already exist, security (outline) and secret handling, in pt-BR and en. The code is the source of truth: document what exists.

## F0-12 Data modeling and database foundation
**Goal:** have a data model designed from the features, reviewed by peers, and the database foundation every table will use, before the first domain tables.

**Scope:** the model (free format, versioned in the repository) and the common database foundation, implemented. It includes deciding whether stock is separate per channel or shared between the Store and Mercado Livre (§16, item 6, under review) and whether an order with an unpaid PIX holds the unit. Each feature's tables live in that feature's card.
