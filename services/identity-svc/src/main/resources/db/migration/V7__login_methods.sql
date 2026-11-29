-- Login methods next to email: username/password, Google and Facebook identities (spec 2026-11-29-auth-password-facebook).

-- An account may have no email (username or Facebook sign-up). Every non-null email is verified; UNIQUE stays.
ALTER TABLE account ALTER COLUMN email DROP NOT NULL;
ALTER TABLE account ADD COLUMN display_name text NULL CHECK (char_length(display_name) <= 60);
ALTER TABLE account ADD COLUMN avatar_url text NULL CHECK (char_length(avatar_url) <= 500);

CREATE EXTENSION IF NOT EXISTS citext;

-- Username/password. Only the Argon2id hash and the SHA-256 of the recovery code are stored. pending_email waits for its
-- verification link before it becomes account.email.
CREATE TABLE account_credential (
    account_id           uuid PRIMARY KEY REFERENCES account (id),
    username             citext NOT NULL UNIQUE CHECK (char_length(username) BETWEEN 3 AND 30),
    password_hash        text NOT NULL,
    recovery_code_sha256 bytea NULL,
    pending_email        text NULL,
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now()
);

-- External identities: one subject per provider, at most one identity per provider per account.
CREATE TABLE account_identity (
    provider   text NOT NULL CHECK (provider IN ('google', 'facebook')),
    subject    text NOT NULL,
    account_id uuid NOT NULL REFERENCES account (id),
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (provider, subject),
    UNIQUE (account_id, provider)
);

-- Step 1 of 2 of the google_sub move: copy, then mirror writes from a pod still running the old code (rolling update).
-- Step 2 (a later migration) drops the trigger and the column.
INSERT INTO account_identity (provider, subject, account_id, created_at)
SELECT 'google', google_sub, id, created_at FROM account WHERE google_sub IS NOT NULL
ON CONFLICT DO NOTHING;

CREATE FUNCTION account_google_sub_mirror() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.google_sub IS NOT NULL THEN
        INSERT INTO account_identity (provider, subject, account_id)
        VALUES ('google', NEW.google_sub, NEW.id)
        ON CONFLICT DO NOTHING;
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER account_google_sub_mirror
    AFTER INSERT OR UPDATE OF google_sub ON account
    FOR EACH ROW EXECUTE FUNCTION account_google_sub_mirror();

COMMENT ON COLUMN account.google_sub IS 'deprecated: read and write account_identity; dropped in a later migration';

-- Single-use links mailed to an account (email verification, password reset). Only the SHA-256 of the token is stored.
CREATE TABLE account_token (
    token_sha256 bytea PRIMARY KEY,
    account_id   uuid NOT NULL REFERENCES account (id),
    purpose      text NOT NULL CHECK (purpose IN ('verify_email', 'reset_password')),
    email        text NULL,
    client_key   text NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    expires_at   timestamptz NOT NULL,
    used_at      timestamptz NULL
);
CREATE INDEX account_token_account_created_idx ON account_token (account_id, created_at);
CREATE INDEX account_token_created_idx ON account_token (created_at);
CREATE INDEX account_token_client_created_idx ON account_token (client_key, created_at) WHERE client_key IS NOT NULL;

-- Login, recovery and sign-up throttles. key is a keyed HMAC (64 hex) of a username or a client address, never the value.
CREATE TABLE auth_throttle (
    scope        text NOT NULL,
    key          text NOT NULL,
    failures     int NOT NULL,
    locked_until timestamptz NULL,
    updated_at   timestamptz NOT NULL,
    PRIMARY KEY (scope, key)
);

-- OAuth state rows now name their provider; a row started from the account page links instead of logging in.
ALTER TABLE oidc_login ADD COLUMN provider text NOT NULL DEFAULT 'google' CHECK (provider IN ('google', 'facebook'));
ALTER TABLE oidc_login ADD COLUMN link_account_id uuid NULL;
