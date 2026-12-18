-- Baseline migration. Tables are added by the modules in later migrations.
-- Rules: foreign keys always ON DELETE RESTRICT; audited entities ship their *_aud table in the same migration.
SELECT 1;
