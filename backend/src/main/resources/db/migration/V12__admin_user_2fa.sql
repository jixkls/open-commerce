-- Mandatory TOTP 2FA columns for admin users and 2FA verification lockout scope (F1-3).
ALTER TABLE admin_user
    ADD COLUMN totp_secret_enc    varchar(512),
    ADD COLUMN recovery_codes     jsonb,
    ADD COLUMN totp_last_used_step bigint,
    ADD CONSTRAINT admin_user_totp_last_used_step_ck
        CHECK (totp_last_used_step IS NULL OR totp_last_used_step >= 0),
    ADD CONSTRAINT admin_user_recovery_codes_array_ck
        CHECK (recovery_codes IS NULL OR jsonb_typeof(recovery_codes) = 'array');

ALTER TABLE login_lockout
    DROP CONSTRAINT login_lockout_scope_type_ck,
    ADD CONSTRAINT login_lockout_scope_type_ck
        CHECK (scope_type IN ('ADMIN_EMAIL', 'ADMIN_IP', 'ADMIN_2FA'));
