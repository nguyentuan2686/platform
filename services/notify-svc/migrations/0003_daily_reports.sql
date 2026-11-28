-- One row per local day whose Excel report is done: uploaded / replaced to Google Drive, generated without a Drive
-- target (skipped_no_drive), or given up after the upload deadline (upload_failed). Delete a day's row to regenerate it.
CREATE TABLE daily_reports (
    day        date        PRIMARY KEY,
    status     text        NOT NULL CHECK (status IN ('uploaded', 'replaced', 'skipped_no_drive', 'upload_failed')),
    bytes      integer     NOT NULL CHECK (bytes >= 0),
    created_at timestamptz NOT NULL
);
