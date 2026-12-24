-- Log of every write made in the admin, including login and logout (F1-5). Append-only.
CREATE TABLE audit_log (
    id            uuid         NOT NULL PRIMARY KEY,
    admin_user_id uuid         NOT NULL,
    action        varchar(50)  NOT NULL,
    entity_type   varchar(100) NOT NULL,
    entity_id     uuid,
    before_state  jsonb,
    after_state   jsonb,
    occurred_at   timestamptz  NOT NULL,
    CONSTRAINT audit_log_admin_user_fk FOREIGN KEY (admin_user_id) REFERENCES admin_user (id) ON DELETE RESTRICT,
    CONSTRAINT audit_log_action_ck CHECK (action ~ '^[A-Z][A-Z0-9_]*$')
);

CREATE INDEX audit_log_entity_idx ON audit_log (entity_type, entity_id);
CREATE INDEX audit_log_occurred_at_idx ON audit_log (occurred_at);
CREATE INDEX audit_log_admin_user_idx ON audit_log (admin_user_id);

CREATE TRIGGER audit_log_append_only
    BEFORE UPDATE OR DELETE ON audit_log
    FOR EACH ROW
    EXECUTE FUNCTION forbid_update_delete();

CREATE TRIGGER audit_log_append_only_truncate
    BEFORE TRUNCATE ON audit_log
    FOR EACH STATEMENT
    EXECUTE FUNCTION forbid_update_delete();
