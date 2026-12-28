# open-commerce: design document

> 🌐 **English** (translation) · [Português (source)](../../pt-BR/design/2026-12-18-open-commerce-design.md) — if the two differ, the Portuguese version prevails.

- **Date:** 2026-12-18
- **Status:** approved
- **Repository:** `github.com/jixkls/open-commerce` (Apache 2.0)

In this document, **[decision]** marks something the project maintainer decided. **[proposal]** marks a choice made by the planner, accepted by the maintainer but still open to correction. **[left to the builder]** marks what is left for the implementer to resolve.

**How to use this document:** it is a foundation, not a script. What is firm is whatever is marked **[decision]** and whatever §16 records as a maintainer decision. Everything else (**[proposal]**, sketches, and class names, libraries and mechanisms cited as examples) is a suggestion: whoever implements a card may take another path and explain the choice in the PR, where peers review it.

---

## 1. Intent and motivation

open-commerce is an **open-source e-commerce base**: one store per deploy, which a developer clones, runs locally with Docker and adapts to start selling. The idea is to spare other developers from writing all the boilerplate of a store from scratch.

The project comes from the needs of a real merchant who sells at the same time on their own website and on Mercado Livre (a Latin American marketplace). This merchant suffers from duplicated, scattered management: they register products, coupons, banners and blog posts in one panel, and operate listings, stock and orders in another. That is why **the open-commerce admin panel is the single point of management** for the store's own website and for the external sales channels.

**[decision]** Stores use **the same core**, without forking. Everything specific to a store lives in configuration, in extensions (implementations of the integration interfaces) and in the front end, never in changes to the core.

## 2. Goals, non-goals and anti-goals

### Goals
1. A Spring Boot backend that starts with a single `docker compose up` on any machine, without needing an account on any paid service to develop.
2. A single admin panel with **"worlds" per sales channel**, starting with Store and Mercado Livre.
3. A reference storefront with SEO (server-side rendering), covering catalog, cart, checkout, payment, tracking, customer account and reviews. Stores can build their own front end from it, consuming the same API.
4. Main integrations: Mercado Pago (payments), Mercado Livre, Melhor Envio (shipping) and in-house NF-e (Brazilian electronic invoice) via Sefaz (state tax authority).
5. Code organized into modules, with the responsibility of each layer documented, so it can serve as a base for other developers.
6. Security treated as a first-class requirement, not as a final step.
7. Allow a store to migrate from another platform without losing SEO, through 301 redirects.

### Non-goals (out of scope now, planned for later)
- Dedicated cache (Redis/Valkey). Comes later; see §14.
- Shopee and TikTok Shop channels. The channel architecture accounts for these channels, but they will not be implemented now.
- A route or feed dedicated to AI agents, crawlers and scrapers (product feed, `llms.txt`, MCP). In this phase, the storefront only delivers structured data and a sitemap; see §8.4.
- Wholesale rules (price list per customer, minimum quantity, boleto (Brazilian bank payment slip) with deferred payment). Business (PJ) customer registration already exists, but these rules do not.
- Customized or made-to-order products.
- Data import from other platforms. Bulk import via spreadsheet (standardized CSV) is planned for after the MVP (§14.2).
- Multi-tenant (several stores in the same deploy).
- Boleto (comes after the MVP).

### Anti-goals (what would make the project a failure, even if it works)
- Requiring cloud accounts (R2, Mercado Pago etc.) just to run locally.
- Having native SQL or JPQL written in strings that break silently when a table or column is renamed.
- Keeping management scattered, forcing the merchant to log into the marketplace panel for day-to-day operations. Having a separate catalog in each world is **not** a failure: it is a deliberate choice (§7.1).
- Making the store lose its Google ranking when migrating platforms.
- Trusting prices, totals or discounts calculated by the client.
- Leaving secrets (A1 certificate, tokens) in the repository or in plain text in the database.

## 3. Constraints

| Item | Value |
|---|---|
| Language / runtime | Java 25 (Temurin, via `mise`; version pinned in `mise.toml` in the repository) |
| Framework | Spring Boot 4.x, with Spring Modulith 2.x |
| Build | Maven (with Maven Wrapper `mvnw`) |
| Database | PostgreSQL |
| Data access | Spring Data JPA (Hibernate 7) + QueryDSL through the `io.github.openfeign.querydsl` fork (packages remain `com.querydsl.*`). Spring Boot still manages the old QueryDSL, so the fork version is pinned in `pom.xml`. |
| Migrations | Flyway, with Hibernate in `ddl-auto=validate` |
| Admin front end | Vite + React + Tailwind |
| Storefront | Next.js (SSR) |
| JS packages | Yarn (via corepack), with workspaces |
| Front↔back contract | OpenAPI generated by the backend and a TypeScript client generated from it |
| File storage | Cloudflare R2 (S3 API) in production; local disk in development. **[decision]** No Cloudinary. |
| Reference hosting | VPS with Docker Compose, Nginx as reverse proxy and Cloudflare in front (proxied DNS and free WAF) |
| Development secrets | Infisical |
| Project management | Linear, via MCP |
| Language | **[decision]** Code, database and API in English, keeping the Brazilian terms (`cpf`, `cnpj`, `nfe`). Screens in pt-BR, already prepared for translation. |
| License | Apache 2.0. Dependencies must have a compatible license (java-nfe is MIT). |

### Data access rules **[decision]**
1. **Native SQL is forbidden and JPQL in strings is forbidden** (`@Query`). The reason: text does not follow renames of tables, columns or attributes.
2. Simple queries use Spring Data **derived methods** (`findBySlug`), validated when the application starts.
3. All other queries, including dynamic filters and conditional updates, use **QueryDSL** (`JPAQueryFactory` and generated `Q*` classes), validated at compile time.
4. Hand-written SQL only appears in **Flyway migrations**, and is used to define the schema, not to query.
5. With `ddl-auto=validate`, the application does not start if entities and schema diverge.

**Plan B:** if the QueryDSL fork spike fails with Hibernate 7 (F0), dynamic queries move to the Criteria API with the metamodel generated by Hibernate. The entities do not change.

## 4. Approaches considered

| | Approach | Pros | Cons |
|---|---|---|---|
| **A** | **Modular monolith**: one Spring Boot application (one `.jar`, one container), split into modules by subject. Boundaries are verified by a test with Spring Modulith. | Simple to run and operate on a VPS; changes across modules happen in a single commit; refactoring is cheap. | Boundaries depend on a test, not on the compiler. |
| B | Maven multi-module: each subject becomes a Maven module. | The compiler enforces the boundaries. | More `pom.xml` files, slower build and more expensive cross-cutting changes. The advantage of turning modules off is also delivered by option A through configuration. |
| C | Microservices | Independent scaling. | Several services and databases to operate on a single VPS, which goes against "easy to run". Discarded. |

**[decision] Approach A**, together with four decisions:
1. **Monorepo** with backend, admin, storefront, API client, infra and docs.
2. **Background tasks without a broker:** Spring Modulith events persisted in Postgres (Event Publication Registry, JPA or JDBC starter), with reprocessing of failures.
3. **Integrations behind interfaces** (`PaymentGateway`, `ShippingProvider`, `FiscalIssuer`, `SalesChannel`), each turned on or off by configuration.
4. **Code in English**, as per §3.

## 5. Repository structure

```
open-commerce/
├── mise.toml                     # Java 25, Node (pinned versions)
├── docker-compose.yml            # development: Postgres, Mailpit, backend (and the front ends in a profile)
├── backend/                      # Spring Boot 4 · Java 25 · Maven
│   ├── mvnw, pom.xml
│   └── src/main/java/<base>/opencommerce/
│       ├── catalog/              # product, variant, category, images, stock (Store world)
│       ├── customer/             # individual/business customer, addresses, account
│       ├── cart/                 # cart
│       ├── order/                # checkout, order, state machine, stock reservation, returns
│       ├── payment/              # PaymentGateway + Mercado Pago implementation
│       ├── shipping/             # ShippingProvider + Melhor Envio implementation, tracking
│       ├── fiscal/               # FiscalIssuer + java-nfe implementation (Sefaz)
│       ├── marketing/            # coupons, banners
│       ├── content/              # blog, 301 redirects
│       ├── review/               # product reviews and moderation
│       ├── notification/         # transactional e-mails + log of sent ones
│       ├── storage/              # file storage (local / S3-R2)
│       ├── channel/              # SalesChannel (common contract for external channels)
│       │   └── mercadolivre/     # Mercado Livre world
│       ├── identity/             # admin users, customers (authentication), roles, 2FA, audit
│       └── shared/               # base classes, errors, security, cross-cutting utilities
├── admin/                        # Vite + React + Tailwind
├── storefront/                   # Next.js (reference storefront)
├── packages/
│   └── api-client/               # TypeScript client generated from OpenAPI (used by admin and storefront)
├── infra/
│   ├── compose.prod.yml          # Nginx, backend, storefront, admin (static), Postgres, backup
│   └── nginx/
└── docs/                         # each document exists in both languages, with the same name
    ├── pt-BR/                    # source
    │   ├── architecture.md       # overview and module map
    │   ├── layers.md             # responsibility of each layer (see §6)
    │   ├── security.md
    │   ├── deploy.md             # VPS + Cloudflare + DNS + backups + go-live checklist
    │   ├── design/               # design documents (this file)
    │   └── plans/                # roadmap and implementation plans
    └── en/                       # English translation, same structure
```

The base package name is **[left to the builder]**, for example `org.opencommerce`.

## 6. Layers within each module

Every module follows the same structure. The document `docs/<lang>/layers.md` is a **mandatory deliverable** of the foundation phase, because the maintainer asked for the responsibility of each layer to be well documented.

| Layer | May | May not |
|---|---|---|
| `controller/` | Receive HTTP, validate the input DTO (Bean Validation), call the service and return the response DTO. | Contain business rules, access repositories, expose entities. |
| `dto/` | Input and output records of the API and of the module's public API. | Contain logic. |
| `mapper/` | Convert entity ↔ DTO. **[proposal]** MapStruct. | Access the database or contain business rules. |
| `service/` | Hold the business rules and transactions (`@Transactional` only here), orchestrate repositories, call the public API of other modules and publish events. | Know about HTTP (request/response). |
| `repository/` | Spring Data interfaces; QueryDSL queries in `XRepositoryCustom` + `XRepositoryImpl`. | Contain business rules, native SQL or JPQL in strings. |
| `entity/` | JPA mapping and simple invariants of the entity itself. All inherit from a base entity with id, `createdAt`, `updatedAt` and `version`. | Depend on services. |
| `helper/` | Pure, stateless functions of the module, such as calculations and formatting. | Perform I/O or access the database or HTTP. |
| `integration/` | HTTP clients for external APIs (Mercado Pago, ML, Melhor Envio) and adapters for the interfaces (`PaymentGateway` etc.). | Contain domain business rules. |
| `event/` | Domain events published or consumed by the module. | — |
| `config/` | Module configuration and properties (`@ConfigurationProperties`). | — |

**Module boundaries:** each module exposes only its public services, DTOs and events (Spring Modulith *named interfaces*). Entities and repositories are internal. An `ApplicationModules.of(...).verify()` test runs in the build and fails if someone crosses a boundary.

## 7. Domain

> **Data modeling:** it is done from scratch in card **F0-12**, based on the features. The entities, fields and statuses mentioned in this section are an old sketch and do not define tables; they serve as a list of what the domain needs to cover.

### 7.1 Worlds (channels) in the admin **[decision]**
The admin has a **world selector**: Store or Mercado Livre, with Shopee and TikTok in the future. Switching worlds switches the entire content of the panel. **Each world has its own products, stock and orders, with no link to the others.** **Under review:** a single stock per SKU, shared between the Store and Mercado Livre, is being evaluated in the data modeling (F0-12). The reasons:
- stores often keep dedicated stock per channel;
- marketplaces block editing of listings that already have sales;
- some products cannot be displayed on certain marketplaces due to platform policy.

A **master catalog** was considered and discarded: a single catalog, with one listing per channel inheriting photos, description and tax data. With independent catalogs, the merchant edits each world separately. Repeated typing is reduced by the "copy to ML" action (§7.4). The builder must **not** create any product link or synchronization between worlds.

| World | Source of truth | Screens |
|---|---|---|
| **Store** | Our database | Products, categories, stock, orders, customers, coupons, banners, blog, redirects, reviews, sent e-mails, invoices, shipments |
| **Mercado Livre** | Mercado Livre | Listings, listing stock, orders and status, shipments (Mercado Envios labels), questions, invoices (ML Invoicer) |

### 7.2 Store world: main entities (draft)
An old sketch with no specification value: the F0-12 data model replaces this list.

- **Category:** hierarchical (parent/child), with slug and SEO fields.
- **Product:** slug, name, description (sanitized rich text), status (`DRAFT`, `ACTIVE`, `ARCHIVED`), main category and extra categories, ordered images, options (e.g. Size, Color), SEO fields and **tax data** (NCM, origin, default CFOP, CST/CSOSN and the IBS/CBS codes, such as `cClassTrib`). The tax values come from the store's accountant; the system stores them and validates their format. They are optional until the fiscal module arrives (§8.3).
- **ProductVariant (SKU):** option values, SKU, optional GTIN, price, optional "was" price, **stock**, weight and dimensions (used for shipping).
- **StockMovement:** history of every stock change (sale, reservation, release, return, loss, manual adjustment with author).
- **Customer:** type `PF` (individual, CPF (individual taxpayer ID)) or `PJ` (business, CNPJ (company taxpayer ID), legal name, IE (state registration) or exempt) **[decision]**, plus name, e-mail, phone and consents (LGPD (Brazilian data protection law)).
- **Address:** customer addresses, with validated CEP (postal code).
- **Cart / CartItem:** cart kept on the server, tied to the account or to an anonymous token in a cookie.
- **Passwordless checkout [proposal]:** requiring an account kills sales (18% of shoppers in the Baymard Institute survey abandon because of it). So, at checkout, the customer provides only what the purchase already requires: e-mail, CPF/CNPJ, phone and address. The system creates or reuses a `Customer` **without a password**, identified by e-mail and CPF/CNPJ.
  - **Order tracking:** via a link with a signed token sent by e-mail.
  - **Passwordless login:** the customer never has a password. To enter "my orders", they provide their e-mail and receive a 6-digit code (valid for 10 min, single use, at most 5 attempts, with sending limits per e-mail and per IP). Logging in for the first time confirms the e-mail and gives access to all of that customer's orders. Without passwords, there is no password registration, no password recovery and no password leak. The admin keeps password and 2FA (§10).
  - **Per-customer coupon limit:** enforced by CPF/CNPJ, which is harder to bypass than e-mail.
  - **Ownership check:** accepts the logged-in customer's session or the link token.
- **Order / OrderItem:** order number and **snapshots** of the customer, address and items (name, SKU and price at the time of purchase), plus totals (subtotal, discount, shipping, total) and status history.
- **Payment:** stores the provider id, the method and the status, with history.
- **Shipment:** stores the chosen service, the quote, the label, the tracking code and the tracking events.
- **FiscalDocument (NF-e):** number, series, access key, status, XML and DANFE (printed invoice representation) (in private storage) and events (cancellation, CC-e (correction letter)).
- **Coupon:** percentage, fixed amount or free shipping; validity; usage limit (total and per customer); minimum amount.
- **Banner:** image, link, position and display period.
- **BlogPost:** title, slug, content, cover, SEO and publication date.
- **Redirect:** old path → new path (301), with hit counter.
- **Review:** rating, text, customer, product, originating order item and moderation status. Only those who bought and received the product can review it.
- **EmailLog:** recipient, subject, template, status, provider id, error and date.
- **AdminUser / AuditLog:** administrative user, role and 2FA; audit of who did what, when, and the before and after.

Monetary values use `BigDecimal` with `numeric(12,2)` in BRL. Dates are `timestamptz` in UTC, displayed in `America/Sao_Paulo`.

### 7.2.1 Data integrity **[decision]**
E-commerce platforms tend to accumulate inconsistent data, such as products without a category. Here, the rule is that **no past operation is ever lost** and that **the database prevents inconsistent data**, without relying only on the UI.
- **Nothing with history is truly deleted.** Products, variants, categories, customers, coupons, banners and posts are **deactivated** (soft delete, with status or `deleted_at`), never removed. Orders, payments, shipments, invoices and stock movements are never deleted or deactivated.
- **No `ON DELETE CASCADE` on business data.** FKs use `RESTRICT`. If something tries to delete a referenced record, the database refuses.
- **Constraints in the database, not only in the application:**
  - `NOT NULL` on everything that is required;
  - `UNIQUE` on slug, SKU, CPF/CNPJ and order number;
  - `CHECK` for price ≥ 0 and stock ≥ 0;
  - FKs on all relationships.
- **Every product has a category:** a **required main category** (`main_category_id NOT NULL`), plus optional extra categories. This way the database guarantees there is no product without a category.
- **Validated activation:** a product only moves from `DRAFT` to `ACTIVE` with at least one active variant with a price, at least one image, and weight and dimensions filled in.
- **A category with active products cannot be deactivated** without first moving the products.
- **Orders keep snapshots** (§7.2). Editing or deactivating a product later does not change past orders.
- **Deactivated items disappear from the storefront, but remain visible in the admin and in past orders.**
- **LGPD deletion:** the customer's personal data is **anonymized**, and the record and the orders continue to exist.
- Integration tests cover these constraints (e.g. trying to delete a product with an order must fail in the database).

### 7.3 Order: lifecycle (Store world)
```
PENDING_PAYMENT ──payment approved──▶ PAID ──NF-e authorized──▶ INVOICED ──label purchased──▶ READY_TO_SHIP
       │                                  │                                                         │
       ├─ expired/declined ─▶ CANCELED     └─ refund ─▶ REFUNDED                     posted ─▶ SHIPPED ─▶ DELIVERED
```
- While the fiscal module does not exist, or if it is turned off, the order goes straight from `PAID` to the shipping step.
- **[proposal, under review in F0-12]** When the order is created, stock is **reserved**. If the payment expires or is declined, the reservation is released. The reservation period is configurable and always longer than the PIX (Brazilian instant payment) period, so the customer cannot pay for an order that has already been canceled; before canceling, the system confirms with the gateway that there is no approved payment.
- Every transition creates a history record (§7.5) and an event. The events trigger e-mails, NF-e issuance etc.
- The exact names and transitions are **[left to the builder]**, as long as they respect this flow.
- **Returns and exchanges [decision]:** the request is made **outside the system**, through the store's support channel (e-mail, WhatsApp etc.). The customer receives the instructions and sends the product back. The storefront does **not** have a return form. In the admin, a return has steps:
  1. **Return requested:** the admin records it on the order, after the contact with support.
  2. **In transit:** the admin attaches the return's **proof of shipment**.
  3. **Received:** the admin confirms that the product arrived. **[proposal]** For each item, they mark "back to stock" or "damaged". Only items going back to stock create an inbound movement; a damaged item creates a loss movement.
  - **[decision]** The **refund** at the payment provider (full or partial) is only enabled after step 2 (proof attached) or step 3 (product received).
  - The return NF-e comes together with the fiscal module. An exchange is recorded as a return plus a new order.

### 7.4 Mercado Livre world
- **Connection:** OAuth of the ML application. The refresh token is stored encrypted in the database (§10).
- **Data refreshed when the screen opens [decision]:** when entering a screen in the ML world, the backend fetches the data from ML, with a short in-memory cache to avoid hitting the rate limit.
- **Notifications (webhooks) [accepted proposal]:** ML notifies immediately about orders, listings, questions and shipments. Each notification is validated by fetching the resource from ML's own API with our token, because the notification content is not trustworthy.
- **Local copy of orders [accepted proposal]:** ML orders are stored locally, for history and reports without depending on the API.
- **Actions:** create and edit listings (respecting what ML blocks once there are sales), update price, stock and status, pause, print Mercado Envios labels, answer questions and issue NF-e through the **ML Invoicer via API** (free, using the A1 certificate the seller configured in ML).
- **"Copy to ML" [accepted proposal]:** from a Store product, creates a listing **draft** on ML reusing photos and description. After that, the two are independent, with no link.
- This world implements the `SalesChannel` interface. Shopee and TikTok come in the future as new implementations.

### 7.5 History and events **[decision]**
No history record may disappear. When an order's status changes, the previous one stays recorded, as in the large sales platforms.
- **Append-only timeline:** order, payment, shipment, return and invoice have history tables that are insert-only, never updated or deleted. Each row stores previous status, new status, date, author (user, customer or system/provider) and reason. Example: order #1042 shows "created 10:02 → paid 10:05 (Mercado Pago) → shipped 14:30 (by Ana) → delivered 2 days later".
- **Stock:** every change is a `StockMovement` (§7.2). The balance is always explainable by the sum of the movements.
- **Catalog and configuration:** products, variants (including price changes), categories, coupons and banners are automatically versioned by **Hibernate Envers**, which stores each version with who changed it and when. The admin shows the change history.
- **Events between modules:** the application is event-driven (§9). Each transition publishes a domain event, persisted by Spring Modulith, which triggers the reactions (e-mail, NF-e, stock).
- **What we do not do: full event sourcing** (state rebuilt from the event log). It would deliver the same history, but at a high cost: every query needs projections, the simplicity of Spring Data/QueryDSL over tables is lost, and fixing a piece of data turns into writing a compensating event. Current-state tables plus append-only history and Envers guarantee that nothing is lost, without that cost.

## 8. Integrations

### 8.1 Mercado Pago (payment, Store world)
- **[proposal]** Checkout embedded in the storefront (Bricks / Checkout API), with **PIX and card** (with installments). **[decision]** Boleto comes after the MVP. Card data is tokenized by the Mercado Pago SDK and **never goes through our server**. The reason for the choice: the customer stays on the site, unlike Checkout Pro, which redirects.
- The backend creates the payment with the amount **recalculated on the server**.
- **Discount by payment method [proposal]:** configurable per method (e.g. % off with PIX) and off by default. When the customer chooses the method, the server recalculates the total. The discount appears as its own line in the order snapshot and goes into the NF-e as a discount.
- Webhooks have their **signature validated** and are idempotent (a repeated notification does not cause a duplicate effect). The status is also confirmed by querying the Mercado Pago API.
- The exact Mercado Pago API version (Payments or Orders) is **[left to the builder]**, who should follow the current recommendation of the official documentation.

### 8.2 Melhor Envio (shipping, Store world) **[decision]**
- The quote appears only at checkout, not in the cart, and uses the CEP and the weight and dimensions of the variants.
- **In the MVP,** the label is purchased in the Melhor Envio panel and the admin enters the tracking code on the order. **After the MVP,** the admin buys and prints the label through the API, and tracking is updated by Melhor Envio webhook or by periodic polling.
- Tracking appears in the admin ("shipments"), in the tracking link and in the customer account.
- OAuth2 authentication of the store's account, with the token stored encrypted.

### 8.3 NF-e (Store world) **[decision]**
- Issuance uses the **java-nfe library** (`github.com/Samuel-Oliveira/Java_NFe`, MIT, `br.com.swconsultoria:java-nfe`). It is free and actively maintained: version 4.3.3 is from 2026-12-08 and covers NT 2025.002-RTC v1.60, the NT 2026.011 events, IBS/CBS and the DANFE in the new layout.
- **Risk to validate first:** the library compiles for Java 8 and uses JAXB `javax.xml.bind` 2.3 (`com.sun.xml.bind`), while Spring Boot 4 is Jakarta. The **first card of the fiscal module is a spike** to issue an invoice in the homologation (test) environment with the library running inside the backend (Java 25 + Boot 4), confirming there is no dependency conflict. If there is one, the alternatives in order are: (1) isolate dependencies or adjust versions; (2) run the issuer as a separate process in the same compose. The second option would require a new conversation with the maintainer.
- **Tax regime:** before building the module, find out from the store's accountant the tax regime (Simples, Presumido or Real) and whether the store is an IPI taxpayer. This determines whether filling in fixed fields per product is enough or whether calculation per destination state (CFOP, ICMS, DIFAL) is needed, and whether IPI adds to the order total.
- **A1 certificate:** the `.pfx` and its password live in the secrets manager and arrive as a file and an environment variable mounted in the container. They never go into the repository or sit in plain text in the database.
- **Environments:** development and tests use the Sefaz homologation environment (invoices with no fiscal value).
- **Own series:** Store invoices use a **different series** from the one used by the ML Invoicer under the same CNPJ, to avoid duplicate numbers.
- **Flow:** issuance (manual from the admin, with a configurable option to issue automatically when the payment is approved **[proposal]**), contingency and reprocessing via queue (§9), cancellation, CC-e and DANFE PDF sent to the customer by e-mail. The XML and the DANFE live in **private** storage. The retention period follows tax law (5 years).
- The `FiscalIssuer` interface allows plugging in a different provider, such as a third-party API. The module can stay off: the store issues invoices elsewhere (accountant, ERP) until it is turned on.

### 8.4 SEO and discovery (storefront)
- Server-side rendering (Next.js), canonical URLs and Open Graph.
- schema.org structured data (`Product`, `Offer`, `AggregateRating`, `BreadcrumbList`) in JSON-LD.
- `sitemap.xml` generated from the catalog and the blog, plus `robots.txt`.
- **301 redirects [decision]:** the "old path → new" list is maintained in the admin and exposed by a public endpoint. The reference storefront applies the list in a middleware, with caching, and each store's own front ends consume the same endpoint. When migrating from another platform, the store uses the old sitemap to build the list before switching DNS.
- A route dedicated to agents or crawlers is left for the future (§2), but the structured data already serves search engines and agents from the start.

### 8.5 File storage **[decision: R2]**
- The `ObjectStorage` infrastructure port has two implementations: `local` (disk, served by the backend at `/media`, for development) and `s3` (R2 in production; works with any S3-compatible service).
- There are two spaces. The **public** one holds public media (product, banner and blog images and, later, videos), served from the CDN subdomain, e.g. `img.<dominio>`. The **private** one holds XML, DANFE and return proofs, accessible only through a signed, temporary URL.
- **Media processing:** persistence (`ObjectStorage`) is separated from processing and upload pipelines (`MediaProcessor` + `MediaAssetUploader`), so new media types (such as video) plug in as new pipelines without changing the image upload flow.
- **Images:** on upload, the backend validates the file's real type and size, **re-encodes** the image (which removes EXIF metadata and neutralizes malicious files) and generates the `thumb`, `card` and `zoom` sizes. The library and output format are **[left to the builder]**, on the condition that no paid external service is required.
- Integration tests of the S3 adapter use an S3 emulator in a container (Testcontainers). Avoid MinIO, which no longer publishes official images since Oct/2025.

### 8.6 E-mail
- Transactional e-mails: customer access code, order received (with the tracking link), payment approved, NF-e issued, order shipped (with tracking) and order delivered.
- Sending sits behind the `EmailSender` interface, with two adapters:
  - **Generic SMTP** (Spring Mail): the default and, in development, delivers to the compose's **Mailpit**, with no external account;
  - **Resend** (HTTP API): the production provider, enabled by configuration. It uses an idempotency key per send and receives, through the Resend webhook (signature verified), the delivery, bounce and complaint events, which update the `EmailLog`.
- Anyone using another provider configures the SMTP adapter, with no new code.
- Each send creates a record (`EmailLog`), visible in the admin ("sent e-mails"), with status, error and an option to resend.

## 9. Background processing **[decision]**
- There is no broker (RabbitMQ/Kafka). Asynchronous communication between modules uses **Spring Modulith events** with the **Event Publication Registry** persisted in Postgres. Events whose processing failed are reprocessed.
- Uses: e-mails, NF-e issuance (including when Sefaz is down), webhook processing, synchronization with ML and expiration of stock reservations (scheduled task).
- Webhooks: the endpoint validates, stores the notification, responds quickly and processes asynchronously and idempotently.

## 10. Security

**[decision]** Security has its own section and the production milestone ends with an **audit using the `cloudflare/security-audit-skill` skill** (MIT).

- **Value integrity:** price, discount, shipping and total are always recalculated on the server. The client only sends IDs and quantities.
- **Stock under concurrency:** decrement and reservation are atomic (conditional update "stock ≥ quantity" via QueryDSL or optimistic locking with `@Version`). Overselling must not be possible.
- **Webhooks:** signature validated (Mercado Pago, Melhor Envio), confirmation by querying the provider's API (including ML), idempotency by event id, and webhook routes excluded from the Cloudflare anti-bot challenge.
- **Idempotent order creation:** a double click or a repeated request does not create two orders.
- **Authentication [proposal]:** server-side sessions (Spring Session JDBC in Postgres) with an `HttpOnly`, `Secure` and `SameSite=Lax` cookie, CSRF protection and separate cookies for admin and customer. Chosen over JWT because logout and blocking take effect immediately and no token is accessible to JavaScript. Stores' own front ends must run on the same domain, behind the same proxy, so the cookie works without CORS.
- **Admin:** mandatory 2FA (TOTP), role hierarchy (`ADMIN > MANAGER > OPERATOR`) with per-user assignable modules (`admin_user_module`) and anti-escalation delegation, progressive lockout after login attempts and **audit** of every administrative action.
- **Authorization:** ownership check on every customer resource (a customer cannot access another's order) and method-level security in the services.
- **Input and output:** Bean Validation on all DTOs. Rich text (descriptions, blog) goes through an HTML sanitizer in the backend against stored XSS. Uploads are validated and re-encoded (§8.5).
- **Secrets:** in development they live in Infisical, with a versioned `.env.example` containing only the names. Integration tokens stored in the database (e.g. ML and Melhor Envio refresh tokens) are **encrypted** with a key from the environment. The A1 certificate follows §8.3.
- **Infrastructure (Cloudflare + VPS) [decision]:**
  1. The VPS firewall only accepts ports 80 and 443 from Cloudflare IPs, and SSL is set to *Full (strict)* with an origin certificate in Nginx.
  2. The client's real IP comes from the `CF-Connecting-IP` header (Nginx `real_ip`), and Spring trusts the proxy headers.
  3. Webhook routes are excluded from the anti-bot challenge, protected by signature validation.
- **Rate limiting:** in Nginx (`limit_req`) for login, sign-up, checkout and shipping quotes, plus lockout after attempts on the application login.
- **Security headers:** HSTS, CSP, `X-Content-Type-Options` and `Referrer-Policy`.
- **Dependencies:** Dependabot on GitHub for Maven, npm and Docker.
- **LGPD:** consent for marketing e-mail; data export and deletion on request, with anonymization of the customer while keeping the tax documents for the legal period.
- **Backups:** daily `pg_dump` sent to a private R2 bucket, with defined retention and a documented restore test.

## 11. Infrastructure

### 11.1 Local development
- `mise install` installs Java 25 and Node at the pinned versions.
- `docker compose up postgres mailpit` starts Postgres and Mailpit; `docker compose up` also starts the backend. The apps run from the IDE, via `./mvnw spring-boot:run` and `yarn dev`, or as containers in a compose profile.
- Development works **without any external account**: local storage, e-mail in Mailpit and integrations off by default. To test an integration, the developer uses sandbox credentials (Mercado Pago test, ML test users, Melhor Envio sandbox, Sefaz homologation) injected by Infisical (`infisical run -- ...`).

### 11.2 Production (reference deploy) **[decision]**
- VPS with `infra/compose.prod.yml`: Nginx, backend, storefront (Node), admin (static, served by Nginx), Postgres and a backup job.
- A store with its own front end uses a compose override file that swaps the reference storefront container for its own, keeping it behind the same Nginx and on the same domain.
- Cloudflare: proxied DNS, free WAF, the rules from §10, R2 in the same account and images on the subdomain.
- **Routing [proposal]:** everything under the store's domain, with `/api` forwarded to the backend by Nginx and the admin on a subdomain (e.g. `admin.<dominio>`). This avoids CORS and cross-domain cookie problems.
- **Minimal observability [proposal]:** structured logs (JSON), Actuator health checks and a free external uptime monitor. A full observability stack is out of scope.
- **Go-live checklist** (in `docs/<lang>/deploy.md`): DNS pointed at the VPS, 301 redirect list filled in (if there is a migration), security audit completed, backups tested, and dumps from old platforms stored encrypted and with restricted access (LGPD).

## 12. API and contract
- REST/JSON, with separate prefixes: `/api/store/**` (public and customer), `/api/admin/**` (admin) and `/api/webhooks/**`.
- OpenAPI is generated by springdoc from the controllers and DTOs.
- **[proposal]** TypeScript client generated with `openapi-typescript` + `openapi-fetch` in the `packages/api-client` package. It is lightweight and works both in Next.js server components and in Vite.
- CI regenerates the client and **fails if it is out of date** relative to the backend. That way, a change that breaks the contract breaks the front-end build in the same PR.
- Stores' own front ends, in separate repositories, consume the same contract. How the client is published for them (npm package or versioned spec) is **[left to the builder]**.

## 13. Quality, tests and conventions
- **Backend:**
  - unit tests (JUnit 5, Mockito);
  - integration tests with **Testcontainers** (real Postgres);
  - Spring Modulith test (`verify()`);
  - external integrations simulated with WireMock in CI;
  - regression test for every fixed bug.
- **Front end:** Vitest on components and utilities, type checking and lint.
- **E2E:** headless Playwright on top of the compose, covering the main flows (browse → cart → checkout → test payment → order in the admin), with analysis of network requests.
- **CI (GitHub Actions):** backend build and tests, Modulith verification, front-end build, types and lint, generated-client check and E2E.
- No card is considered done without build and tests passing.
- **Git:**
  - branches `feature/<ID-do-Linear>-descricao` (Linear links them automatically);
  - commits in the format `feature(escopoEmCamelCase): Título objetivo`, without a long description;
  - **tests in a separate commit** from production code.

## 14. Delivery phases

Each phase becomes a *milestone* of the `open-commerce` project in Linear, and the cards come from the implementation plan.

### 14.1 Milestone 1: MVP (own store selling) **[decision]**

| Phase | Content |
|---|---|
| **F0 Foundation** | Monorepo, `mise.toml`, Maven Wrapper, Spring Boot 4 skeleton with empty modules and the Modulith test, Flyway, QueryDSL (fork) configured, Envers, springdoc + TS client generation, Yarn workspaces with empty admin and storefront, dev compose, CI, `docs/<lang>/architecture.md`, `docs/<lang>/layers.md`, `.env.example`, Infisical. **Spike first:** QueryDSL fork + Hibernate 7 + Java 25 (plan B in §3). |
| **F1 Identity** | Admin users, roles, session login, 2FA, basic audit; admin shell with the world selector. |
| **F2 Catalog (Store)** | Categories, products, variants, images (local storage and R2), stock with movements, integrity (§7.2.1), history (§7.5), SEO; admin screens; public API; storefront with listing and product page (SSR, JSON-LD, sitemap). The tax fields exist, but are optional. |
| **F3 Customer, cart and checkout** | Passwordless checkout (§7.2), individual/business, addresses, cart, shipping quote (Melhor Envio), coupons, order creation with stock reservation. |
| **F4 Payment** | Mercado Pago with PIX and card, webhooks, state machine and order timeline, tracking by the customer (link and account). |
| **F5 Shipping and e-mails** | Tracking code entered in the admin (§8.2), transactional e-mails, sent e-mails screen. |
| **F7 Content** | Banners, blog, 301 redirects. |
| **F9 Production** | Production compose (with support for an own-front-end override), Nginx, Cloudflare, VPS hardening, backups, minimal observability, **security audit**, `docs/<lang>/deploy.md` with the go-live checklist. |

The reference storefront is built **first** **[decision]**, across F2 to F5, and serves as the base for stores' own front ends.

### 14.2 Milestone 2: after the MVP (in this order; bring forward if there is time)
1. Automatic label and automatic tracking with Melhor Envio.
2. Return action (§7.3). Until then, refunds are done through the Mercado Pago panel.
3. Bulk import via spreadsheet (standardized CSV of products and variants).
4. Reviews with moderation.
5. **F6 Fiscal:** NF-e with java-nfe, starting with the compatibility spike and the tax regime survey (§8.3).
6. **F8 Mercado Livre world.**

### 14.3 Future (out of scope)
Cache (Redis/Valkey), Shopee and TikTok, route for agents and crawlers, wholesale rules, boleto.

**Preparation for the future cache [proposal]:** catalog reads go through the services and do not access the repository directly from outside the module. That way, `@Cacheable` (Spring Cache) can be added later without changing the consumers.

## 15. What is left to the builder
- How to implement each card: code structure, names, libraries within the stack, tests and order of work, with the choices explained in the PR.
- The data modeling (card F0-12), following the rules in §7.2.1.
- Java base package, exact names of classes, endpoints and states (respecting this document).
- Exact dependency versions. Use the latest stable ones compatible with Boot 4 and check the compatibility of MapStruct, springdoc and the QueryDSL fork.
- The entity ID strategy, as long as identifiers exposed in public URLs are neither sequential nor easy to guess.
- The image library and output format (§8.5).
- The details of the Mercado Pago API (§8.1) and of the ML and Melhor Envio endpoints, following the current official documentation.
- The visual layout of the admin and of the reference storefront: clean, functional and reusing components.
- The choice of S3 emulator for integration tests.

## 16. Decision log

| # | Decision | Origin |
|---|---|---|
| 1 | Stores use the same core, without forking; customization through configuration, extensions and front end | maintainer |
| 2 | Java 25, Spring Boot 4, Maven, PostgreSQL | maintainer |
| 3 | Spring Data JPA + QueryDSL (fork); no native SQL or JPQL in strings; Flyway + validate | maintainer, on a proposal |
| 4 | R2 for files, no Cloudinary; local disk in development | maintainer |
| 5 | Next.js storefront; Vite + React + Tailwind admin; client generated from OpenAPI | maintainer |
| 6 | Separate worlds per channel, with no product or stock link (stock is under review in F0-12) | maintainer |
| 7 | ML world: data fetched when the screen opens, plus webhooks and a local copy of orders | maintainer + accepted proposal |
| 8 | "Copy to ML" and channels as pluggable modules | accepted proposal |
| 9 | Individual and business customers from the start; wholesale rules out | maintainer |
| 10 | Store NF-e via java-nfe; ML NF-e via ML Invoicer | maintainer |
| 11 | Shipping via Melhor Envio | maintainer |
| 12 | 301 redirects managed in the admin, for platform migration | maintainer |
| 13 | Reference deploy: VPS + Compose + Nginx + Cloudflare, with the three safeguards from §10 | maintainer |
| 14 | Reference storefront built first; stores' own front ends start from it and consume the same API | maintainer |
| 15 | Modular monolith (A), monorepo, events in Postgres, integrations through interfaces, code in English | maintainer, on a proposal |
| 16 | Secrets in Infisical; security audit with the Cloudflare skill | maintainer |
| 17 | Mercado Pago embedded checkout, session instead of JWT, MapStruct, `openapi-fetch`, time-limited stock reservation, `/api` routing and admin subdomain, passwordless customer checkout and login (code by e-mail), configurable discount by payment method, Criteria API as QueryDSL plan B | planner's proposal (suggestions; the stock reservation is under review in F0-12) |
| 18 | Integrity: nothing with history is deleted (soft delete), `RESTRICT` FKs, database constraints, required main category | maintainer |
| 19 | Append-only history + Envers + events between modules; no full event sourcing | maintainer asked for the history; the mechanism is an accepted proposal |
| 20 | Return requested outside the system; refund only with proof of shipment or product received | maintainer |
| 21 | MVP scope as per §14.1: coupon in; boleto and NF-e later | maintainer |
| 22 | No customized or made-to-order products; bulk import via spreadsheet after the MVP | maintainer |
| 23 | The last active administrator (`ADMIN`) cannot be deactivated or have their role changed; shipping appears only at checkout; the admin can cancel an already paid order, always through a refund (the order goes to `REFUNDED`, never straight to `CANCELED`) | maintainer |
| 24 | Strict admin hierarchy `ADMIN > MANAGER > OPERATOR` (removing the redundant `OWNER` role) with per-user assignable modules (`admin_user_module`) for `MANAGER` and `OPERATOR`; `ADMIN` implicitly holds every module and manages any role; `MANAGER` manages only `OPERATOR` and may not grant modules they do not hold | maintainer |
