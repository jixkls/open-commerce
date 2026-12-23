-- Envers history of admin_user. password_hash is @NotAudited and stays out of the history on purpose.
CREATE TABLE admin_user_aud (
    id      uuid         NOT NULL,
    rev     bigint       NOT NULL,
    revtype smallint     NOT NULL,
    name    varchar(100),
    email   varchar(100),
    role    varchar(20),
    active  boolean,
    CONSTRAINT admin_user_aud_pk PRIMARY KEY (id, rev),
    CONSTRAINT admin_user_aud_rev_fk FOREIGN KEY (rev) REFERENCES audit_revision (id) ON DELETE RESTRICT
);

CREATE TRIGGER admin_user_aud_append_only
    BEFORE UPDATE OR DELETE ON admin_user_aud
    FOR EACH ROW
    EXECUTE FUNCTION forbid_update_delete();

CREATE TRIGGER admin_user_aud_append_only_truncate
    BEFORE TRUNCATE ON admin_user_aud
    FOR EACH STATEMENT
    EXECUTE FUNCTION forbid_update_delete();
