-- Processed (EXIF-free, resized) JPEGs of a post, in upload order.
CREATE TABLE post_image (
  id         uuid PRIMARY KEY,
  post_id    uuid        NOT NULL REFERENCES post (id) ON DELETE CASCADE,
  position   int         NOT NULL,
  content    bytea       NOT NULL,
  bytes      int         NOT NULL,
  created_at timestamptz NOT NULL,
  UNIQUE (post_id, position)
);
