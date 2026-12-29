CREATE TABLE product (
    id               uuid PRIMARY KEY,
    created_at       timestamptz NOT NULL,
    updated_at       timestamptz NOT NULL,
    version          bigint NOT NULL,
    main_category_id uuid NOT NULL REFERENCES category (id) ON DELETE RESTRICT,
    name             varchar(255) NOT NULL,
    slug             varchar(255) NOT NULL,
    description_html text,
    status           varchar(20) NOT NULL DEFAULT 'DRAFT',
    seo_title        varchar(255),
    seo_description  varchar(500),
    ncm              varchar(8),
    origin_code      varchar(1),
    default_cfop     varchar(4),
    cst_csosn        varchar(3),
    c_class_trib     varchar(20),
    CONSTRAINT product_slug_uk UNIQUE (slug),
    CONSTRAINT product_status_ck CHECK (status IN ('DRAFT', 'ACTIVE', 'ARCHIVED')),
    CONSTRAINT product_ncm_ck CHECK (ncm IS NULL OR ncm ~ '^[0-9]{8}$'),
    CONSTRAINT product_origin_code_ck CHECK (origin_code IS NULL OR origin_code ~ '^[0-8]$'),
    CONSTRAINT product_default_cfop_ck CHECK (default_cfop IS NULL OR default_cfop ~ '^[123567][0-9]{3}$'),
    CONSTRAINT product_cst_csosn_ck CHECK (cst_csosn IS NULL OR cst_csosn ~ '^([0-9]{2}|[0-9]{3})$'),
    CONSTRAINT product_c_class_trib_ck CHECK (c_class_trib IS NULL OR c_class_trib ~ '^[0-9]{6}$')
);

CREATE INDEX product_main_category_id_idx ON product (main_category_id);
CREATE INDEX product_status_idx ON product (status);

CREATE TABLE product_aud (
    id               uuid NOT NULL,
    rev              bigint NOT NULL REFERENCES audit_revision (id) ON DELETE RESTRICT,
    revtype          smallint NOT NULL,
    main_category_id uuid,
    name             varchar(255),
    slug             varchar(255),
    description_html text,
    status           varchar(20),
    seo_title        varchar(255),
    seo_description  varchar(500),
    ncm              varchar(8),
    origin_code      varchar(1),
    default_cfop     varchar(4),
    cst_csosn        varchar(3),
    c_class_trib     varchar(20),
    PRIMARY KEY (id, rev)
);

CREATE TRIGGER product_aud_append_only
    BEFORE UPDATE OR DELETE ON product_aud
    FOR EACH ROW EXECUTE FUNCTION forbid_update_delete();

CREATE TRIGGER product_aud_append_only_truncate
    BEFORE TRUNCATE ON product_aud
    FOR EACH STATEMENT EXECUTE FUNCTION forbid_update_delete();

CREATE TABLE product_category (
    product_id  uuid NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    category_id uuid NOT NULL REFERENCES category (id) ON DELETE RESTRICT,
    PRIMARY KEY (product_id, category_id)
);

CREATE INDEX product_category_category_id_idx ON product_category (category_id);

CREATE TABLE product_category_aud (
    rev         bigint NOT NULL REFERENCES audit_revision (id) ON DELETE RESTRICT,
    product_id  uuid NOT NULL,
    category_id uuid NOT NULL,
    revtype     smallint NOT NULL,
    PRIMARY KEY (rev, product_id, category_id)
);

CREATE TRIGGER product_category_aud_append_only
    BEFORE UPDATE OR DELETE ON product_category_aud
    FOR EACH ROW EXECUTE FUNCTION forbid_update_delete();

CREATE TRIGGER product_category_aud_append_only_truncate
    BEFORE TRUNCATE ON product_category_aud
    FOR EACH STATEMENT EXECUTE FUNCTION forbid_update_delete();

CREATE TABLE product_variant (
    id               uuid PRIMARY KEY,
    created_at       timestamptz NOT NULL,
    updated_at       timestamptz NOT NULL,
    version          bigint NOT NULL,
    product_id       uuid NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    sku              varchar(100) NOT NULL,
    gtin             varchar(14),
    option_values    jsonb NOT NULL DEFAULT '{}'::jsonb,
    price            numeric(12,2),
    compare_at_price numeric(12,2),
    weight_grams     integer,
    height_cm        integer,
    width_cm         integer,
    length_cm        integer,
    active           boolean NOT NULL DEFAULT true,
    CONSTRAINT product_variant_sku_uk UNIQUE (sku),
    CONSTRAINT product_variant_price_ck CHECK (price IS NULL OR price >= 0),
    CONSTRAINT product_variant_compare_at_price_ck CHECK (compare_at_price IS NULL OR compare_at_price >= 0),
    CONSTRAINT product_variant_weight_grams_ck CHECK (weight_grams IS NULL OR weight_grams > 0),
    CONSTRAINT product_variant_height_cm_ck CHECK (height_cm IS NULL OR height_cm > 0),
    CONSTRAINT product_variant_width_cm_ck CHECK (width_cm IS NULL OR width_cm > 0),
    CONSTRAINT product_variant_length_cm_ck CHECK (length_cm IS NULL OR length_cm > 0),
    CONSTRAINT product_variant_gtin_ck CHECK (gtin IS NULL OR gtin ~ '^([0-9]{8}|[0-9]{12}|[0-9]{13}|[0-9]{14})$')
);

CREATE INDEX product_variant_product_id_idx ON product_variant (product_id);

CREATE TABLE product_variant_aud (
    id               uuid NOT NULL,
    rev              bigint NOT NULL REFERENCES audit_revision (id) ON DELETE RESTRICT,
    revtype          smallint NOT NULL,
    product_id       uuid,
    sku              varchar(100),
    gtin             varchar(14),
    option_values    jsonb,
    price            numeric(12,2),
    compare_at_price numeric(12,2),
    weight_grams     integer,
    height_cm        integer,
    width_cm         integer,
    length_cm        integer,
    active           boolean,
    PRIMARY KEY (id, rev)
);

CREATE TRIGGER product_variant_aud_append_only
    BEFORE UPDATE OR DELETE ON product_variant_aud
    FOR EACH ROW EXECUTE FUNCTION forbid_update_delete();

CREATE TRIGGER product_variant_aud_append_only_truncate
    BEFORE TRUNCATE ON product_variant_aud
    FOR EACH STATEMENT EXECUTE FUNCTION forbid_update_delete();

CREATE TABLE product_image (
    id            uuid PRIMARY KEY,
    created_at    timestamptz NOT NULL,
    updated_at    timestamptz NOT NULL,
    version       bigint NOT NULL,
    product_id    uuid NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    storage_key   varchar(500) NOT NULL,
    display_order integer NOT NULL DEFAULT 0,
    alt_text      varchar(255),
    CONSTRAINT product_image_storage_key_uk UNIQUE (storage_key),
    CONSTRAINT product_image_display_order_ck CHECK (display_order >= 0)
);

CREATE INDEX product_image_product_id_order_idx ON product_image (product_id, display_order);
