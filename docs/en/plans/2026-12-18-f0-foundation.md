# F0 Foundation: plan

> 🌐 **English** (translation) · [Português (source)](../../pt-BR/plans/2026-12-18-f0-foundation.md) — if the two differ, the Portuguese version prevails.

> **How to use this plan:** it is a guide, not a script. It gives each card's goal, the firm rules and the acceptance criteria. Code structure, names, libraries within the stack, tests and the order of work are up to whoever implements the card, who explains their choices in the PR. Peer review is the quality gate.

**Goal:** get the monorepo ready to receive features. A clean clone, followed by `mise install`, `docker compose` and `./mvnw verify`, produces a verified modular backend, a typed OpenAPI contract consumed by admin and storefront, smoke E2E tests and a green CI.

**Architecture:** Spring Boot modular monolith (Approach A from §4), with package-based modules verified by Spring Modulith and architecture rules in ArchUnit. Persistence with Spring Data JPA, QueryDSL, Flyway and `ddl-auto=validate`. The frontends (Vite and Next.js) consume a TypeScript client generated from OpenAPI, in a Yarn workspace.

**Stack in use:** Java 25, Spring Boot 4.2.1, Spring Modulith 2.2.0, QueryDSL (OpenFeign fork), springdoc, PostgreSQL 18, Testcontainers 2, Node 26 + corepack, Yarn 4, Vite, React, Tailwind, Next.js, openapi-typescript, openapi-fetch, Vitest, Playwright. Exact versions are in the roadmap and in the code.

**Spec:** `docs/en/design/2026-12-18-open-commerce-design.md`. **Roadmap:** `docs/en/plans/2026-12-18-roadmap.md` (cards F0-1 to F0-12).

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

## Delivered cards
| Card | What it delivered | PR |
|---|---|---|
| **F0-1** Toolchain and monorepo | `mise`, Yarn workspaces, root scripts, README and CONTRIBUTING | #1, #7 |
| **F0-2** Backend and QueryDSL spike | Spring Boot with Flyway, QueryDSL compatible with Hibernate 7, and Failsafe | #1, #4 |
| **F0-3** Modules and boundaries | 15 modules verified by Modulith and ArchUnit rules, with negative tests | #9 |
| **F0-5** OpenAPI contract and `api-client` | Deterministic spec, `/api/store/meta` and a generated TypeScript client | #10 |
| **F0-6** Development compose | Postgres and Mailpit with default values and a `dev` profile | #11 |
| **F0-7** Admin skeleton | Vite + React + Tailwind consuming the generated client | #12 |
| **F0-8** Storefront skeleton | Next.js with SSR consuming the generated client | #13 |
| **F0-9** CI and Dependabot | Backend, frontend and contract jobs; Dependabot; supply chain protection | #8, #14, #15, #17 |
| **F0-10** E2E infrastructure | Playwright with backend, admin and storefront in compose, locally and in CI | #16 |

---

## F0-4 Shared foundation
**Goal:** have everything every module will need to store data with history and integrity in place before the first domain table.

**What must exist:**
- A common base for entities: an identifier that is neither sequential nor easy to guess, creation and update timestamps, and protection against concurrent updates. The details follow the data model from F0-12.
- A change history with the author of each change.
- History tables that the database does not allow to be updated or deleted.
- Events between modules that are not lost when a listener fails.
- Secrets stored encrypted in the database (e.g. integration tokens).
- API errors in a standard format, without leaking internal details.
- Structured logs in production and a health check.

**Acceptance criteria:**
- Two concurrent updates to the same record: the second one is rejected.
- Every committed change produces a history entry with its author.
- Updating or deleting a row in a history table fails in the database.
- An event whose listener failed is reprocessed until it completes.
- The secret stored in the database is not readable.
- An unexpected error returns a 500 without a stack trace or internal message.
- No FK in the schema uses `CASCADE` or `SET NULL` (automated test).

**Suggestions (optional):**
- Envers for entity history, with the `_aud` table created in the same migration as the entity.
- Spring Modulith's JDBC event publication registry, with scheduled resubmission of failed publications.
- Spring's `ProblemDetail` for errors (`application/problem+json`).
- AES-GCM with a random IV for secrets, with the key coming from configuration and required outside the `dev` profile.
- A database trigger that rejects `UPDATE` and `DELETE` on history tables.

**Tips (known pitfalls):**
- Envers only writes on commit: the test needs real commits, not a rolled-back transaction.
- `@ApplicationModuleListener` is asynchronous: the test needs to wait for the listener (e.g. Awaitility).
- In Modulith 2.2, the JDBC registry schema is v2 (`schemas/v2/schema-postgresql.sql` in `spring-modulith-events-jdbc`), not v1.

## F0-11 Architecture documentation
**Goal:** document the architecture so that newcomers understand how the code is organized, where new code goes and which rules the build enforces.

**What must exist:**
- An overview of the modules and the boundaries between them.
- The layers inside a module (§6), with examples of what is allowed and what is forbidden.
- The persistence and history rules that already exist in the code.
- Security (an outline, completed in later phases) and how secrets are handled (Infisical).

**Acceptance criteria:**
- Every rule the build enforces (architecture, module and database tests) appears in the documentation, together with the test that enforces it.
- Someone new to the project can tell which package and layer new code belongs in just by reading the documents.
- Every path cited in the documents exists.
- The documents exist in `docs/pt-BR/` (source) and in `docs/en/` (translation), with the same file name.

**Suggestions (optional):** split into `architecture.md`, `layers.md`, `security.md` and `secrets.md`. The code is the source of truth: document what exists, not what the plan anticipated.

## F0-12 Data modeling
**Goal:** design the system's data model from scratch, based on the features that will exist (roadmap and spec), before the first domain tables. The modeling is open: whoever does it decides the structure, names, types, statuses and relationships. Quality comes from peer review in the PR.

**What must exist:**
- A model that supports the Milestone 1 features without closing doors for Milestone 2.
- A representation that peers can review (a diagram, a document or both; free format), versioned in the repository.
- The reason behind every choice that is not obvious: why a table exists, what each status means, what is left out.

**Firm rules:** those in spec §7.2.1 (nothing with history is truly deleted; FKs without `CASCADE`; constraints in the database; every product has a main category), append-only history without event sourcing (§7.5), and individual (PF) and business (PJ) customers from the start.

**Points already discussed (a starting point, not an obligation):**
- a single stock per SKU, shared between the Store and Mercado Livre: a sale on any channel decreases the same balance. This puts decision 6 in §16 under review;
- no safety margin on the stock sent to Mercado Livre;
- stock is never negative; instead, a low-stock warning;
- concurrent sales handled with optimistic locking, idempotency and deduplication;
- open: whether an order with an unpaid Pix holds the unit or not.

**Acceptance criteria:**
- Every Milestone 1 feature in the roadmap has a place to store its data in the model.
- Every status or enum comes with the meaning of each value.
- The model follows the firm rules above.
- The PR is reviewed and approved by peers.
- Spec §7 (pt-BR and en) points to the model instead of the old sketch.
