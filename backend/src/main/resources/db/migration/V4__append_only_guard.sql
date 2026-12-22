CREATE OR REPLACE FUNCTION forbid_update_delete()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Table % is append-only; UPDATE, DELETE and TRUNCATE are forbidden', TG_TABLE_NAME;
END;
$$;
