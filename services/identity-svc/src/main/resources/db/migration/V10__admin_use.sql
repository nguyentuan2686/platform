-- Admin questions (ADMIN_USERNAMES / ADMIN_EMAILS): never charged, so never a credit_ledger row. One row per reading
-- keeps consume and refund idempotent on the reading id and counts the hidden daily cap (ADMIN_DAILY_CAP).
CREATE TABLE admin_use (
    reading_id  uuid PRIMARY KEY,
    account_id  uuid NOT NULL REFERENCES account (id),
    topic       text NOT NULL,
    created_at  timestamptz NOT NULL,
    refunded_at timestamptz NULL
);
CREATE INDEX admin_use_account_created_idx ON admin_use (account_id, created_at);
