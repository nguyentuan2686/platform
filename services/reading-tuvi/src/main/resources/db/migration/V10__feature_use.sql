-- How often the free tools are used, per feature and Vietnam day (the owner's dashboard). A plain
-- counter: no subject, chart, birth data or number. Counting starts with this migration.
CREATE TABLE feature_use_day (
  feature text NOT NULL CHECK (feature IN ('chart', 'number_check', 'year', 'today')),
  day date NOT NULL,
  count bigint NOT NULL CHECK (count >= 0),
  PRIMARY KEY (feature, day)
);
