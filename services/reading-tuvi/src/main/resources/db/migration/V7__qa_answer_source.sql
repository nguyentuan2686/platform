-- Where the first answer came from: a model ('llm') or the knowledge base when no model could
-- answer ('extractive', never charged and never counted as a free chat). NULL until answered.
ALTER TABLE qa_reading
  ADD COLUMN answer_source text NULL CHECK (answer_source IN ('llm', 'extractive'));

-- every answer before this migration came from a model
UPDATE qa_reading SET answer_source = 'llm' WHERE status = 'ANSWERED';
