-- Posts of the four find domains. Filter fields are columns; the rest of the domain attributes
-- live in attrs (snake_case keys). Document numbers are never stored: only keyed hashes, in
-- post_doc_hash.
CREATE TABLE post (
    id                uuid PRIMARY KEY,
    owner_account_id  uuid NOT NULL,
    domain            text NOT NULL CHECK (domain IN ('LOST_ITEM', 'PET', 'PURPOSE', 'ROOMMATE')),
    side              text NOT NULL CHECK (side IN ('LOST', 'FOUND', 'SEEK')),
    title             text NOT NULL,
    description       text,
    province_new      text NOT NULL,
    province_old      text,
    ward              text,
    ward_norm         text,
    landmarks         text[] NOT NULL DEFAULT '{}',
    landmarks_norm    text[] NOT NULL DEFAULT '{}',
    lat               double precision,
    lng               double precision,
    event_date        date,
    date_from         date,
    date_to           date,
    status            text NOT NULL CHECK (status IN ('OPEN', 'RESOLVED', 'EXPIRED', 'HIDDEN')),
    expires_at        timestamptz NOT NULL,
    boosted_until     timestamptz,
    attrs             jsonb NOT NULL,
    created_at        timestamptz NOT NULL,
    updated_at        timestamptz NOT NULL
);

CREATE INDEX post_domain_province_idx ON post (domain, province_new, status, created_at DESC);
CREATE INDEX post_owner_idx ON post (owner_account_id, created_at DESC);

CREATE TABLE post_doc_hash (
    post_id      uuid PRIMARY KEY REFERENCES post ON DELETE CASCADE,
    category     text NOT NULL,
    number_hash  bytea NOT NULL,
    name_hash    bytea
);

CREATE INDEX post_doc_hash_number_idx ON post_doc_hash (category, number_hash);
