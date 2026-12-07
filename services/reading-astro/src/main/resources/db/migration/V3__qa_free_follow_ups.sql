-- The shared reading-core Q&A schema: this site keeps follow-ups PAID only, but the repository
-- counts free follow-ups (none here) and their recorded model calls, so the table exists here too.
-- See reading-tuvi V8__qa_free_follow_ups.sql.
CREATE TABLE qa_free_call (
  id bigserial PRIMARY KEY,
  reading_id uuid NOT NULL,
  subject_id uuid NOT NULL,
  chart_hash text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX qa_free_call_subject_idx ON qa_free_call (subject_id, created_at);
CREATE INDEX qa_free_call_chart_idx ON qa_free_call (chart_hash, created_at);
CREATE INDEX qa_free_call_created_idx ON qa_free_call (created_at);
CREATE INDEX qa_message_follow_up_created_idx ON qa_message (created_at) WHERE seq > 0;
