CREATE TABLE audit_revision (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    revision_timestamp TIMESTAMP WITH TIME ZONE NOT NULL,
    changed_by         VARCHAR(100)             NOT NULL
);
