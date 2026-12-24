-- Envers revisions are history (F1-5): once written, they are never changed nor removed.
CREATE TRIGGER audit_revision_append_only
    BEFORE UPDATE OR DELETE ON audit_revision
    FOR EACH ROW
    EXECUTE FUNCTION forbid_update_delete();

CREATE TRIGGER audit_revision_append_only_truncate
    BEFORE TRUNCATE ON audit_revision
    FOR EACH STATEMENT
    EXECUTE FUNCTION forbid_update_delete();
