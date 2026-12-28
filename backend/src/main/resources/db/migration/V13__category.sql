CREATE TABLE category (
    id              uuid PRIMARY KEY,
    created_at      timestamptz NOT NULL,
    updated_at      timestamptz NOT NULL,
    version         bigint NOT NULL,
    parent_id       uuid REFERENCES category (id) ON DELETE RESTRICT,
    name            varchar(255) NOT NULL,
    slug            varchar(255) NOT NULL,
    display_order   integer NOT NULL DEFAULT 0,
    seo_title       varchar(255),
    seo_description varchar(500),
    active          boolean NOT NULL DEFAULT true,
    CONSTRAINT category_slug_uk UNIQUE (slug),
    CONSTRAINT category_parent_ck CHECK (parent_id <> id),
    CONSTRAINT category_display_order_ck CHECK (display_order >= 0)
);

CREATE INDEX category_parent_id_idx ON category (parent_id);

CREATE TABLE category_aud (
    id              uuid NOT NULL,
    rev             bigint NOT NULL REFERENCES audit_revision (id) ON DELETE RESTRICT,
    revtype         smallint NOT NULL,
    parent_id       uuid,
    name            varchar(255),
    slug            varchar(255),
    display_order   integer,
    seo_title       varchar(255),
    seo_description varchar(500),
    active          boolean,
    PRIMARY KEY (id, rev)
);

CREATE TRIGGER category_aud_append_only
    BEFORE UPDATE OR DELETE ON category_aud
    FOR EACH ROW EXECUTE FUNCTION forbid_update_delete();

CREATE TRIGGER category_aud_append_only_truncate
    BEFORE TRUNCATE ON category_aud
    FOR EACH STATEMENT EXECUTE FUNCTION forbid_update_delete();
