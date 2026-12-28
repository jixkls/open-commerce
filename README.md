# open-commerce

🌐 **English** · [Português](README.pt-BR.md)

An open-source e-commerce foundation for Brazilian stores: **one store per deployment**. Clone it, run it locally with Docker, and adapt it to start selling without writing all the boilerplate of an online store from scratch.

> [!NOTE]
> **Status: early development (phase F0, Foundation).** The backend skeleton builds, runs with Docker Compose and is tested in CI. The features below are not implemented yet. They describe what is being built.

## What it will include

- **Admin panel:** one place to manage the store and its external sales channels, with a separate "world" per channel (own store first, Mercado Livre later). It covers products, categories, prices, stock, orders, shipping and tracking, coupons, banners, blog, 301 redirects, and the log of sent e-mails.
- **Reference storefront:** server-side rendered for SEO, with catalog, cart, checkout, payment, order tracking and customer account. Stores can build their own front from it on the same API.
- **Passwordless checkout:** account creation is optional. Customers sign in with a one-time code sent by e-mail.
- **Integrations, each behind an interface:**
  - Mercado Pago (PIX and card) for payments;
  - Melhor Envio for shipping;
  - NF-e via Sefaz for invoicing;
  - Mercado Livre as a sales channel;
  - Resend for e-mail.

  Each one also has a fake implementation, so development needs no external accounts.
- **Security and data integrity from day one:**
  - session cookies with CSRF protection;
  - mandatory 2FA for the admin;
  - soft deletes and restrictive foreign keys;
  - append-only history and audit trail;
  - LGPD export and anonymization.

## Stack

| Layer | Technology |
|---|---|
| Backend | Java 25, Spring Boot 4, Spring Modulith (modular monolith), Spring Data JPA + QueryDSL, Flyway, PostgreSQL 18 |
| API | REST with an OpenAPI contract and a generated TypeScript client (`openapi-typescript` + `openapi-fetch`) |
| Admin | Vite, React, TypeScript, Tailwind |
| Storefront | Next.js (App Router, SSR), TypeScript, Tailwind |
| Tooling | Maven Wrapper, Yarn 4 workspaces, `mise`, Docker Compose, Testcontainers, Playwright |
| Production | Single VPS with Docker Compose, Nginx and Cloudflare (WAF, R2 storage) |

Native SQL and string JPQL are not allowed. Queries use derived methods or QueryDSL, and the build enforces this rule.

## Repository layout (planned)

```
backend/              Spring Boot modular monolith
admin/                Admin panel (Vite + React)
storefront/           Reference storefront (Next.js)
packages/api-client/  TypeScript client generated from the OpenAPI spec
e2e/                  Playwright end-to-end tests
infra/                Production deployment (compose.prod.yml, Nginx)
docker-compose.yml    Development environment (Postgres, Mailpit, backend)
docs/en/, docs/pt-BR/ Design, plans and architecture docs (same files in both languages)
```

## Running locally

Prerequisites: [mise](https://mise.jdx.dev) and Docker.

```bash
mise install && corepack enable && yarn install
docker compose up -d postgres mailpit
cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

- Health: <http://localhost:8080/actuator/health>
- Mailpit (e-mails sent by the app): <http://localhost:8025>
- `./mvnw verify` needs Docker running, because the tests use Testcontainers.
- Every setting has a default, so no `.env` is needed. To change ports, see [`.env.example`](.env.example).
- The `dev` profile holds the local defaults. Without it, the backend requires the `POSTGRES_*` variables and fails at startup if they are missing.
- Development admin login: `admin@example.com` / `dev-admin-password`, created only in the `dev` profile. The first sign-in prompts configuring an authenticator app (mandatory 2FA). In production, set `OPENCOMMERCE_ADMIN_BOOTSTRAP_EMAIL`, `OPENCOMMERCE_ADMIN_BOOTSTRAP_NAME`, and `OPENCOMMERCE_ADMIN_BOOTSTRAP_PASSWORD` (password of at least 12 characters); the initial admin is created only if none exists yet.

### Everything as containers

```bash
docker compose --profile apps up -d --build   # backend, admin and storefront, plus postgres and mailpit
```

- Storefront: <http://localhost:3000> (`STOREFRONT_PORT`)
- Admin: <http://localhost:8081> (`ADMIN_PORT`); it proxies `/api` to the backend
- Backend: <http://localhost:8080/actuator/health>

### End-to-end tests

With the stack above running:

```bash
yarn workspace e2e exec playwright install chromium   # once
yarn workspace e2e test
```

Use `STOREFRONT_URL` and `ADMIN_URL` if you changed the ports. The smoke test signs in to the admin as the development admin (`ADMIN_EMAIL` and `ADMIN_PASSWORD` override the login). The same smoke test runs in CI (job `E2E · smoke`).

## Documentation

Every document exists in English (`docs/en/`) and Brazilian Portuguese (`docs/pt-BR/`), with the same file names. The Portuguese version is the source; if the two differ, it prevails.

- [Design document](docs/en/design/2026-12-18-open-commerce-design.md): goals, architecture, domain, integrations, security and decisions.
- [Roadmap](docs/en/plans/2026-12-18-roadmap.md): phases and cards with acceptance criteria.
- [Phase F0 plan](docs/en/plans/2026-12-18-f0-foundation.md): goals, firm rules and criteria for the foundation cards (a guide, not a script).
- [Architecture](docs/en/architecture.md): modules, dependencies between them and how the backend is organized today.
- [Layers](docs/en/layers.md): where each kind of class goes inside a module and what the build allows or forbids.
- [Security](docs/en/security.md): security controls that already exist and the outline planned for upcoming phases.

## Roadmap at a glance

- **Milestone 1 (MVP):** foundation, admin identity, catalog, customers and checkout, payments, shipping with manual tracking, content (banners, blog, redirects), and production hardening with a security audit.
- **Milestone 2:** automatic shipping labels, returns, CSV import, product reviews, NF-e issuing, and the Mercado Livre channel.
- **Later:** dedicated cache, more sales channels (Shopee, TikTok Shop), wholesale rules, boleto.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) for the setup, the branch and pull request flow, commit conventions and issue templates. In short:

- **Code:** code and identifiers are in English; the UI is in Brazilian Portuguese.
- **Commits:** `<feature|fix|hotfix|mergeback>(whatChanged): Title` plus a one-line body, in English, with production code and tests in separate commits.
- **Branches:** `feature/*` and `fix/*` → `develop` → `release/<date>` → `main`; `hotfix/*` → `main`, then `mergeback/*` → `develop`.
- **Pull requests:** at least one approving review and a green CI.

## License

[Apache License 2.0](LICENSE)
