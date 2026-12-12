-- Family passes (FAMILY_MONTH, FAMILY_YEAR) join the pass kinds.
-- The relative_profile table of the relatives feature is added to this same migration.
ALTER TABLE pass DROP CONSTRAINT pass_kind_check;
ALTER TABLE pass ADD CONSTRAINT pass_kind_check
  CHECK (kind IN ('MONTH', 'YEAR', 'FAMILY_MONTH', 'FAMILY_YEAR'));

-- Up to two relatives per tử vi account (the limit is enforced by the use case under the account
-- row lock). The birth data is sealed like chart_profile (same cipher and key_id).
CREATE TABLE relative_profile (
  id              uuid PRIMARY KEY,
  account_id      uuid NOT NULL REFERENCES account(id) ON DELETE CASCADE,
  relation        text NOT NULL CHECK (relation IN ('con_trai', 'con_gai', 'vo', 'chong', 'bo',
                    'me', 'anh', 'chi', 'em_trai', 'em_gai', 'chau', 'khac')),
  label           text NOT NULL CHECK (char_length(label) BETWEEN 1 AND 40),
  birth_enc       bytea NOT NULL,
  key_id          smallint NOT NULL,
  calendar        text NOT NULL CHECK (calendar IN ('VN', 'CN')),
  birth_locked_at timestamptz NULL,
  created_at      timestamptz NOT NULL,
  updated_at      timestamptz NOT NULL
);
CREATE INDEX relative_profile_account_idx ON relative_profile (account_id);
