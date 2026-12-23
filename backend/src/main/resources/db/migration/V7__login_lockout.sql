-- Failed login counters, per typed e-mail and per client IP (F1-2). Rows are purged after a short retention.
CREATE TABLE login_lockout (
    id                uuid         NOT NULL PRIMARY KEY,
    created_at        timestamptz  NOT NULL,
    updated_at        timestamptz  NOT NULL,
    version           bigint       NOT NULL,
    scope_type        varchar(20)  NOT NULL,
    scope_key         varchar(100) NOT NULL,
    failed_attempts   integer      NOT NULL,
    locked_until      timestamptz,
    window_started_at timestamptz  NOT NULL,
    CONSTRAINT login_lockout_scope_uk UNIQUE (scope_type, scope_key),
    CONSTRAINT login_lockout_failed_attempts_ck CHECK (failed_attempts >= 0),
    CONSTRAINT login_lockout_scope_type_ck CHECK (scope_type IN ('ADMIN_EMAIL', 'ADMIN_IP'))
);
