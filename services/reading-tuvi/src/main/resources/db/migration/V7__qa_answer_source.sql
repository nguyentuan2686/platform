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
