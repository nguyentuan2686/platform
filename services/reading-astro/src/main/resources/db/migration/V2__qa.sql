CREATE TABLE llm_usage (
  provider text NOT NULL,
  day date NOT NULL,
  requests int NOT NULL DEFAULT 0,
  prompt_tokens bigint NOT NULL DEFAULT 0,
  completion_tokens bigint NOT NULL DEFAULT 0,
  cost_micro_usd bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (provider, day)
);

CREATE TABLE llm_provider_state (
  provider text PRIMARY KEY,
  exhausted_until timestamptz NOT NULL
);

-- Q&A readings (paid questions and free chats). Question/answer text is AES-GCM ciphertext only.
CREATE TABLE qa_reading (
  id uuid PRIMARY KEY,
  subject_kind text NOT NULL CHECK (subject_kind IN ('guest', 'account')),
  subject_id uuid NOT NULL,
  kind text NOT NULL CHECK (kind IN ('PAID', 'FREE')),
  topic text NOT NULL
    CHECK (topic IN ('TinhCach', 'TinhDuyen', 'SuNghiep', 'TaiLoc', 'SucKhoe', 'GiaDao', 'VanNam')),
  lang text NOT NULL,
  chart_hash text NOT NULL,
  status text NOT NULL
    CHECK (status IN
      ('PENDING', 'ANSWERED', 'RETRYING', 'REFUND_PENDING', 'REFUNDED', 'REFUSED', 'FAILED')),
  refusal_reason text NULL,
  credit_source text NULL,
  attempts int NOT NULL DEFAULT 0,
  next_attempt_at timestamptz NULL,
  retry_until timestamptz NULL,
  -- a code only: all_providers_exhausted, filter:<rule>, executor_full, ...
  last_error text NULL,
  -- the retry job's claim: set when a replica claims the row (with next_attempt_at as the lease
  -- end); every job write after an outbound call compares it, every status change clears it
  claim_token uuid NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  answered_at timestamptz NULL,
  refunded_at timestamptz NULL
);

CREATE INDEX qa_reading_subject_created_idx ON qa_reading (subject_id, created_at DESC);
CREATE INDEX qa_reading_status_next_idx ON qa_reading (status, next_attempt_at);
CREATE INDEX qa_reading_free_chart_idx ON qa_reading (chart_hash, created_at) WHERE kind = 'FREE';
-- the global free-chat count per Vietnam day
CREATE INDEX qa_reading_free_created_idx ON qa_reading (created_at) WHERE kind = 'FREE';

-- Seq 0 is the question (client_message_id = reading id); seqs 1-2 are follow-ups.
-- prompt_enc: the encrypted prompt of a pending message, so the retry job can call the model
-- again without the birth data; cleared once the message is answered or refused.
CREATE TABLE qa_message (
  id bigserial PRIMARY KEY,
  reading_id uuid NOT NULL REFERENCES qa_reading ON DELETE CASCADE,
  seq smallint NOT NULL CHECK (seq BETWEEN 0 AND 2),
  client_message_id uuid NOT NULL UNIQUE,
  question_enc bytea NOT NULL,
  answer_enc bytea NULL,
  prompt_enc bytea NULL,
  provider text NULL,
  used_keys text[] NOT NULL DEFAULT '{}',
  created_at timestamptz NOT NULL DEFAULT now(),
  answered_at timestamptz NULL,
  UNIQUE (reading_id, seq)
);

-- First answers only. cache_key = SHA-256 hex of
-- chart_hash|topic|kind|lang|knowledge_version|PROMPT_VERSION|normalized sanitized question.
CREATE TABLE qa_answer_cache (
  cache_key text PRIMARY KEY,
  answer_enc bytea NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);

-- Tombstones of deleted PAID readings. identity-svc's consume is idempotent per reading id (a
-- repeated id answers 200 without a second charge), so a PAID id must never be accepted again
-- after its history is deleted. Ids only: no question, answer, topic or chart data is kept.
CREATE TABLE qa_deleted_reading (
  id uuid PRIMARY KEY,
  subject_id uuid NOT NULL,
  deleted_at timestamptz NOT NULL DEFAULT now()
);

-- Where the first answer came from: a model ('llm'), the knowledge base when no model could answer
-- ('extractive'), or the chart facts alone when the knowledge base had nothing either ('facts').
-- The last two are never charged and never counted as a free chat. NULL until answered; it stays
-- set when a refund later moves the status (the answer was still delivered).
ALTER TABLE qa_reading
  ADD COLUMN answer_source text NULL CHECK (answer_source IN ('llm', 'extractive', 'facts'));

-- every answer before this migration came from a model
UPDATE qa_reading SET answer_source = 'llm' WHERE status = 'ANSWERED';

-- A model produced a completion for this reading (answer, decline or filtered reply), whatever the
-- user was shown: the global free cap and the per-subject/per-chart abuse limit count these.
ALTER TABLE qa_reading ADD COLUMN model_called boolean NOT NULL DEFAULT false;

-- before this migration every reading with a chart hash went to a model
UPDATE qa_reading SET model_called = true WHERE chart_hash <> '';
