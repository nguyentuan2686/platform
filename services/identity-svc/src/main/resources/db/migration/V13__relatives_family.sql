-- Family passes (FAMILY_MONTH, FAMILY_YEAR) join the pass kinds.
-- The relative_profile table of the relatives feature is added to this same migration.
ALTER TABLE pass DROP CONSTRAINT pass_kind_check;
ALTER TABLE pass ADD CONSTRAINT pass_kind_check
  CHECK (kind IN ('MONTH', 'YEAR', 'FAMILY_MONTH', 'FAMILY_YEAR'));
