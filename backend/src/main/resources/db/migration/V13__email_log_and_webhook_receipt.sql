CREATE TABLE email_log (
    id              uuid PRIMARY KEY,
    created_at      timestamptz  NOT NULL,
    updated_at      timestamptz  NOT NULL,
    version         bigint       NOT NULL,
    recipient       varchar(320) NOT NULL,
    subject         varchar(998),
    template        varchar(100) NOT NULL,
    status          varchar(20)  NOT NULL
        CHECK (status IN ('QUEUED', 'SENT', 'DELIVERED', 'BOUNCED', 'COMPLAINED', 'FAILED')),
    provider_id     varchar(255) UNIQUE,
    idempotency_key varchar(256) NOT NULL UNIQUE,
    error_message   text
);

CREATE INDEX email_log_created_at_idx ON email_log (created_at DESC);

CREATE TABLE webhook_receipt (
    provider    varchar(30)  NOT NULL
        CHECK (provider IN ('MERCADO_PAGO', 'RESEND', 'MELHOR_ENVIO', 'MERCADO_LIVRE')),
    dedup_key   varchar(255) NOT NULL,
    received_at timestamptz  NOT NULL,
    PRIMARY KEY (provider, dedup_key)
);
