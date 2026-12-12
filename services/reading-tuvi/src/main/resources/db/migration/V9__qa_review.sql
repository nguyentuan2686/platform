-- The owner's review of a Q&A reading (/vi/quan-tri/hoi-dap): one rating and an optional note per
-- reading. Cascades from qa_reading, so free-chat retention and the user's own "delete history"
-- remove it with the chat. Holds no question, answer, birth or account data.
CREATE TABLE qa_review (
  reading_id uuid PRIMARY KEY REFERENCES qa_reading ON DELETE CASCADE,
  rating text NOT NULL CHECK (rating IN ('good', 'bad')),
  note text NULL CHECK (char_length(note) <= 1000),
  reviewed_at timestamptz NOT NULL DEFAULT now()
);

-- The site's prompt version when the reading was asked (PromptBuilder.PROMPT_VERSION), so a review
-- can tell which prompt produced the answer. NULL for readings from before this migration.
ALTER TABLE qa_reading ADD COLUMN prompt_version smallint NULL;

-- the admin list: newest first inside a date window
CREATE INDEX qa_reading_created_idx ON qa_reading (created_at DESC);
