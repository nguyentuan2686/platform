-- Free chat policy (owner 2026-12-11): the first day gives QA_FREE_FIRST_DAY free chats, later days
-- QA_FREE_DAILY_PER_SUBJECT, never carried over. qa_free_seen keeps the first free chat of each
-- subject ("s:<uuid>") and chart ("c:<hash>"); it is never purged, so deleting the history or the
-- retention purge never makes anyone "new" again.
CREATE TABLE qa_free_seen (
  key text PRIMARY KEY,
  first_at timestamptz NOT NULL
);

INSERT INTO qa_free_seen (key, first_at)
SELECT 's:' || subject_id, min(created_at) FROM qa_reading WHERE kind = 'FREE' GROUP BY subject_id
ON CONFLICT (key) DO NOTHING;
INSERT INTO qa_free_seen (key, first_at)
SELECT 'c:' || chart_hash, min(created_at) FROM qa_reading WHERE kind = 'FREE' GROUP BY chart_hash
ON CONFLICT (key) DO NOTHING;

-- Free chats of the last two days whose readings the user deleted: they still count toward that
-- day's quota (deleting the history gave the day's free chats back, found 2026-12-11).
CREATE TABLE qa_free_deleted (
  id bigserial PRIMARY KEY,
  subject_id uuid NOT NULL,
  chart_hash text NOT NULL,
  created_at timestamptz NOT NULL
);

CREATE INDEX qa_free_deleted_subject_idx ON qa_free_deleted (subject_id, created_at);
CREATE INDEX qa_free_deleted_chart_idx ON qa_free_deleted (chart_hash, created_at);
