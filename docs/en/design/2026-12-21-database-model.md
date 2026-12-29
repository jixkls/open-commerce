# open-commerce: data model and database foundation (Milestone 1)

> 🌐 [Português (source)](../../pt-BR/design/2026-12-21-database-model.md) · **English**

- **Date:** 2026-12-21
- **Card:** `AUR-82` (F0-12 Data model and database foundation)
- **Status:** in review
- **References:** [Design document](2026-12-18-open-commerce-design.md) (§7, §7.2.1, §7.5, §10, §15 and §16) and [Roadmap](../plans/2026-12-18-roadmap.md)

> **Scope:** this document describes the Milestone 1 data model and the shared database foundation implemented under `backend/` (`BaseEntity`, Envers, `event_publication`, append-only trigger, `SecretCipher`, `ProblemDetail`, and integration tests). Domain-specific tables continue to be created inside each feature card. The interactive HTML version is attached directly to issue `AUR-82` in Linear.

---

## 1. Shared foundation and module boundaries

### Base inheritance (`BaseEntity`)
Every domain table inherits:
- `id uuid PRIMARY KEY` — `UUIDv7` (non-sequential in public URLs and B-Tree index-friendly)
- `created_at timestamptz NOT NULL` — UTC
- `updated_at timestamptz NOT NULL` — UTC
- `version bigint NOT NULL` — optimistic locking (`@Version`) preventing silent overwrites

### PostgreSQL × Spring Modulith boundary rule
- **In PostgreSQL:** every relationship uses `FOREIGN KEY ... ON DELETE RESTRICT` (even across modules) to guarantee referential integrity at the database level. `CASCADE` and `SET NULL` are forbidden and enforced by `ForeignKeyPolicyIT`.
- **In Java (JPA):** `@ManyToOne` associations are kept **within the same module**. Cross-module references store only the `UUID` and interact through `<module>.api`, verified at build time by `ModularityTest`.

### Mandatory database policies
| Policy | Rule | Enforcement |
|---|---|---|
| **Public IDs** | `UUIDv7` on every entity | `BaseEntity` + `BaseEntityIT` |
| **Concurrency** | `@Version` on records; atomic conditional updates via QueryDSL for stock | `BaseEntityIT` + `QuerydslCompatibilityIT` |
| **Foreign keys** | Always `ON DELETE RESTRICT` (zero `CASCADE` / `SET NULL`) | `ForeignKeyPolicyIT` |
| **Master data history** | Soft delete + **Hibernate Envers** (`<table>_aud` in the same migration) | `V2__audit_revision.sql` + `BaseEntityIT` |
| **Operational history** | **Append-only** tables guarded by two triggers calling `forbid_update_delete()`: `BEFORE UPDATE OR DELETE ... FOR EACH ROW` and `BEFORE TRUNCATE ... FOR EACH STATEMENT` | `V4__append_only_guard.sql` + `AppendOnlyGuardIT` |
| **Async events** | `event_publication` (Modulith v2) with native staleness monitoring + scheduled resubmission of `FAILED` rows only (`EventResubmissionJob`) | `V3__event_publication.sql` + `EventPublicationIT` |
| **Database secrets** | OAuth tokens and TOTP secrets encrypted with AES-256-GCM | `AesGcmSecretCipher` + `AesGcmSecretCipherTest` |
| **Schema and queries** | Flyway + `ddl-auto=validate`; zero native SQL or string JPQL | `SchemaValidationIT` + `ArchitectureRulesTest` |

---

## 2. ER diagram (Milestone 1 overview)

```mermaid
erDiagram
    category ||--o{ category : "parent_id"
    category ||--o{ product : "main_category_id"
    product ||--o{ product_category : "extras"
    category ||--o{ product_category : "extras"
    product ||--o{ product_image : "images"
    product ||--|{ product_variant : "variants (SKU)"
    product_variant ||--|| stock : "variant_id"
    stock ||--o{ stock_movement : "append-only"

    customer ||--o{ address : "addresses"
    customer ||--o{ customer_login_code : "6-digit OTP"
    customer ||--o{ cart : "optional cart"
    cart ||--o{ cart_item : "items"
    product_variant ||--o{ cart_item : "variant_id"

    customer ||--o{ orders : "orders"
    coupon ||--o{ orders : "optional coupon"
    orders ||--|{ order_item : "frozen items"
    product_variant ||--o{ order_item : "variant_id"
    orders ||--|{ order_status_history : "append-only"

    orders ||--o{ payment : "payments"
    payment ||--|{ payment_status_history : "append-only"
    orders ||--o{ shipment : "shipments"
    shipment ||--|{ shipment_event : "append-only"

    admin_user ||--o{ admin_user_module : "modules"
    admin_user ||--o{ audit_log : "append-only"
    admin_user ||--o{ stock_movement : "manual"
    admin_user ||--o{ payment_status_history : "manual"
```

---

## 3. Order lifecycle

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT : Order created
    PENDING_PAYMENT --> PAID : Payment approved
    PENDING_PAYMENT --> CANCELED : Expired or rejected
    PAID --> INVOICED : NF-e authorized (Milestone 2)
    PAID --> READY_TO_SHIP : Direct MVP path
    INVOICED --> READY_TO_SHIP : Label ready
    PAID --> REFUNDED : Refund or chargeback
    note right of PAID
        No direct PAID → CANCELED transition.
        Canceling a paid order always requires
        a refund (PAID → REFUNDED, spec §16 decision 23).
    end note
    READY_TO_SHIP --> SHIPPED : Dispatched with tracking
    SHIPPED --> DELIVERED : Delivered
    CANCELED --> [*]
    REFUNDED --> [*]
    DELIVERED --> [*]
```

> **Paid-order cancellation rule:** there is no direct `PAID → CANCELED` transition. Canceling an already-paid order always goes through a refund (`PAID → REFUNDED`, spec §16 decision 23).

---

## 4. Complete table catalog (34 entities)

### Catalog & Stock (`catalog`)

#### `category` (`catalog`) — Envers `_aud`, soft delete

- **Purpose:** Organizes the storefront menu into an N-level tree (e.g. Apparel > T-Shirts > Long Sleeve).
- **Why it exists:** Enables nested navigation and filtering without recursive SQL and preserves SEO when deactivated.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique category identifier (UUIDv7). |
| `parent_id` | `uuid` | `FK` | Parent category ID; NULL for top-level root categories. |
| `slug` | `varchar` | `UK` | Unique URL-friendly segment (e.g. long-sleeve-tshirts). |
| `name` | `varchar` | — | Display name shown in menus and breadcrumbs. |
| `display_order` | `int` | — | Sort order among sibling categories (0, 1, 2...). |
| `seo_title` | `varchar` | — | Custom <title> tag for search engines; falls back to name. |
| `seo_description` | `varchar` | — | Meta description for search engine snippets. |
| `active` | `boolean` | — | Soft-delete flag. Blocked if active products still point here. |

- **Database constraints:** `UNIQUE(slug)` · `CHECK(parent_id <> id)` · `CHECK(display_order >= 0)` · `FK parent_id -> category(id) ON DELETE RESTRICT`
- **Application rules:** Deactivation is blocked while any `product` with `status = ACTIVE` references this category.

#### `product` (`catalog`) — Envers `_aud`, soft delete

- **Purpose:** Core Store-world product record (name, description, main category, SEO and optional fiscal fields).
- **Why it exists:** Separates shared product attributes from sellable SKU variations stored in product_variant.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique product identifier (UUIDv7). |
| `main_category_id` | `uuid` | `FK` | Mandatory primary category (leaf). Prevents uncategorized products in PostgreSQL. |
| `slug` | `varchar` | `UK` | Unique storefront product URL slug. |
| `name` | `varchar` | — | Product display title. |
| `description_html` | `text` | — | Rich-text description sanitized server-side against XSS. |
| `status` | `varchar` | — | Publication lifecycle state. |
| `seo_title` | `varchar` | — | Custom search engine / Open Graph title. |
| `seo_description` | `varchar` | — | Short SEO summary. |
| `ncm` | `varchar` | — | Brazilian NCM tax code (optional in MVP; used by Milestone 2 NF-e). |
| `origin_code` | `varchar` | — | Merchandise origin code (e.g. 0 = domestic) for NF-e. |
| `default_cfop` | `varchar` | — | Default CFOP provided by the store accountant (optional in MVP). |
| `cst_csosn` | `varchar` | — | CST/CSOSN tax classification code (optional in MVP). |
| `c_class_trib` | `varchar` | — | IBS/CBS tax reform classification code (optional in MVP). |

- **Database constraints:** `main_category_id NOT NULL` · `FK main_category_id -> category(id) ON DELETE RESTRICT` · `UNIQUE(slug)`
- **Application rules:** Activation (`DRAFT → ACTIVE`) requires at least 1 active variant with price, at least 1 image, weight, and package dimensions.
- **Enums:** `status`:
  - `DRAFT` — internal draft, hidden from storefront
  - `ACTIVE` — published and visible on storefront
  - `ARCHIVED` — soft-deleted, hidden from storefront while preserved in admin and historical orders

#### `product_category` (`catalog`)

- **Purpose:** Join table linking a product to optional extra categories (e.g. Sale, Best Sellers).
- **Why it exists:** Not used for hierarchy (parent_id handles that); only supports optional extra categories (§7.2.1).

| Column | Type | Key | Description |
|---|---|---|---|
| `product_id` | `uuid` | `PK,FK` | Product ID. |
| `category_id` | `uuid` | `PK,FK` | Extra category ID. |

- **Database constraints:** `Composite PK (product_id, category_id)` · `FK product_id -> product(id) ON DELETE RESTRICT` · `FK category_id -> category(id) ON DELETE RESTRICT`

#### `product_image` (`catalog`)

- **Purpose:** Ordered image gallery for each product.
- **Why it exists:** Supports cover ordering and derives thumb, card, and zoom variants from a single storage key.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique image identifier. |
| `product_id` | `uuid` | `FK` | Owning product ID. |
| `storage_key` | `varchar` | — | Base relative storage path (e.g. products/<id>/<imgId>); _thumb/_card/_zoom derived by convention. |
| `display_order` | `int` | — | Gallery sort order (0 = cover image). |
| `alt_text` | `varchar` | — | Alternative text for accessibility and image SEO. |

- **Database constraints:** `FK product_id -> product(id) ON DELETE RESTRICT` · `CHECK(display_order >= 0)`

#### `product_variant` (`catalog`) — Envers `_aud`, soft delete

- **Purpose:** Sellable SKU (e.g. Black T-Shirt M) with price, option values, weight, and package dimensions.
- **Why it exists:** Price, SKU, weight and shipping dimensions belong to each sellable variant (simple products have 1 default variant).

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique variant identifier. |
| `product_id` | `uuid` | `FK` | Parent product ID. |
| `sku` | `varchar` | `UK` | Unique stock-keeping unit bridging stock and external channels. |
| `gtin` | `varchar` | — | Optional EAN/GTIN barcode (used by marketplaces and NF-e). |
| `option_values` | `jsonb` | — | Selected option pairs (e.g. {"Color": "Black", "Size": "M"}). |
| `price` | `numeric(12,2)` | — | Current selling price in BRL (>= 0). |
| `compare_at_price` | `numeric(12,2)` | — | Optional original price for strikethrough promotions. |
| `weight_grams` | `int` | — | Weight in grams for shipping quotes. |
| `height_cm` | `int` | — | Package height in centimeters for shipping quotes. |
| `width_cm` | `int` | — | Package width in centimeters for shipping quotes. |
| `length_cm` | `int` | — | Package length in centimeters for shipping quotes. |
| `active` | `boolean` | — | Soft-delete flag preserving references from historical orders. |

- **Database constraints:** `UNIQUE(sku)` · `CHECK(price >= 0)` · `FK product_id -> product(id) ON DELETE RESTRICT`

#### `stock` (`catalog`)

- **Purpose:** Current inventory balance per variant (`variant_id`), separating physical quantity, units reserved for pending orders, and an optional low-stock restock alert threshold.
- **Why it exists:** Enforces non-negative stock directly in PostgreSQL (`CHECK >= 0`, spec §7.2.1), serializes concurrent reservations with atomic conditional QueryDSL updates, and notifies the merchant to restock when inventory runs low (with no safety buffer holding units back).

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique stock record identifier (UUIDv7). |
| `variant_id` | `uuid` | `UK,FK` | Owning SKU variant (1:1 relationship). |
| `stock_quantity` | `int` | — | Total physical on-hand units (`NOT NULL`). |
| `reserved_quantity` | `int` | — | Units temporarily held by unpaid orders awaiting payment (`NOT NULL`). |
| `low_stock_threshold` | `int` | — | Optional threshold (nullable): when `(stock_quantity - reserved_quantity) <= low_stock_threshold`, alerts the merchant to restock. |

- **Database constraints:** `UNIQUE(variant_id)` · `FK variant_id -> product_variant(id) ON DELETE RESTRICT` · `CHECK(stock_quantity >= 0)` (spec §7.2.1) · `CHECK(reserved_quantity >= 0)` · `CHECK(reserved_quantity <= stock_quantity)` · `CHECK(low_stock_threshold IS NULL OR low_stock_threshold >= 0)`
- **Application rules:** Atomic conditional update via QueryDSL (`SET reserved_quantity = reserved_quantity + :q WHERE (stock_quantity - reserved_quantity) >= :q`) + optimistic locking (`@Version`); `stock_quantity` always equals the sum of `quantity_delta` over physical movements (`SALE`, `RETURN`, `LOSS`, `ADJUSTMENT`, `EXTERNAL_SALE`) and `reserved_quantity` the sum over reservation movements (`RESERVE`, `RELEASE`); triggers a low-stock alert to the merchant when available units reach `low_stock_threshold`.

#### `stock_movement` (`catalog`) — append-only

- **Purpose:** Immutable ledger of every stock receipt, deduction, reservation, release, loss, and manual adjustment (required by F2-7).
- **Why it exists:** Provides complete auditability of stock balance history, capturing actor and reason for manual adjustments and losses without allowing edits or deletions.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique movement identifier (UUIDv7). |
| `stock_id` | `uuid` | `FK` | Target stock record. |
| `type` | `varchar` | — | Movement type (`NOT NULL`). |
| `quantity_delta` | `int` | — | Change applied to the balance the type affects: `stock_quantity` for physical movements (positive for inflows, negative for outflows); `reserved_quantity` for `RESERVE` (positive) and `RELEASE` (negative) (`NOT NULL`). |
| `balance_after` | `int` | — | Physical balance (`stock_quantity`) immediately after this movement; for `RESERVE` and `RELEASE` it repeats the unchanged physical balance (`NOT NULL`). |
| `reference_type` | `varchar` | — | Optional origin entity type (e.g. ORDER, RETURN, MANUAL). |
| `reference_id` | `uuid` | — | Optional origin entity ID (e.g. `order.id`). |
| `admin_user_id` | `uuid` | `FK` | Admin user responsible for manual adjustments/losses (nullable for automated movements). |
| `actor` | `varchar` | — | Actor who caused the movement (admin email, `system`, or channel name; `NOT NULL`). |
| `reason` | `varchar` | — | Explanation for the movement (mandatory for `ADJUSTMENT` and `LOSS`). |
| `occurred_at` | `timestamptz` | — | Exact UTC timestamp of the movement (`NOT NULL`). |

- **Database constraints:** `FK stock_id -> stock(id) ON DELETE RESTRICT` · `FK admin_user_id -> admin_user(id) ON DELETE RESTRICT` · `CHECK(quantity_delta <> 0)` · `CHECK(balance_after >= 0)` · `CHECK(type NOT IN ('ADJUSTMENT', 'LOSS') OR (reason IS NOT NULL AND length(trim(reason)) > 0))` · `forbid_update_delete()` triggers (`BEFORE UPDATE OR DELETE ... FOR EACH ROW` and `BEFORE TRUNCATE ... FOR EACH STATEMENT`)
- **Application rules:** Manual `ADJUSTMENT` entries require `admin_user_id` and a non-blank `reason`; `stock` and `stock_movement` updates always execute in the same transaction.
- **Enums:** `type`:
  - `SALE` — permanent physical deduction on confirmed store order payment (the order's reservation is released at the same time with a `RELEASE`)
  - `RESERVE` — temporary hold on order creation awaiting payment
  - `RELEASE` — release of the reservation when the order expires, is canceled before payment or is paid (together with the `SALE`)
  - `RETURN` — restock from returned item in sellable condition (Milestone 2)
  - `LOSS` — damage or inventory write-off (requires reason)
  - `ADJUSTMENT` — manual admin adjustment (requires `admin_user_id`, `actor` and `reason`)
  - `EXTERNAL_SALE` — deduction from an external channel / Mercado Livre sale (Milestone 2)

### Marketing & Content (`marketing`, `content`)

#### `coupon` (`marketing`) — Envers `_aud`, soft delete

- **Purpose:** Promotional discount coupons (percentage, fixed amount, or free shipping) managed in admin.
- **Why it exists:** Enforces validity windows, minimum order totals, global usage caps, and per-CPF/CNPJ limits.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique coupon identifier. |
| `code` | `varchar` | `UK` | Coupon code entered by customers at checkout. |
| `discount_type` | `varchar` | — | Benefit type granted by the coupon. |
| `discount_value` | `numeric(12,2)` | — | Discount amount or percentage (0 for free shipping). |
| `min_order_amount` | `numeric(12,2)` | — | Optional minimum subtotal required to apply the coupon. |
| `max_uses_total` | `int` | — | Global maximum number of redemptions across the store. |
| `max_uses_per_customer` | `int` | — | Per-CPF/CNPJ usage cap (checked against orders.customer_document). |
| `current_uses` | `int` | — | Total redemptions consumed so far. |
| `starts_at` | `timestamptz` | — | Timestamp when the coupon becomes active. |
| `ends_at` | `timestamptz` | — | Expiration timestamp. |
| `active` | `boolean` | — | Soft-delete flag to disable a coupon immediately. |

- **Database constraints:** `UNIQUE(code)` · `CHECK(discount_value >= 0)` · `CHECK(current_uses >= 0)`
- **Application rules:** Atomic increment of `current_uses` enforcing `max_uses_total`, `starts_at..ends_at` window, `min_order_amount`, and per-CPF/CNPJ cap (`orders.customer_document`).
- **Enums:** `discount_type`:
  - `PERCENTAGE` — percentage discount over order subtotal
  - `FIXED` — fixed BRL discount amount
  - `FREE_SHIPPING` — waives shipping cost (`discount_value = 0`)

#### `banner` (`marketing`) — Envers `_aud`, soft delete

- **Purpose:** Scheduled promotional banners displayed on the storefront.
- **Why it exists:** Lets merchants run seasonal campaigns without requiring frontend code deploys (AUR-54).

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique banner identifier. |
| `title` | `varchar` | — | Internal banner title and accessible alt text. |
| `position` | `varchar` | — | Fixed storefront slot where the banner renders. |
| `storage_key` | `varchar` | — | Relative image path in local disk / R2 (no hardcoded domain). |
| `target_url` | `varchar` | — | Optional destination link on click. |
| `starts_at` | `timestamptz` | — | Scheduled display start time. |
| `ends_at` | `timestamptz` | — | Scheduled display end time. |
| `active` | `boolean` | — | Soft-delete flag; hides from storefront while keeping admin record. |

- **Database constraints:** `position NOT NULL` · `storage_key NOT NULL` · `CHECK(ends_at IS NULL OR starts_at IS NULL OR ends_at > starts_at)`
- **Application rules:** Public API returns only active banners within `starts_at..ends_at`.
- **Enums:** `position`:
  - `HOME_HERO` — primary hero slot at the top of the home page
  - `HOME_SECONDARY` — secondary mid-page promotional slot on the home page
  - `CATEGORY_TOP` — promotional header strip on category listing pages

#### `blog_post` (`content`) — Envers `_aud`, soft delete

- **Purpose:** Store blog articles for organic SEO traffic with scheduled publishing.
- **Why it exists:** Powers storefront blog pages and feeds published URLs into sitemap.xml (AUR-58).

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique post identifier. |
| `slug` | `varchar` | `UK` | Unique URL slug for the article. |
| `title` | `varchar` | — | Article headline. |
| `content_html` | `text` | — | Rich-text HTML body sanitized server-side. |
| `cover_storage_key` | `varchar` | — | Relative storage path for the cover image. |
| `seo_title` | `varchar` | — | Custom search engine title. |
| `seo_description` | `varchar` | — | Meta description for search engines and social cards. |
| `status` | `varchar` | — | Article publication state. |
| `published_at` | `timestamptz` | — | Publish timestamp; future dates stay hidden until reached. |

- **Database constraints:** `UNIQUE(slug)`
- **Application rules:** `content_html` is sanitized against XSS on save; `SCHEDULED` posts remain hidden from the blog and `sitemap.xml` until `published_at`.
- **Enums:** `status`:
  - `DRAFT` — draft being edited, not publicly visible
  - `SCHEDULED` — scheduled to go live at `published_at`
  - `PUBLISHED` — published and listed on the blog and `sitemap.xml`
  - `ARCHIVED` — soft-deleted and hidden from the public blog

#### `redirect_301` (`content`) — soft delete

- **Purpose:** Permanent 301 redirect rules mapping legacy URLs to new storefront paths.
- **Why it exists:** Preserves Google search rankings when migrating a store from another platform (AUR-55).

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique redirect identifier. |
| `source_path` | `varchar` | `UK` | Legacy path to intercept (e.g. /old-product). |
| `target_path` | `varchar` | — | Internal destination path (must start with / and never //). |
| `hit_count` | `bigint` | — | Counter incremented asynchronously by storefront middleware. |
| `active` | `boolean` | — | Soft-delete toggle for the rule. |

- **Database constraints:** `UNIQUE(source_path)` · `CHECK(hit_count >= 0)` · `CHECK(target_path LIKE '/%' AND target_path NOT LIKE '//%')`
- **Application rules:** `hit_count` incremented asynchronously; service validates against redirect loops.

### Customer & Cart (`customer`, `cart`)

#### `customer` (`customer`) — soft delete

- **Purpose:** Passwordless buyer profile supporting individuals (PF / CPF) and businesses (PJ / CNPJ).
- **Why it exists:** Centralizes fiscal identity, order ownership and LGPD consent while allowing anonymization without deleting orders.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique customer identifier (UUIDv7). |
| `person_type` | `varchar` | — | PF (individual) or PJ (business). |
| `document` | `varchar(14)` | `UK` | CPF or numeric/alphanumeric CNPJ (14 chars). Partial UNIQUE while not anonymized. |
| `name` | `varchar` | — | Full name or primary contact name. |
| `company_name` | `varchar` | — | Legal business name when person_type = PJ. |
| `state_registration` | `varchar` | — | Brazilian State Registration (IE) or ISENTO for PJ customers. |
| `email` | `varchar` | `UK` | Email for 6-digit login codes and order notifications. Partial UNIQUE while active. |
| `phone` | `varchar` | — | Contact phone / WhatsApp number. |
| `marketing_opt_in` | `boolean` | — | LGPD marketing email consent flag. |
| `anonymized_at` | `timestamptz` | — | Set upon LGPD erasure; scrubs PII while keeping orders intact. |

- **Database constraints:** `UNIQUE(document) WHERE anonymized_at IS NULL` · `UNIQUE(email) WHERE anonymized_at IS NULL` · `CHECK(anonymized_at IS NOT NULL OR (document IS NOT NULL AND email IS NOT NULL))`
- **Application rules:** LGPD erasure scrubs PII and sets `anonymized_at` while keeping the row and linked orders intact; validates CPF/CNPJ checksums before persisting.
- **Enums:** `person_type`:
  - `PF` — individual (11-digit CPF)
  - `PJ` — business (14-character numeric or alphanumeric CNPJ)

#### `address` (`customer`) — soft delete

- **Purpose:** Saved shipping addresses for a customer.
- **Why it exists:** Supplies validated zip codes for checkout shipping quotes and speeds up repeat orders.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique address identifier. |
| `customer_id` | `uuid` | `FK` | Owning customer ID. |
| `zip_code` | `varchar` | — | Validated 8-digit Brazilian CEP used for shipping quotes. |
| `street` | `varchar` | — | Street name. |
| `number` | `varchar` | — | Building/house number. |
| `complement` | `varchar` | — | Optional apartment, suite or landmark. |
| `neighborhood` | `varchar` | — | Neighborhood / district. |
| `city` | `varchar` | — | City name. |
| `state` | `char(2)` | — | 2-letter Brazilian state code (UF). |
| `active` | `boolean` | — | Soft-delete flag. |

- **Database constraints:** `FK customer_id -> customer(id) ON DELETE RESTRICT`

#### `cart` (`cart`)

- **Purpose:** Server-side shopping cart supporting both anonymous visitors and logged-in customers.
- **Why it exists:** Allows adding items before login via HttpOnly cookie and seamlessly merges carts upon identification.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique cart identifier. |
| `customer_id` | `uuid` | `FK` | Owning customer ID; NULL while browsing anonymously. |
| `anonymous_token` | `varchar` | `UK` | Random token stored in an HttpOnly cookie for anonymous sessions. |
| `expires_at` | `timestamptz` | — | Expiration timestamp for cleaning up abandoned carts. |

- **Database constraints:** `UNIQUE(anonymous_token)` · `FK customer_id -> customer(id) ON DELETE RESTRICT` (nullable)
- **Application rules:** Periodic job cleans expired carts; logging in merges the anonymous cart into the customer cart by summing SKU quantities.

#### `cart_item` (`cart`)

- **Purpose:** Line items inside a shopping cart.
- **Why it exists:** Enforces catalog FK integrity and prevents duplicate rows for the same SKU during cart merges.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique cart line identifier. |
| `cart_id` | `uuid` | `FK` | Parent cart ID. |
| `variant_id` | `uuid` | `FK` | Selected SKU variant ID. |
| `quantity` | `int` | — | Requested quantity (> 0). |

- **Database constraints:** `UNIQUE(cart_id, variant_id)` · `CHECK(quantity > 0)` · `FK cart_id -> cart(id) ON DELETE RESTRICT` · `FK variant_id -> product_variant(id) ON DELETE RESTRICT`

#### `customer_login_code` (`customer`)

- **Purpose:** One-time 6-digit email verification codes for passwordless customer login.
- **Why it exists:** Removes customer password storage/recovery risks while enforcing 10-minute TTL, single use, and 5-attempt lockout (AUR-35).

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique OTP request identifier. |
| `customer_id` | `uuid` | `FK` | Customer requesting login. |
| `code_hash` | `varchar` | — | Hashed 6-digit code (never stored in plaintext). |
| `attempts` | `int` | — | Failed validation counter; locks out at 5 attempts. |
| `expires_at` | `timestamptz` | — | Expiration timestamp (10 minutes after creation). |
| `consumed_at` | `timestamptz` | — | Timestamp when redeemed (prevents reuse). |

- **Database constraints:** `FK customer_id -> customer(id) ON DELETE RESTRICT` · `CHECK(attempts >= 0)`
- **Application rules:** 10-minute TTL; single use (`consumed_at IS NULL`); locked out after 5 failed attempts.

### Order, Payment & Shipping (`order`, `payment`, `shipping`)

#### `order_item` (`order`) — immutable

- **Purpose:** Immutable purchase-time snapshots of each item inside an order.
- **Why it exists:** Guarantees that later catalog edits or price changes never alter historical orders.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique order line identifier. |
| `order_id` | `uuid` | `FK` | Parent order ID. |
| `variant_id` | `uuid` | `FK` | Original variant reference (FK RESTRICT blocks deleting sold variants). |
| `product_name_snapshot` | `varchar` | — | Frozen product title at purchase time. |
| `sku_snapshot` | `varchar` | — | Frozen SKU at purchase time. |
| `unit_price` | `numeric(12,2)` | — | Server-computed unit price at purchase time. |
| `quantity` | `int` | — | Purchased quantity (> 0). |
| `line_total` | `numeric(12,2)` | — | Line total (unit_price × quantity). |

- **Database constraints:** `CHECK(unit_price >= 0)` · `CHECK(quantity > 0)` · `CHECK(line_total >= 0)` · `FK order_id -> orders(id) ON DELETE RESTRICT` · `FK variant_id -> product_variant(id) ON DELETE RESTRICT`

#### `order_status_history` (`order`) — append-only

- **Purpose:** Append-only timeline of every status change on an order.
- **Why it exists:** Preserves full auditability of who moved an order, when, and why (guarded by DB trigger).

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique timeline event ID. |
| `order_id` | `uuid` | `FK` | Order that transitioned. |
| `previous_status` | `varchar` | — | Prior status (NULL on creation). |
| `new_status` | `varchar` | — | New status applied. |
| `actor` | `varchar` | — | Who triggered the transition (customer, admin email, Mercado Pago, or system). |
| `reason` | `varchar` | — | Human-readable reason (e.g. "Expired unpaid", "Admin canceled"). |
| `occurred_at` | `timestamptz` | — | Exact UTC timestamp of the transition. |

- **Database constraints:** `FK order_id -> orders(id) ON DELETE RESTRICT` · `forbid_update_delete()` triggers (`BEFORE UPDATE OR DELETE ... FOR EACH ROW` and `BEFORE TRUNCATE ... FOR EACH STATEMENT`)

#### `orders` (`order`) — immutable

- **Purpose:** Central immutable purchase record with server-calculated totals, customer/address snapshots, and duplicate-order protection.
- **Why it exists:** Never deleted and never trusts client-supplied totals. Indexed customer_document and customer_email speed up searches and enforce per-CPF coupon caps without an extra join table.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique order identifier (UUIDv7). |
| `order_number` | `varchar` | `UK` | Human-friendly order code (e.g. OC-2026-0001). |
| `customer_id` | `uuid` | `FK` | Owning customer ID. |
| `coupon_id` | `uuid` | `FK` | Optional applied coupon ID. |
| `customer_document` | `varchar(14)` | `IDX` | Frozen, indexed CPF/CNPJ at purchase time (used for per-document coupon caps without JOIN). |
| `customer_email` | `varchar` | `IDX` | Frozen, indexed email at purchase time for fast lookup. |
| `idempotency_key` | `varchar` | `UK` | Checkout deduplication key preventing duplicate orders on double-clicks. |
| `tracking_token_hash` | `varchar` | — | Hashed signed token emailed for passwordless order tracking. |
| `status` | `varchar` | — | Current order state in the lifecycle state machine. |
| `subtotal` | `numeric(12,2)` | — | Sum of line items before discounts and shipping. |
| `coupon_discount` | `numeric(12,2)` | — | Discount granted by coupon (0 if none). |
| `payment_discount` | `numeric(12,2)` | — | Payment-method discount line (e.g. Pix %, AUR-64). |
| `shipping_cost` | `numeric(12,2)` | — | Selected shipping cost. |
| `total` | `numeric(12,2)` | — | Final server-calculated amount due. |
| `customer_snapshot` | `jsonb` | — | Full frozen buyer details at purchase time. |
| `shipping_address_snapshot` | `jsonb` | — | Full frozen delivery address at purchase time. |
| `expires_at` | `timestamptz` | — | Payment expiration deadline (always later than `payment.expires_at`). |

- **Database constraints:** `UNIQUE(order_number)` · `UNIQUE(idempotency_key)` · `INDEX(coupon_id, customer_document)` · `INDEX(customer_email)` · `CHECK(subtotal >= 0)` · `CHECK(coupon_discount >= 0)` · `CHECK(payment_discount >= 0)` · `CHECK(shipping_cost >= 0)` · `CHECK(total >= 0)` · `FK customer_id -> customer(id) ON DELETE RESTRICT` · `FK coupon_id -> coupon(id) ON DELETE RESTRICT`
- **Application rules:** `orders.expires_at > payment.expires_at` **cannot** be a PostgreSQL `CHECK` because it spans two tables; it is enforced in the application layer (order/payment creation service using configurable TTL margins). Canceling a paid order always transitions through refund (`PAID → REFUNDED`), never directly to `CANCELED`.
- **Enums:** `status`:
  - `PENDING_PAYMENT` — order created with stock reserved, awaiting payment confirmation
  - `PAID` — payment approved by the provider
  - `INVOICED` — NF-e authorized by Sefaz (Milestone 2; MVP transitions straight to `READY_TO_SHIP`)
  - `READY_TO_SHIP` — packed and labeled, ready for carrier dispatch
  - `SHIPPED` — handed to carrier with tracking code
  - `DELIVERED` — delivery confirmed (terminal state)
  - `CANCELED` — canceled before payment due to expiration or rejection (terminal state)
  - `REFUNDED` — paid order canceled via refund or chargeback (terminal state)

#### `payment` (`payment`) — immutable

- **Purpose:** Each Mercado Pago payment transaction (Pix or Credit Card) associated with an order.
- **Why it exists:** Supports payment retries, displays card installments without calling MP, and tracks partial/full refunds.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique internal payment ID. |
| `order_id` | `uuid` | `FK` | Target order ID. |
| `provider` | `varchar` | — | Gateway adapter (`MERCADO_PAGO` or `FAKE` in dev/CI). |
| `provider_payment_id` | `varchar` | `UK` | External transaction ID from Mercado Pago. |
| `method` | `varchar` | — | Selected payment method. |
| `installments` | `smallint` | — | Card installment count (1 for Pix/single payment). Display-only; MP handles billing. |
| `status` | `varchar` | — | Current provider transaction status. |
| `amount` | `numeric(12,2)` | — | Server-computed charge amount. |
| `refunded_amount` | `numeric(12,2)` | — | Cumulative refunded amount (supports partial and full refunds). |
| `expires_at` | `timestamptz` | — | Pix QR expiration (always earlier than `orders.expires_at`). |

- **Database constraints:** `UNIQUE(provider_payment_id)` · `CHECK(amount >= 0)` · `CHECK(refunded_amount >= 0 AND refunded_amount <= amount)` · `CHECK(installments >= 1)` · `FK order_id -> orders(id) ON DELETE RESTRICT`
- **Application rules:** `payment.expires_at < orders.expires_at` is enforced on payment creation (Pix TTL shorter than order reservation TTL).
- **Enums:**
  - `method`: `PIX` (instant QR Code payment), `CREDIT_CARD` (single or installment credit card)
  - `status`: `PENDING` (awaiting payment), `APPROVED` (approved), `REJECTED` (declined), `CANCELED` (canceled/expired before approval), `REFUNDED` (refunded), `CHARGEBACK` (card dispute)

#### `payment_status_history` (`payment`) — append-only

- **Purpose:** Append-only log of payment status transitions.
- **Why it exists:** Records whether each change came from webhook, API polling, or admin action (and which admin user acted) without losing prior states.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique history row ID. |
| `payment_id` | `uuid` | `FK` | Target payment ID. |
| `previous_status` | `varchar` | — | Prior payment status (NULL on creation). |
| `new_status` | `varchar` | — | New payment status. |
| `source` | `varchar` | — | Origin of the status update. |
| `admin_user_id` | `uuid` | `FK` | Admin user responsible when `source = ADMIN` (nullable for `WEBHOOK` and `POLLING`). |
| `occurred_at` | `timestamptz` | — | Exact UTC timestamp. |

- **Database constraints:** `FK payment_id -> payment(id) ON DELETE RESTRICT` · `FK admin_user_id -> admin_user(id) ON DELETE RESTRICT` · `CHECK(source <> 'ADMIN' OR admin_user_id IS NOT NULL)` · `forbid_update_delete()` triggers (`BEFORE UPDATE OR DELETE ... FOR EACH ROW` and `BEFORE TRUNCATE ... FOR EACH STATEMENT`)
- **Enums:** `source`:
  - `WEBHOOK` — asynchronous notification received from Mercado Pago
  - `POLLING` — active reconciliation query against the Mercado Pago API
  - `ADMIN` — manual change/refund initiated by an admin user (`admin_user_id` required)

#### `payment_method_config` (`payment`) — Envers `_aud`

- **Purpose:** Configurable discount per payment method (e.g. Pix %), off by default and editable by OWNER/ADMIN.
- **Why it exists:** Required by AUR-64 so merchants can toggle payment-method discounts without code deploys, with full Envers audit.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique configuration row ID. |
| `method` | `varchar` | `UK` | Payment method (one rule per method). |
| `discount_percent` | `numeric(5,2)` | — | Percentage discount (0.00–100.00). |
| `enabled` | `boolean` | — | Feature toggle (false by default). |

- **Database constraints:** `UNIQUE(method)` · `CHECK(discount_percent >= 0 AND discount_percent <= 100)`
- **Enums:** `method`: `PIX`, `CREDIT_CARD`

#### `shipment` (`shipping`) — immutable

- **Purpose:** Order fulfillment record holding destination zip code, carrier, service, quoted price and tracking code.
- **Why it exists:** Decouples shipping from orders JSONB snapshots and prepares for automated Melhor Envio labels in Milestone 2.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique shipment identifier. |
| `order_id` | `uuid` | `FK` | Order being fulfilled. |
| `destination_zip_code` | `varchar` | — | Frozen destination CEP copied at checkout. |
| `carrier` | `varchar` | — | Carrier name (e.g. Correios, Jadlog). |
| `service_name` | `varchar` | — | Selected shipping service (e.g. SEDEX, PAC). |
| `tracking_code` | `varchar` | — | Tracking number entered manually in MVP (or via API in M2). |
| `status` | `varchar` | — | Current fulfillment and delivery stage. |
| `quoted_price` | `numeric(12,2)` | — | Quoted shipping fee at checkout. |
| `estimated_days` | `int` | — | Estimated business days shown to the customer. |

- **Database constraints:** `destination_zip_code NOT NULL` · `CHECK(quoted_price >= 0)` · `FK order_id -> orders(id) ON DELETE RESTRICT`
- **Enums:** `status`:
  - `PENDING` — shipment created after payment approval, awaiting picking and packing (in preparation)
  - `READY_TO_SHIP` — packed and labeled, ready for carrier dispatch or pickup
  - `SHIPPED` — handed to the carrier with tracking code assigned
  - `DELIVERED` — delivery confirmed to the recipient

#### `shipment_event` (`shipping`) — append-only

- **Purpose:** Append-only timeline of dispatch, transit, and delivery updates.
- **Why it exists:** Displays complete shipment tracking history on order pages and in admin without overwriting past milestones.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique tracking event ID. |
| `shipment_id` | `uuid` | `FK` | Parent shipment ID. |
| `status` | `varchar` | — | Tracking milestone recorded by this event. |
| `description` | `varchar` | — | Human-readable tracking update. |
| `actor` | `varchar` | — | Admin email (MVP) or carrier webhook (M2). |
| `occurred_at` | `timestamptz` | — | Exact UTC timestamp. |

- **Database constraints:** `FK shipment_id -> shipment(id) ON DELETE RESTRICT` · `forbid_update_delete()` triggers (`BEFORE UPDATE OR DELETE ... FOR EACH ROW` and `BEFORE TRUNCATE ... FOR EACH STATEMENT`)
- **Enums:** `status`:
  - `PENDING` — shipment created after payment approval, awaiting picking and packing (in preparation)
  - `READY_TO_SHIP` — parcel packed/labeled awaiting carrier drop-off or pickup
  - `SHIPPED` — parcel dropped off with carrier
  - `IN_TRANSIT` — moving between carrier hubs
  - `OUT_FOR_DELIVERY` — out for final delivery to recipient
  - `DELIVERED` — delivered to recipient
  - `DELIVERY_FAILED` — unsuccessful delivery attempt
  - `RETURNED_TO_SENDER` — parcel returned to sender by carrier

### Shared Infrastructure (`shared`, `notification`)

#### `audit_revision` (`shared`) — immutable

- **Purpose:** Hibernate Envers revision header created on every committed edit to audited master data.
- **Why it exists:** Powers the generic "Change history" component across all admin CRUD screens (AUR-30).

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `bigint` | `PK` | Sequential revision number referenced by all *_aud tables. |
| `revision_timestamp` | `timestamptz` | — | UTC revision timestamp (`Instant` on `@RevisionTimestamp`, natively supported by Hibernate Envers 7.4). |
| `changed_by` | `varchar(100)` | — | Actor responsible for the edit (admin email or "system"). |

- **Database constraints:** `GENERATED ALWAYS AS IDENTITY` · `revision_timestamp NOT NULL` · `changed_by NOT NULL`
- **Application rules:** `changed_by` populated by `AuditRevisionListener` using constructor-injected `CurrentActorProvider`.

#### `event_publication` (`shared`)

- **Purpose:** PostgreSQL-backed transactional outbox for Spring Modulith domain events (replaces RabbitMQ/Kafka).
- **Why it exists:** Persists events inside the business transaction; `EventResubmissionJob` retries only `FAILED` rows every 60s, while Spring Modulith's native staleness monitor transitions stuck `PUBLISHED`/`PROCESSING`/`RESUBMITTED` rows (e.g. after a crash) to `FAILED` before they are resubmitted.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique event publication ID. |
| `publication_date` | `timestamptz` | — | When the event was recorded in the transaction. |
| `listener_id` | `varchar` | — | Target module listener method identifier. |
| `event_type` | `varchar` | — | Fully qualified event class name. |
| `serialized_event` | `text` | — | JSON payload passed to the asynchronous listener. |
| `completion_date` | `timestamptz` | — | When the listener completed (NULL while pending or failed). |
| `status` | `varchar` | — | Current Spring Modulith publication status. |

- **Database constraints:** `PRIMARY KEY (id)` · Exact v2 schema from `spring-modulith-events-jdbc 2.2.0`
- **Application rules:** `EventResubmissionJob` resubmits only `FAILED` rows every 60s; `spring.modulith.events.staleness` (5m threshold / 1m check interval) detects orphaned `PUBLISHED`/`PROCESSING`/`RESUBMITTED` rows and marks them `FAILED`. Limit: a listener still running after 5 minutes is also marked and resubmitted, and then runs in parallel with the original execution; listeners must therefore finish well within that window and be idempotent.
- **Enums:** `status`:
  - `PUBLISHED` — persisted in the transaction and waiting for listener execution
  - `PROCESSING` — currently being executed by a listener
  - `COMPLETED` — finished successfully (`completion_date` set)
  - `FAILED` — failed or marked stale; eligible for `EventResubmissionJob`
  - `RESUBMITTED` — resubmitted for retry
  - `ABANDONED` — dropped after exceeding the abandon policy

#### `webhook_receipt` (`shared`) — immutable

- **Purpose:** Shared idempotency ledger recording every external webhook already processed.
- **Why it exists:** External providers retry webhooks on timeouts; inserting here first prevents duplicate stock deductions or duplicate emails.

| Column | Type | Key | Description |
|---|---|---|---|
| `provider` | `varchar` | `PK` | Provider namespace. |
| `dedup_key` | `varchar` | `PK` | Deterministic event key built by each provider controller. |
| `received_at` | `timestamptz` | — | First-seen timestamp. |

- **Database constraints:** `Composite PK (provider, dedup_key)` · `received_at NOT NULL`
- **Application rules:** On PK conflict (duplicate delivery), the controller responds `200 OK` and ignores the event.
- **Enums:** `provider`:
  - `MERCADO_PAGO` — payment, refund, and chargeback webhooks
  - `RESEND` — email delivery, bounce, and complaint webhooks
  - `MELHOR_ENVIO` — shipping label and tracking webhooks (Milestone 2)
  - `MERCADO_LIVRE` — order, listing, and question webhooks (Milestone 2)

#### `integration_credential` (`shared`)

- **Purpose:** Encrypted OAuth tokens for connected external services (Melhor Envio and Mercado Livre).
- **Why it exists:** Security requirement (AUR-53 / §10): refreshable tokens must never be stored in plaintext.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique credential ID. |
| `provider` | `varchar` | `UK` | Connected integration. |
| `access_token_enc` | `text` | — | AES-256-GCM encrypted OAuth access token. |
| `refresh_token_enc` | `text` | — | AES-256-GCM encrypted OAuth refresh token. |
| `expires_at` | `timestamptz` | — | Access token expiration timestamp for automatic refresh. |
| `last_synced_at` | `timestamptz` | — | Watermark for 5–15 min reconciliation jobs catching missed webhooks. |

- **Database constraints:** `UNIQUE(provider)`
- **Application rules:** Encrypted/decrypted via `SecretCipher` (AES-256-GCM) using environment key (`EncryptionProperties`); tokens are never persisted or logged in plaintext.
- **Enums:** `provider`:
  - `MELHOR_ENVIO` — shipping quotes and labels OAuth
  - `MERCADO_LIVRE` — Mercado Livre listings and orders OAuth (Milestone 2)

#### `email_log` (`notification`) — immutable

- **Purpose:** Immutable record of every transactional email sent by the store.
- **Why it exists:** Backs the admin "Sent emails" screen (AUR-31), tracks Resend delivery/bounce webhooks, and supports manual resends.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique email log identifier. |
| `recipient` | `varchar` | — | Recipient email address. |
| `subject` | `varchar` | — | Email subject line. Null when composing the email fails. |
| `template` | `varchar` | — | Template name (e.g. ORDER_PAID, LOGIN_CODE). |
| `status` | `varchar` | — | Current email delivery state. |
| `provider_id` | `varchar` | `UK` | External message ID returned by Resend for webhook correlation. Null for SMTP delivery. |
| `idempotency_key` | `varchar` | `UK` | Guarantees exactly one email per domain event even on retries. |
| `error_message` | `text` | — | Failure or bounce details when delivery fails. |
| `order_id` | `uuid` | `FK` | Order that triggered the email (`orders(id) ON DELETE RESTRICT`). Null for emails without an order (test, login code). Column and FK are created by F5-1. |

- **Database constraints:** `UNIQUE(idempotency_key)` · `UNIQUE(provider_id)` · `CHECK(status IN (...))` · `FK order_id -> orders(id) ON DELETE RESTRICT` (created by F5-1)
- **Application rules:** Email content is not stored (the row is a log of the send). Manual resend rebuilds the email from current data through the `template`'s composer and inserts a new row preserving the original, with `idempotency_key` `<original>:resend:<n>` (the original counts as attempt 1). Webhook status never goes back: `QUEUED` < `SENT` < `DELIVERED` < (`BOUNCED` | `COMPLAINED` | `FAILED`).
- **Enums:** `status`:
  - `QUEUED` — queued locally before calling the email provider
  - `SENT` — accepted by the provider for dispatch (Resend API or SMTP server)
  - `DELIVERED` — delivery confirmed by recipient mail server via webhook
  - `BOUNCED` — rejected permanently or temporarily by recipient mail server
  - `COMPLAINED` — marked as spam / complaint by the recipient (reported via Resend webhook)
  - `FAILED` — composing or sending the email failed, or Resend's webhook later reported a failure

### Identity & Audit (`identity`)

#### `admin_user` (`identity`) — soft delete

- **Purpose:** Staff accounts for the admin panel (ADMIN, MANAGER, OPERATOR) with strong passwords and mandatory 2FA.
- **Why it exists:** Separate from customer due to Argon2id passwords, RBAC roles, mandatory TOTP 2FA, and last-ADMIN protection.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique admin user ID. |
| `name` | `varchar` | — | Display name shown in the admin UI and history timelines (`NOT NULL`). |
| `email` | `varchar` | `UK` | Admin login email. |
| `password_hash` | `varchar` | — | Argon2id password hash. |
| `role` | `varchar` | — | RBAC role in the admin panel. |
| `totp_secret_enc` | `varchar(512)` | — | AES-256-GCM encrypted TOTP authenticator secret. |
| `recovery_codes` | `jsonb` | — | JSON array of ~8 hashed single-use 2FA recovery codes ({hash, used_at}). |
| `totp_last_used_step` | `bigint` | — | Last accepted 30 s TOTP time step; prevents code replay within the skew window. |
| `active` | `boolean` | — | Soft-delete flag preserving historical audit trails. |

- **Database constraints:** `UNIQUE(email)` · `name NOT NULL` · `CHECK(totp_last_used_step IS NULL OR totp_last_used_step >= 0)` · `CHECK(recovery_codes IS NULL OR jsonb_typeof(recovery_codes) = 'array')`
- **Application rules:** Last active `ADMIN` cannot be deactivated or demoted; `totp_secret_enc` encrypted via `SecretCipher`; the progressive lockout lives in `login_lockout` (`ADMIN_EMAIL`, `ADMIN_IP`, and `ADMIN_2FA`).
- **Implementation note:** implemented in F1-1 (migration `V5__admin_user.sql`) with the base columns, `name`, `email`, `password_hash`, `role`, and `active`; the F1-3 columns and the `ADMIN_2FA` lockout scope were added in `V12__admin_user_2fa.sql`; `OWNER` was migrated to `ADMIN`, and the `MANAGER` role and `admin_user_module` table were added in F1-8 (`V8__admin_role_hierarchy_and_modules.sql`). User management (F1-6) reuses these tables with no new migration: it acquires a `PESSIMISTIC_WRITE` lock ordered by `id` on active `ADMIN` rows when deactivating or demoting an active `ADMIN`, locks the target row without outer joins on mutations (`update`, `deactivate`, `activate`, `resetTwoFactor`) and on login/2FA completion (`lockByEmail`) to serialize session creation and atomic revocation in Spring Session JDBC (`PROPAGATION_REQUIRED` + `flush-mode: immediate`), and records changes in `audit_log`. `email` is `varchar(100)`, stored normalized (lowercase, trimmed), with a database `CHECK`.
- **Enums:** `role`:
  - `ADMIN` — level 3: full access (all modules implicit), manages any role while preserving the last active admin
  - `MANAGER` — level 2: modules granted in `admin_user_module`, manages `OPERATOR` within own modules
  - `OPERATOR` — level 1: operations restricted to modules granted in `admin_user_module`, no user management

#### `admin_user_module` (`identity`)

- **Purpose:** Stores the modules explicitly granted to each `MANAGER` or `OPERATOR` account (granular per-module authorization).
- **Why it exists:** Enforces integrity in the database (`PK`, `FK RESTRICT`, `CHECK`) instead of using `jsonb` or an explosion of fixed roles; `ADMIN` stores zero rows because they implicitly hold every module.

| Column | Type | Key | Description |
|---|---|---|---|
| `admin_user_id` | `uuid` | `PK,FK` | Admin user granted the module. |
| `module` | `varchar(40)` | `PK` | Granted module identifier. |

- **Database constraints:** `Composite PK (admin_user_id, module)` · `FK admin_user_id -> admin_user(id) ON DELETE RESTRICT` · `CHECK(module IN ('CATALOG', 'ORDERS', 'CUSTOMERS', 'COUPONS', 'CONTENT', 'EMAILS', 'AUDIT', 'INTEGRATIONS', 'MERCADO_LIVRE'))`
- **Application rules:** `ADMIN` stores zero rows (implicit access to all modules); `MANAGER` and `OPERATOR` may only hold a subset of the assigning actor's effective modules (`AdminAccessPolicy`).
- **Implementation note:** created in F1-8 (migration `V8__admin_role_hierarchy_and_modules.sql`).
- **Enums:** `module`:
  - `CATALOG` — products, categories, and stock
  - `ORDERS` — orders and shipments
  - `CUSTOMERS` — customers and LGPD
  - `COUPONS` — discount coupons
  - `CONTENT` — banners, blog, and 301 redirects
  - `EMAILS` — sent emails and resend
  - `AUDIT` — audit log and history lookup
  - `INTEGRATIONS` — external connections and integrations
  - `MERCADO_LIVRE` — Mercado Livre channel (listings, orders, questions, and shipments)

#### `audit_log` (`identity`) — append-only

- **Purpose:** Append-only log of every write operation performed under /api/admin/**.
- **Why it exists:** Powers the admin audit screen (AUR-30) showing actor, action, timestamp, and before/after state.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique audit event ID. |
| `admin_user_id` | `uuid` | `FK` | Admin user who performed the action. |
| `action` | `varchar` | — | Operation name (e.g. UPDATE_PRODUCT, CANCEL_ORDER). |
| `entity_type` | `varchar` | — | Target entity type (e.g. Product, Order, Coupon). |
| `entity_id` | `uuid` | — | Target entity ID; NULL when the action has no single record. |
| `before_state` | `jsonb` | — | Serialized state prior to change (NULL on create). |
| `after_state` | `jsonb` | — | Serialized state after change (NULL on removal). |
| `occurred_at` | `timestamptz` | — | Exact UTC timestamp. |

- **Database constraints:** `FK admin_user_id -> admin_user(id) ON DELETE RESTRICT` · `CHECK(action ~ '^[A-Z][A-Z0-9_]*$')` (UPPER_SNAKE_CASE) · nullable `entity_id` · `forbid_update_delete()` triggers (`BEFORE UPDATE OR DELETE ... FOR EACH ROW` and `BEFORE TRUNCATE ... FOR EACH STATEMENT`)

#### `login_lockout` (`identity`)

- **Purpose:** Tracks progressive account and IP lockouts for admin login and email/IP rate limits for customer OTP requests.
- **Why it exists:** Without Redis in MVP, persists brute-force and OTP-spam protection across restarts (AUR-19 / AUR-35). Easily swappable to Redis later behind an interface.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique lockout record ID. |
| `scope_type` | `varchar` | `UK` | Bucket type for lockout or rate limiting. |
| `scope_key` | `varchar` | `UK` | Target value: the real client IP (IPv6 reduced to its /64 block) or the typed email, normalized. |
| `failed_attempts` | `int` | — | Accumulated failures/requests in the active window. |
| `locked_until` | `timestamptz` | — | Lockout expiration timestamp. |
| `window_started_at` | `timestamptz` | — | Start of the counting window for automatic reset. |

- **Database constraints:** `UNIQUE(scope_type, scope_key)` · `CHECK(failed_attempts >= 0)`
- **Enums:** `scope_type`:
  - `ADMIN_EMAIL` — progressive account lockout for admin login, by typed email, whether or not the account exists (AUR-19)
  - `ADMIN_IP` — progressive IP lockout for admin login (AUR-19)
  - `OTP_IP` — customer OTP request rate limit per IP (AUR-35)
  - `OTP_EMAIL` — customer OTP request/resend rate limit per email address (AUR-35)
- **Application rules:** the account locks on the 5th consecutive failure and the IP on the 20th failure within 1 h; the lock starts at 1 min and doubles on each further failure, up to 1 h. A correct password clears the account count. An attempt refused during a lock does not count as a failure, neither for the account nor for the IP. The count expires 24 h (account) or 1 h (IP) after the window start or the end of the last lock, whichever is later. Records untouched for more than 2 days are deleted.
- **Implementation note:** created in F1-2 (migration `V7__login_lockout.sql`) with the `ADMIN_EMAIL` and `ADMIN_IP` scopes; the OTP scopes arrive in the AUR-35 migration. The account count lives here, not in `admin_user`, so the response is the same when the email does not exist.

#### `spring_session` (`identity`)

- **Purpose:** Server-side authenticated sessions for admins and customers (official Spring Session JDBC tables).
- **Why it exists:** Chosen over JWT (§10) so logout and account lockouts take effect immediately and tokens are never readable by JS.

| Column | Type | Key | Description |
|---|---|---|---|
| `primary_id` | `char(36)` | `PK` | Internal Spring Session primary key. |
| `session_id` | `char(36)` | `UK` | Opaque session identifier stored in the HttpOnly cookie. |
| `expiry_time` | `bigint` | — | Session expiration epoch timestamp (ms). |
| `principal_name` | `varchar` | — | Authenticated principal identifier for session revocation. |

- **Database constraints:** Official Spring Session JDBC PostgreSQL schema (`+ SPRING_SESSION_ATTRIBUTES`)
- **Implementation note:** created by migration `V6__spring_session.sql`, copied literally from the official schema. `SPRING_SESSION_ATTRIBUTES` keeps its FK with `ON DELETE CASCADE`, an exception to the `RESTRICT` rule (decision D3): sessions are temporary data and Spring Session deletes only the session row. `ForeignKeyPolicyIT` exempts only `spring_session_attributes_fk`.


---

## 5. Architectural decisions recorded in AUR-82

1. **Store × Mercado Livre stock (no safety buffer):** `stock` has a 1:1 link to `product_variant` with database-enforced `stock_quantity >= 0`, `reserved_quantity >= 0`, and `reserved_quantity <= stock_quantity` (spec §7.2.1), paired with the append-only `stock_movement` ledger. We proceed **without** a safety buffer: concurrency is handled by migration constraints plus atomic conditional updates/optimistic locking; optionally, `low_stock_threshold` notifies the merchant to restock when available inventory drops low. External sync with Mercado Livre (Milestone 2) uses **real-time webhooks (primary)** + a **lightweight 5–15 min reconciliation job** via `last_synced_at`. Other marketplaces are deferred to later releases. *(Keep spec §7.1 / §16 item 6 aligned as F2-7 is implemented.)*
2. **Unpaid Pix & concurrency:** short-lived stock reservation (`payment.expires_at < orders.expires_at`, enforced in the application layer), confirming payment status with Mercado Pago before canceling on timeout. Simultaneous checkouts are serialized via **atomic conditional updates in QueryDSL** (`SET reserved_quantity = reserved_quantity + :q WHERE (stock_quantity - reserved_quantity) >= :q`) rather than relying solely on `@Version`.
3. **Category hierarchy & `display_order`:** N-level hierarchy comes solely from `category.parent_id -> category.id` (`CHECK (parent_id <> id)`), ordered in menus via `display_order`. Since stores have ~20–200 categories, active rows are loaded in 1 query and the tree/descendants are resolved in memory without recursive SQL. `product_category` (N:N) exists solely for optional extra categories.
4. **Per-CPF/CNPJ coupon cap without `coupon_usage`:** promoting `customer_document` and `customer_email` out of order JSONB snapshots into indexed columns on `orders` removes the need for a `coupon_usage` table and avoids joins on common searches.
5. **LGPD without breaking `UNIQUE`:** `customer.document` and `customer.email` use partial unique indexes (`WHERE anonymized_at IS NULL`) plus a `CHECK` requiring both while not anonymized.
6. **2FA recovery codes without `admin_recovery_code`:** the ~8 hashed single-use recovery codes live inside `admin_user.recovery_codes` (`jsonb`).
7. **Multi-provider deduplication via `webhook_receipt`:** a single table `PK (provider, dedup_key)` in `shared` covers Mercado Pago, Resend, Melhor Envio, and Mercado Livre (additional marketplaces are deferred to later releases). Each controller builds its own `dedup_key` (e.g. native `event_id` for MP/Resend, `topic:order_id:status` for ML).
8. **Login lockouts without Redis (`login_lockout`):** persists progressive admin account and IP lockouts (`AUR-19`) and customer OTP rate limits (`AUR-35`) in PostgreSQL behind an interface, making a future Redis swap trivial.
9. **Installments & partial refunds on `payment`:** `installments` (`smallint`, default `1`) is stored for display only (never an installments table); `refunded_amount` (`numeric(12,2)`, default `0`) supports partial and full refunds (`AUR-66`).
10. **Anonymous cart × passwordless customer:** browsing visitors get a `cart` with `customer_id = NULL` and an `anonymous_token` in an `HttpOnly` cookie; checkout creates or reuses a passwordless `customer` by CPF/CNPJ without leaking prior profile data, and logging in later via 6-digit email OTP merges both carts by summing SKU quantities.
11. **Role hierarchy and assignable modules (`admin_user_module`, AUR-85):** removes the redundant `OWNER` role and adopts a strict hierarchy `ADMIN > MANAGER > OPERATOR` (with bootstrap and last-active `ADMIN` protection), separating **who manages whom** (`AdminRole`) from **what they access** (`AdminModule`). Grants for `MANAGER` and `OPERATOR` live in the normalized `admin_user_module` table with `PK (admin_user_id, module)`, `FK ON DELETE RESTRICT`, and `CHECK`, avoiding unvalidated `jsonb` and enforcing anti-escalation delegation via `AdminAccessPolicy`.
