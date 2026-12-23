-- Expand admin role hierarchy with MANAGER and add normalized per-user module grants.
ALTER TABLE admin_user
    DROP CONSTRAINT admin_user_role_ck,
    ADD CONSTRAINT admin_user_role_ck CHECK (role IN ('OWNER', 'ADMIN', 'MANAGER', 'OPERATOR'));

CREATE TABLE admin_user_module (
    admin_user_id uuid        NOT NULL,
    module        varchar(40) NOT NULL,
    CONSTRAINT admin_user_module_pk PRIMARY KEY (admin_user_id, module),
    CONSTRAINT admin_user_module_user_fk FOREIGN KEY (admin_user_id)
        REFERENCES admin_user (id) ON DELETE RESTRICT,
    CONSTRAINT admin_user_module_ck CHECK (module IN (
        'CATALOG',
        'ORDERS',
        'CUSTOMERS',
        'COUPONS',
        'CONTENT',
        'EMAILS',
        'AUDIT',
        'INTEGRATIONS',
        'MERCADO_LIVRE'
    ))
);
