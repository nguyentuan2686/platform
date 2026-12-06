CREATE TABLE knowledge (
  id             bigserial PRIMARY KEY,
  key            text        NOT NULL CHECK (key LIKE 'astro:%'),
  school         text        NOT NULL CHECK (school = 'tropical-v1'),
  lang           text        NOT NULL CHECK (lang IN ('vi', 'en', 'zh-Hant')),
  topic          text,
  content        text        NOT NULL,
  source_ref     text        NOT NULL,
  status         text        NOT NULL CHECK (status IN ('draft', 'approved', 'hidden')),
  version        int         NOT NULL,
  content_sha256 text        NOT NULL,
  updated_at     timestamptz NOT NULL DEFAULT now(),
  UNIQUE (key, school, lang)
);

CREATE TABLE knowledge_meta (
  id      int    PRIMARY KEY CHECK (id = 1),
  version bigint NOT NULL
);
INSERT INTO knowledge_meta (id, version) VALUES (1, 0);
