-- One separately encrypted astrology profile per guest or account.
CREATE TABLE astro_profile (
    id           uuid PRIMARY KEY,
    guest_id     uuid UNIQUE REFERENCES guest (id),
    account_id   uuid UNIQUE REFERENCES account (id),
    label        text NOT NULL CHECK (char_length(label) BETWEEN 1 AND 40),
    birth_enc    bytea NOT NULL,
    key_id       smallint NOT NULL,
    house_system text NOT NULL DEFAULT 'placidus'
                 CHECK (house_system IN ('placidus', 'whole-sign', 'equal')),
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    CHECK (num_nonnulls(guest_id, account_id) = 1)
);
