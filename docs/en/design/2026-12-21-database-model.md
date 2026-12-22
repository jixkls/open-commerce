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
| **Operational history** | **Append-only** tables guarded by `forbid_update_delete()` trigger | `V4__append_only_guard.sql` + `AppendOnlyGuardIT` |
| **Async events** | `event_publication` (Modulith v2) with scheduled resubmission (no broker) | `V3__event_publication.sql` + `EventPublicationIT` |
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
    product_variant ||--|| stock_placeholder : "sku (TBD)"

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

    admin_user ||--o{ audit_log : "append-only"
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
    READY_TO_SHIP --> SHIPPED : Dispatched with tracking
    SHIPPED --> DELIVERED : Delivered
    CANCELED --> [*]
    REFUNDED --> [*]
    DELIVERED --> [*]
```

---

## 4. Complete table catalog (27 entities)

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

- **Constraints:** `UNIQUE(slug)` · `CHECK(parent_id <> id)` · `CHECK(display_order >= 0)` · `FK parent_id -> category(id) RESTRICT` · `Cannot deactivate while active products exist`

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
| `status` | `varchar` | — | Lifecycle state: DRAFT, ACTIVE or ARCHIVED. |
| `seo_title` | `varchar` | — | Custom search engine / Open Graph title. |
| `seo_description` | `varchar` | — | Short SEO summary. |
| `ncm` | `varchar` | — | Brazilian NCM tax code (optional in MVP; used by Milestone 2 NF-e). |
| `origin_code` | `varchar` | — | Merchandise origin code (e.g. 0 = domestic) for NF-e. |
| `default_cfop` | `varchar` | — | Default CFOP provided by the store accountant (optional in MVP). |
| `cst_csosn` | `varchar` | — | CST/CSOSN tax classification code (optional in MVP). |
| `c_class_trib` | `varchar` | — | IBS/CBS tax reform classification code (optional in MVP). |

- **Constraints:** `main_category_id NOT NULL (RESTRICT)` · `UNIQUE(slug)` · `Activation requires >=1 active variant with price, image, weight and dimensions`
- **Enums:** status: DRAFT, ACTIVE, ARCHIVED

#### `product_category` (`catalog`)

- **Purpose:** Join table linking a product to optional extra categories (e.g. Sale, Best Sellers).
- **Why it exists:** Not used for hierarchy (parent_id handles that); only supports optional extra categories (§7.2.1).

| Column | Type | Key | Description |
|---|---|---|---|
| `product_id` | `uuid` | `PK,FK` | Product ID. |
| `category_id` | `uuid` | `PK,FK` | Extra category ID. |

- **Constraints:** `Composite PK (product_id, category_id)` · `FKs ON DELETE RESTRICT`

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

- **Constraints:** `FK product_id RESTRICT` · `CHECK(display_order >= 0)`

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

- **Constraints:** `UNIQUE(sku)` · `CHECK(price >= 0)` · `FK product_id RESTRICT`

#### `stock (placeholder)` (`catalog`) — awaits spreadsheet, append-only

- **Purpose:** Placeholder for stock schema (finalized after reviewing the merchant spreadsheet). Tracks SKU balance, Pix reservations and marketplace buffer.
- **Why it exists:** Decouples stock by SKU so Store and external marketplaces can share inventory with safety-buffer protection.

| Column | Type | Key | Description |
|---|---|---|---|
| `sku` | `varchar` | `UK` | Unique SKU linking stock to variants and marketplace listings. |
| `stock_quantity` | `int` | — | Physical on-hand units for this SKU. |
| `reserved_quantity` | `int` | — | Units temporarily held by unpaid Pix orders. |
| `safety_buffer` | `int` | — | Threshold below which marketplace listings are zeroed to protect seller reputation. |

- **Constraints:** `To be finalized after spreadsheet (+ append-only stock_movement)` · `Atomic conditional update via QueryDSL` · `History guarded by forbid_update_delete()`
- **Enums:** Planned movements: SALE, RESERVE, RELEASE, RETURN, LOSS, ADJUSTMENT, EXTERNAL_SALE

### Marketing & Content (`marketing`, `content`)

#### `coupon` (`marketing`) — Envers `_aud`, soft delete

- **Purpose:** Promotional discount coupons (percentage, fixed amount, or free shipping) managed in admin.
- **Why it exists:** Enforces validity windows, minimum order totals, global usage caps, and per-CPF/CNPJ limits.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique coupon identifier. |
| `code` | `varchar` | `UK` | Coupon code entered by customers at checkout. |
| `discount_type` | `varchar` | — | PERCENTAGE, FIXED or FREE_SHIPPING. |
| `discount_value` | `numeric(12,2)` | — | Discount amount or percentage (0 for free shipping). |
| `min_order_amount` | `numeric(12,2)` | — | Optional minimum subtotal required to apply the coupon. |
| `max_uses_total` | `int` | — | Global maximum number of redemptions across the store. |
| `max_uses_per_customer` | `int` | — | Per-CPF/CNPJ usage cap (checked against orders.customer_document). |
| `current_uses` | `int` | — | Total redemptions consumed so far. |
| `starts_at` | `timestamptz` | — | Timestamp when the coupon becomes active. |
| `ends_at` | `timestamptz` | — | Expiration timestamp. |
| `active` | `boolean` | — | Soft-delete flag to disable a coupon immediately. |

- **Constraints:** `UNIQUE(code)` · `CHECK(discount_value >= 0)` · `CHECK(current_uses >= 0)`
- **Enums:** discount_type: PERCENTAGE, FIXED, FREE_SHIPPING

#### `banner` (`marketing`) — Envers `_aud`, soft delete

- **Purpose:** Scheduled promotional banners displayed on the storefront.
- **Why it exists:** Lets merchants run seasonal campaigns without requiring frontend code deploys (AUR-54).

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique banner identifier. |
| `title` | `varchar` | — | Internal banner title and accessible alt text. |
| `position` | `varchar` | — | Target storefront slot (e.g. HERO, SECONDARY). |
| `storage_key` | `varchar` | — | Relative image path in local disk / R2 (no hardcoded domain). |
| `target_url` | `varchar` | — | Optional destination link on click. |
| `starts_at` | `timestamptz` | — | Scheduled display start time. |
| `ends_at` | `timestamptz` | — | Scheduled display end time. |
| `active` | `boolean` | — | Soft-delete flag; hides from storefront while keeping admin record. |

- **Constraints:** `Public API returns only active banners within starts_at..ends_at`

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
| `status` | `varchar` | — | DRAFT, SCHEDULED, PUBLISHED or ARCHIVED. |
| `published_at` | `timestamptz` | — | Publish timestamp; future dates stay hidden until reached. |

- **Constraints:** `UNIQUE(slug)`
- **Enums:** status: DRAFT, SCHEDULED, PUBLISHED, ARCHIVED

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

- **Constraints:** `UNIQUE(source_path)` · `CHECK(hit_count >= 0)` · `target_path starts with / and never //`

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

- **Constraints:** `UNIQUE(document) WHERE anonymized_at IS NULL` · `UNIQUE(email) WHERE anonymized_at IS NULL` · `CHECK(anonymized_at IS NOT NULL OR (document IS NOT NULL AND email IS NOT NULL))`
- **Enums:** person_type: PF (CPF), PJ (numeric or alphanumeric CNPJ)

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

- **Constraints:** `FK customer_id RESTRICT`

#### `cart` (`cart`)

- **Purpose:** Server-side shopping cart supporting both anonymous visitors and logged-in customers.
- **Why it exists:** Allows adding items before login via HttpOnly cookie and seamlessly merges carts upon identification.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique cart identifier. |
| `customer_id` | `uuid` | `FK` | Owning customer ID; NULL while browsing anonymously. |
| `anonymous_token` | `varchar` | `UK` | Random token stored in an HttpOnly cookie for anonymous sessions. |
| `expires_at` | `timestamptz` | — | Expiration timestamp for cleaning up abandoned carts. |

- **Constraints:** `UNIQUE(anonymous_token)` · `FK customer_id RESTRICT (nullable)`

#### `cart_item` (`cart`)

- **Purpose:** Line items inside a shopping cart.
- **Why it exists:** Enforces catalog FK integrity and prevents duplicate rows for the same SKU during cart merges.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique cart line identifier. |
| `cart_id` | `uuid` | `FK` | Parent cart ID. |
| `variant_id` | `uuid` | `FK` | Selected SKU variant ID. |
| `quantity` | `int` | — | Requested quantity (> 0). |

- **Constraints:** `UNIQUE(cart_id, variant_id)` · `CHECK(quantity > 0)` · `FKs RESTRICT`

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

- **Constraints:** `10 min TTL` · `Single use` · `Locks after 5 failed attempts`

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

- **Constraints:** `CHECK(unit_price >= 0)` · `CHECK(quantity > 0)` · `FKs RESTRICT`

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

- **Constraints:** `Trigger forbid_update_delete()` · `FK order_id RESTRICT`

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
| `expires_at` | `timestamptz` | — | Payment expiration deadline (always later than payment.expires_at). |

- **Constraints:** `UNIQUE(order_number)` · `UNIQUE(idempotency_key)` · `INDEX(coupon_id, customer_document)` · `CHECK(subtotal, total >= 0)` · `expires_at > payment.expires_at`
- **Enums:** status: PENDING_PAYMENT, PAID, INVOICED (M2), READY_TO_SHIP, SHIPPED, DELIVERED, CANCELED, REFUNDED

#### `payment` (`payment`) — immutable

- **Purpose:** Each Mercado Pago payment transaction (Pix or Credit Card) associated with an order.
- **Why it exists:** Supports payment retries, displays card installments without calling MP, and tracks partial/full refunds.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique internal payment ID. |
| `order_id` | `uuid` | `FK` | Target order ID. |
| `provider` | `varchar` | — | Gateway adapter (MERCADO_PAGO or FAKE in dev/CI). |
| `provider_payment_id` | `varchar` | `UK` | External transaction ID from Mercado Pago. |
| `method` | `varchar` | — | PIX or CREDIT_CARD. |
| `installments` | `smallint` | — | Card installment count (1 for Pix/single payment). Display-only; MP handles billing. |
| `status` | `varchar` | — | PENDING, APPROVED, REJECTED, CANCELED, REFUNDED or CHARGEBACK. |
| `amount` | `numeric(12,2)` | — | Server-computed charge amount. |
| `refunded_amount` | `numeric(12,2)` | — | Cumulative refunded amount (supports partial and full refunds). |
| `expires_at` | `timestamptz` | — | Pix QR expiration (always earlier than orders.expires_at). |

- **Constraints:** `UNIQUE(provider_payment_id)` · `CHECK(amount >= 0)` · `CHECK(refunded_amount >= 0 AND refunded_amount <= amount)` · `CHECK(installments >= 1)`
- **Enums:** method: PIX, CREDIT_CARD · status: PENDING, APPROVED, REJECTED, CANCELED, REFUNDED, CHARGEBACK

#### `payment_status_history` (`payment`) — append-only

- **Purpose:** Append-only log of payment status transitions.
- **Why it exists:** Records whether each change came from webhook, API polling, or admin action without losing prior states.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique history row ID. |
| `payment_id` | `uuid` | `FK` | Target payment ID. |
| `previous_status` | `varchar` | — | Prior payment status (NULL on creation). |
| `new_status` | `varchar` | — | New payment status. |
| `source` | `varchar` | — | Origin: WEBHOOK, POLLING or ADMIN. |
| `occurred_at` | `timestamptz` | — | Exact UTC timestamp. |

- **Constraints:** `Trigger forbid_update_delete()` · `FK payment_id RESTRICT`
- **Enums:** source: WEBHOOK, POLLING, ADMIN

#### `payment_method_config` (`payment`) — Envers `_aud`

- **Purpose:** Configurable discount per payment method (e.g. Pix %), off by default and editable by OWNER/ADMIN.
- **Why it exists:** Required by AUR-64 so merchants can toggle payment-method discounts without code deploys, with full Envers audit.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique configuration row ID. |
| `method` | `varchar` | `UK` | Payment method (PIX or CREDIT_CARD). |
| `discount_percent` | `numeric(5,2)` | — | Percentage discount (0.00–100.00). |
| `enabled` | `boolean` | — | Feature toggle (false by default). |

- **Constraints:** `UNIQUE(method)` · `CHECK(discount_percent >= 0 AND discount_percent <= 100)`
- **Enums:** method: PIX, CREDIT_CARD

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
| `status` | `varchar` | — | PENDING, READY_TO_SHIP, SHIPPED or DELIVERED. |
| `quoted_price` | `numeric(12,2)` | — | Quoted shipping fee at checkout. |
| `estimated_days` | `int` | — | Estimated business days shown to the customer. |

- **Constraints:** `destination_zip_code NOT NULL` · `CHECK(quoted_price >= 0)` · `FK order_id RESTRICT`
- **Enums:** status: PENDING, READY_TO_SHIP, SHIPPED, DELIVERED

#### `shipment_event` (`shipping`) — append-only

- **Purpose:** Append-only timeline of dispatch, transit, and delivery updates.
- **Why it exists:** Displays complete shipment tracking history on order pages and in admin without overwriting past milestones.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique tracking event ID. |
| `shipment_id` | `uuid` | `FK` | Parent shipment ID. |
| `status` | `varchar` | — | Status recorded at this milestone. |
| `description` | `varchar` | — | Human-readable tracking update. |
| `actor` | `varchar` | — | Admin email (MVP) or carrier webhook (M2). |
| `occurred_at` | `timestamptz` | — | Exact UTC timestamp. |

- **Constraints:** `Trigger forbid_update_delete()` · `FK shipment_id RESTRICT`

### Shared Infrastructure (`shared`, `notification`)

#### `audit_revision` (`shared`) — immutable

- **Purpose:** Hibernate Envers revision header created on every committed edit to audited master data.
- **Why it exists:** Powers the generic "Change history" component across all admin CRUD screens (AUR-30).

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `bigint` | `PK` | Sequential revision number referenced by all *_aud tables. |
| `revision_timestamp` | `bigint` | — | Epoch millisecond timestamp required by Envers. |
| `changed_by` | `varchar(100)` | — | Actor responsible for the edit (admin email or "system"). |

- **Constraints:** `GENERATED ALWAYS AS IDENTITY` · `changed_by via CurrentActorProvider`

#### `event_publication` (`shared`)

- **Purpose:** PostgreSQL-backed transactional outbox for Spring Modulith domain events (replaces RabbitMQ/Kafka).
- **Why it exists:** Persists events inside the business transaction; failed listeners are retried automatically every minute so no email or reaction is lost.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique event publication ID. |
| `publication_date` | `timestamptz` | — | When the event was recorded in the transaction. |
| `listener_id` | `varchar` | — | Target module listener method identifier. |
| `event_type` | `varchar` | — | Fully qualified event class name. |
| `serialized_event` | `text` | — | JSON payload passed to the asynchronous listener. |
| `completion_date` | `timestamptz` | — | When the listener completed (NULL while pending or failed). |
| `status` | `varchar` | — | PUBLISHED, PROCESSING, COMPLETED, FAILED or RESUBMITTED. |

- **Constraints:** `Exact v2 schema from spring-modulith-events-jdbc 2.2.0` · `Scheduled resubmission every 60s`
- **Enums:** status: PUBLISHED, PROCESSING, COMPLETED, FAILED, RESUBMITTED

#### `webhook_receipt` (`shared`) — immutable

- **Purpose:** Shared idempotency ledger recording every external webhook already processed.
- **Why it exists:** External providers retry webhooks on timeouts; inserting here first prevents duplicate stock deductions or duplicate emails.

| Column | Type | Key | Description |
|---|---|---|---|
| `provider` | `varchar` | `PK` | Provider namespace (MERCADO_PAGO, RESEND, MERCADO_LIVRE, SHOPEE, MAGALU). |
| `dedup_key` | `varchar` | `PK` | Deterministic event key built by each provider controller. |
| `received_at` | `timestamptz` | — | First-seen timestamp. |

- **Constraints:** `Composite PK (provider, dedup_key)` · `PK conflict => 200 OK no-op`
- **Enums:** provider: MERCADO_PAGO, RESEND, MELHOR_ENVIO, MERCADO_LIVRE, SHOPEE, MAGALU

#### `integration_credential` (`shared`)

- **Purpose:** Encrypted OAuth tokens for connected external services (Melhor Envio now; marketplaces in Milestone 2).
- **Why it exists:** Security requirement (AUR-53 / §10): refreshable tokens must never be stored in plaintext.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique credential ID. |
| `provider` | `varchar` | `UK` | Connected integration (MELHOR_ENVIO, MERCADO_LIVRE, SHOPEE, MAGALU). |
| `access_token_enc` | `text` | — | AES-256-GCM encrypted OAuth access token. |
| `refresh_token_enc` | `text` | — | AES-256-GCM encrypted OAuth refresh token. |
| `expires_at` | `timestamptz` | — | Access token expiration timestamp for automatic refresh. |
| `last_synced_at` | `timestamptz` | — | Watermark for 5–15 min reconciliation jobs catching missed webhooks. |

- **Constraints:** `UNIQUE(provider)` · `Tokens encrypted via SecretCipher (AES-256-GCM)`
- **Enums:** provider: MELHOR_ENVIO, MERCADO_LIVRE, SHOPEE, MAGALU

#### `email_log` (`notification`) — immutable

- **Purpose:** Immutable record of every transactional email sent by the store.
- **Why it exists:** Backs the admin "Sent emails" screen (AUR-31), tracks Resend delivery/bounce webhooks, and supports manual resends.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique email log identifier. |
| `recipient` | `varchar` | — | Recipient email address. |
| `subject` | `varchar` | — | Email subject line. |
| `template` | `varchar` | — | Template name (e.g. ORDER_PAID, LOGIN_CODE). |
| `status` | `varchar` | — | QUEUED, SENT, DELIVERED, BOUNCED, COMPLAINED or FAILED. |
| `provider_id` | `varchar` | — | External message ID returned by Resend for webhook correlation. |
| `idempotency_key` | `varchar` | `UK` | Guarantees exactly one email per domain event even on retries. |
| `error_message` | `text` | — | Failure or bounce details when delivery fails. |

- **Constraints:** `UNIQUE(idempotency_key)` · `Manual resend inserts a new row while preserving the original`
- **Enums:** status: QUEUED, SENT, DELIVERED, BOUNCED, COMPLAINED, FAILED

### Identity & Audit (`identity`)

#### `admin_user` (`identity`) — soft delete

- **Purpose:** Staff accounts for the admin panel (OWNER, ADMIN, OPERATOR) with strong passwords and mandatory 2FA.
- **Why it exists:** Separate from customer due to Argon2id passwords, RBAC roles, mandatory TOTP 2FA, and last-OWNER protection.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique admin user ID. |
| `email` | `varchar` | `UK` | Admin login email. |
| `password_hash` | `varchar` | — | Argon2id password hash. |
| `role` | `varchar` | — | RBAC role: OWNER, ADMIN or OPERATOR. |
| `totp_secret_enc` | `varchar` | — | AES-256-GCM encrypted TOTP authenticator secret. |
| `recovery_codes` | `jsonb` | — | JSON array of ~8 hashed single-use 2FA recovery codes ({hash, used_at}). |
| `failed_attempts` | `int` | — | Consecutive failed login count for account lockout. |
| `locked_until` | `timestamptz` | — | Account lock expiration after 5 failures (1m doubling up to 1h). |
| `active` | `boolean` | — | Soft-delete flag preserving historical audit trails. |

- **Constraints:** `UNIQUE(email)` · `Last active OWNER cannot be deactivated` · `totp_secret_enc encrypted via SecretCipher`
- **Enums:** role: OWNER, ADMIN, OPERATOR

#### `audit_log` (`identity`) — append-only

- **Purpose:** Append-only log of every write operation performed under /api/admin/**.
- **Why it exists:** Powers the admin audit screen (AUR-30) showing actor, action, timestamp, and before/after state.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique audit event ID. |
| `admin_user_id` | `uuid` | `FK` | Admin user who performed the action. |
| `action` | `varchar` | — | Operation name (e.g. UPDATE_PRODUCT, CANCEL_ORDER). |
| `entity_type` | `varchar` | — | Target entity type (e.g. Product, Order, Coupon). |
| `entity_id` | `uuid` | — | Target entity ID. |
| `before_state` | `jsonb` | — | Serialized state prior to change (NULL on create). |
| `after_state` | `jsonb` | — | Serialized state after change. |
| `occurred_at` | `timestamptz` | — | Exact UTC timestamp. |

- **Constraints:** `Trigger forbid_update_delete()` · `FK admin_user_id RESTRICT`

#### `login_lockout` (`identity`)

- **Purpose:** Tracks progressive IP lockouts for admin login and email/IP rate limits for customer OTP requests.
- **Why it exists:** Without Redis in MVP, persists brute-force and OTP-spam protection across restarts (AUR-19 / AUR-35). Easily swappable to Redis later behind an interface.

| Column | Type | Key | Description |
|---|---|---|---|
| `id` | `uuid` | `PK` | Unique lockout record ID. |
| `scope_type` | `varchar` | `UK` | Bucket type: ADMIN_IP, OTP_IP or OTP_EMAIL. |
| `scope_key` | `varchar` | `UK` | Target value (trusted client IP or email address). |
| `failed_attempts` | `int` | — | Accumulated failures/requests in the active window. |
| `locked_until` | `timestamptz` | — | Lockout expiration timestamp. |
| `window_started_at` | `timestamptz` | — | Start of the counting window for automatic reset. |

- **Constraints:** `UNIQUE(scope_type, scope_key)` · `CHECK(failed_attempts >= 0)`
- **Enums:** scope_type: ADMIN_IP, OTP_IP, OTP_EMAIL

#### `spring_session` (`identity`)

- **Purpose:** Server-side authenticated sessions for admins and customers (official Spring Session JDBC tables).
- **Why it exists:** Chosen over JWT (§10) so logout and account lockouts take effect immediately and tokens are never readable by JS.

| Column | Type | Key | Description |
|---|---|---|---|
| `primary_id` | `char(36)` | `PK` | Internal Spring Session primary key. |
| `session_id` | `char(36)` | `UK` | Opaque session identifier stored in the HttpOnly cookie. |
| `expiry_time` | `bigint` | — | Session expiration epoch timestamp (ms). |
| `principal_name` | `varchar` | — | Authenticated principal identifier for session revocation. |

- **Constraints:** `Official Spring Session JDBC PostgreSQL schema (+ SPRING_SESSION_ATTRIBUTES)`


---

## 5. Architectural decisions recorded in AUR-82

1. **Store × Marketplaces stock (awaits spreadsheet):** chosen direction is **Architecture B (Shared SKU pool + Safety buffer)** — a SKU-decoupled `stock` table finalized after reviewing the merchant inventory spreadsheet. External sync uses **real-time webhooks (primary)** + a **lightweight 5–15 min reconciliation job** via `last_synced_at` (never 1s polling, which triggers HTTP 429). When available units drop to `<= safety_buffer`, marketplace listings (ML/Shopee/Magalu) are zeroed while keeping the last unit exclusively on the Store to protect seller reputation. *(Spec §7.1 / §16 item 6 will be formally updated once the stock table is finalized.)*
2. **Unpaid Pix & concurrency:** short-lived stock reservation (`payment.expires_at < orders.expires_at`), confirming payment status with Mercado Pago before canceling on timeout. Simultaneous checkouts are serialized via **atomic conditional updates in QueryDSL** (`SET reserved = reserved + :q WHERE (stock - reserved) >= :q`) rather than relying solely on `@Version`.
3. **Category hierarchy & `display_order`:** N-level hierarchy comes solely from `category.parent_id -> category.id` (`CHECK (parent_id <> id)`), ordered in menus via `display_order`. Since stores have ~20–200 categories, active rows are loaded in 1 query and the tree/descendants are resolved in memory without recursive SQL. `product_category` (N:N) exists solely for optional extra categories.
4. **Per-CPF/CNPJ coupon cap without `coupon_usage`:** promoting `customer_document` and `customer_email` out of order JSONB snapshots into indexed columns on `orders` removes the need for a `coupon_usage` table and avoids joins on common searches.
5. **LGPD without breaking `UNIQUE`:** `customer.document` and `customer.email` use partial unique indexes (`WHERE anonymized_at IS NULL`) plus a `CHECK` requiring both while not anonymized.
6. **2FA recovery codes without `admin_recovery_code`:** the ~8 hashed single-use recovery codes live inside `admin_user.recovery_codes` (`jsonb`).
7. **Multi-provider deduplication via `webhook_receipt`:** a single table `PK (provider, dedup_key)` in `shared` covers Mercado Pago, Resend, Mercado Livre, Shopee, and Magalu. Each controller builds its own `dedup_key` (native `event_id` for MP/Resend, `code:order_sn:status:update_time` for Shopee, `topic:order_id:status` for Magalu).
8. **IP lockouts without Redis (`login_lockout`):** persists progressive admin IP lockouts (`AUR-19`) and customer OTP rate limits (`AUR-35`) in PostgreSQL behind an interface, making a future Redis swap trivial.
9. **Installments & partial refunds on `payment`:** `installments` (`smallint`, default `1`) is stored for display only (never an installments table); `refunded_amount` (`numeric(12,2)`, default `0`) supports partial and full refunds (`AUR-66`).
10. **Anonymous cart × passwordless customer:** browsing visitors get a `cart` with `customer_id = NULL` and an `anonymous_token` in an `HttpOnly` cookie; checkout creates or reuses a passwordless `customer` by CPF/CNPJ without leaking prior profile data, and logging in later via 6-digit email OTP merges both carts by summing SKU quantities.
