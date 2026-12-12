-- Page views counted by the site itself (no third-party analytics, no tracking cookie). web
-- aggregates beacons per (day, normalised path, referrer source, device class) and flushes them
-- here; ids never reach a path. Kept 400 days, then purged by identity-svc.
CREATE TABLE page_view_day (
    site     text   NOT NULL CHECK (site IN ('tuvi', 'astro')),
    day      date   NOT NULL,
    path     text   NOT NULL CHECK (char_length(path) BETWEEN 1 AND 200),
    referrer text   NOT NULL CHECK (char_length(referrer) BETWEEN 1 AND 60),
    device   text   NOT NULL CHECK (device IN ('mobile', 'tablet', 'desktop')),
    views    bigint NOT NULL CHECK (views >= 0),
    PRIMARY KEY (site, day, path, referrer, device)
);

-- One row per visitor and Vietnam day: hash = HMAC-SHA256(server key, day|IP|user agent), so it
-- changes every day and cannot be reversed or linked across days without the key. No IP and no
-- user agent are stored. Kept 35 days, then purged.
CREATE TABLE visitor_day (
    site text NOT NULL CHECK (site IN ('tuvi', 'astro')),
    day  date NOT NULL,
    hash text NOT NULL CHECK (hash ~ '^[0-9a-f]{64}$'),
    PRIMARY KEY (site, day, hash)
);

-- retention deletes by day
CREATE INDEX page_view_day_day_idx ON page_view_day (day);
CREATE INDEX visitor_day_day_idx ON visitor_day (day);

-- the admin stats: last sign-in per account and the sign-ins window (sessions of accounts only)
CREATE INDEX session_account_created_idx ON session (account_id, created_at) WHERE account_id IS NOT NULL;
