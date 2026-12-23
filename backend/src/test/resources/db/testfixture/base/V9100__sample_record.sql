CREATE TABLE sample_record (
    id         UUID                     PRIMARY KEY,
    name       VARCHAR(100)             NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    version    BIGINT                   NOT NULL
);

CREATE TABLE sample_record_aud (
    id         UUID         NOT NULL,
    rev        BIGINT       NOT NULL REFERENCES audit_revision (id) ON DELETE RESTRICT,
    revtype    SMALLINT     NOT NULL,
    name       VARCHAR(100),
    PRIMARY KEY (id, rev)
);

CREATE TRIGGER sample_record_aud_append_only
    BEFORE UPDATE OR DELETE ON sample_record_aud
    FOR EACH ROW
    EXECUTE FUNCTION forbid_update_delete();

CREATE TRIGGER sample_record_aud_append_only_truncate
    BEFORE TRUNCATE ON sample_record_aud
    FOR EACH STATEMENT
    EXECUTE FUNCTION forbid_update_delete();

CREATE TABLE sample_history (
    id          UUID                     PRIMARY KEY,
    status      VARCHAR(50)              NOT NULL,
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TRIGGER sample_history_append_only
    BEFORE UPDATE OR DELETE ON sample_history
    FOR EACH ROW
    EXECUTE FUNCTION forbid_update_delete();

CREATE TRIGGER sample_history_append_only_truncate
    BEFORE TRUNCATE ON sample_history
    FOR EACH STATEMENT
    EXECUTE FUNCTION forbid_update_delete();
