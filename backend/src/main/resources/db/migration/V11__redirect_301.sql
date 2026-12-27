CREATE TABLE redirect_301 (
    id          uuid          NOT NULL PRIMARY KEY,
    created_at  timestamptz   NOT NULL,
    updated_at  timestamptz   NOT NULL,
    version     bigint        NOT NULL,
    source_path varchar(2048) NOT NULL,
    target_path varchar(2048) NOT NULL,
    hit_count   bigint        NOT NULL DEFAULT 0,
    active      boolean       NOT NULL DEFAULT true,
    CONSTRAINT redirect_301_source_path_uk UNIQUE (source_path),
    CONSTRAINT redirect_301_hit_count_ck CHECK (hit_count >= 0),
    CONSTRAINT redirect_301_source_path_ck CHECK (source_path LIKE '/%' AND source_path NOT LIKE '//%'),
    CONSTRAINT redirect_301_target_path_ck CHECK (target_path LIKE '/%' AND target_path NOT LIKE '//%'),
    CONSTRAINT redirect_301_no_self_redirect_ck CHECK (source_path <> target_path)
);

CREATE TABLE redirect_301_aud (
    id          uuid          NOT NULL,
    rev         bigint        NOT NULL REFERENCES audit_revision (id) ON DELETE RESTRICT,
    revtype     smallint      NOT NULL,
    source_path varchar(2048),
    target_path varchar(2048),
    active      boolean,
    PRIMARY KEY (id, rev)
);

CREATE INDEX redirect_301_active_idx ON redirect_301 (active) WHERE active = true;

CREATE TRIGGER redirect_301_aud_append_only
    BEFORE UPDATE OR DELETE ON redirect_301_aud
    FOR EACH ROW
    EXECUTE FUNCTION forbid_update_delete();

CREATE TRIGGER redirect_301_aud_append_only_truncate
    BEFORE TRUNCATE ON redirect_301_aud
    FOR EACH STATEMENT
    EXECUTE FUNCTION forbid_update_delete();
