CREATE TABLE find_profile (
    account_id  uuid PRIMARY KEY,
    gender      text NOT NULL CHECK (gender IN ('MALE', 'FEMALE', 'OTHER')),
    birth_year  int NOT NULL,
    consent_at  timestamptz NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);
