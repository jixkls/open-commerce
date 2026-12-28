-- Admin users. The columns of F1-2 and F1-3 are added by their own migrations.
CREATE TABLE admin_user (
    id            uuid         NOT NULL PRIMARY KEY,
    created_at    timestamptz  NOT NULL,
    updated_at    timestamptz  NOT NULL,
    version       bigint       NOT NULL,
    name          varchar(100) NOT NULL,
    email         varchar(100) NOT NULL,
    password_hash varchar(255) NOT NULL,
    role          varchar(20)  NOT NULL,
    active        boolean      NOT NULL DEFAULT true,
    CONSTRAINT admin_user_email_uk UNIQUE (email),
    CONSTRAINT admin_user_role_ck CHECK (role IN ('OWNER', 'ADMIN', 'OPERATOR')),
    CONSTRAINT admin_user_email_normalized_ck CHECK (email = lower(btrim(email)))
);
