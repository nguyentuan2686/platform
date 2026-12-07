-- Free follow-ups: a FREE reading takes follow-ups too, each one a free chat of the day. The shown
-- quota counts the follow-up messages themselves (a failed or declined one is deleted); the model
-- call limit and the global cap also count each model call recorded here, which stays when its
-- follow-up is deleted. No foreign key: deleting the history does not reset the abuse limit.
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
-- follow-ups asked per Vietnam day (the global count)
CREATE INDEX qa_message_follow_up_created_idx ON qa_message (created_at) WHERE seq > 0;
