-- The relative a Q&A reading was read for, as at the time of the question (all null: the
-- caller's own chart). Same columns in reading-tuvi and reading-astro: the shared JdbcQaRepository reads them.
alter table qa_reading add column relative_id uuid null, add column relative_label text null, add column relation text null;
