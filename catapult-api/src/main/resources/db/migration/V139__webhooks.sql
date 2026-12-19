-- Outbound webhooks (members' own endpoints) and their deliveries. The URL (a Discord one holds a token) and the
-- signing secret are encrypted by TokenEncryptionService; only the host is kept in clear, to show it. `events` is
-- "*" (every event, later ones too) or comma-separated public event names. A delivery stores the body as rendered
-- when the event happened; the sender claims a PENDING row by switching it to SENDING, so that only one instance
-- sends it. Deleting the member's account deletes their webhooks, deleting a webhook deletes its deliveries.
CREATE TABLE webhook (
    id                   UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id              UUID          NOT NULL REFERENCES user_account (id) ON DELETE CASCADE,
    name                 VARCHAR(80)   NOT NULL,
    url_enc              TEXT          NOT NULL,
    url_host             VARCHAR(255)  NOT NULL,
    format               VARCHAR(16)   NOT NULL,
    secret_enc           TEXT          NOT NULL,
    events               TEXT          NOT NULL,
    discord_content      VARCHAR(2000),
    enabled              BOOLEAN       NOT NULL DEFAULT TRUE,
    consecutive_failures INT           NOT NULL DEFAULT 0,
    disabled_reason      VARCHAR(32),
    created_at           TIMESTAMPTZ   NOT NULL,
    updated_at           TIMESTAMPTZ   NOT NULL
);
CREATE INDEX webhook_user_idx ON webhook (user_id);

CREATE TABLE webhook_delivery (
    id               UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    webhook_id       UUID          NOT NULL REFERENCES webhook (id) ON DELETE CASCADE,
    event            VARCHAR(64)   NOT NULL,
    body             TEXT          NOT NULL,
    test             BOOLEAN       NOT NULL DEFAULT FALSE,
    status           VARCHAR(16)   NOT NULL,
    attempts         INT           NOT NULL DEFAULT 0,
    next_attempt_at  TIMESTAMPTZ   NOT NULL,
    last_status_code INT,
    last_error       VARCHAR(300),
    duration_ms      INT,
    created_at       TIMESTAMPTZ   NOT NULL,
    finished_at      TIMESTAMPTZ
);
CREATE INDEX webhook_delivery_due_idx ON webhook_delivery (status, next_attempt_at);
CREATE INDEX webhook_delivery_webhook_idx ON webhook_delivery (webhook_id, created_at);
