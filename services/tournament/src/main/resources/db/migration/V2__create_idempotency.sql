CREATE TABLE idempotency (
    subject text NOT NULL CHECK (subject <> ''),
    idempotency_key uuid NOT NULL,
    fingerprint text NOT NULL,
    resource_id uuid NOT NULL,
    created_at timestamptz NOT NULL,
    PRIMARY KEY (subject, idempotency_key)
);

CREATE INDEX idempotency_created_idx ON idempotency (created_at);
