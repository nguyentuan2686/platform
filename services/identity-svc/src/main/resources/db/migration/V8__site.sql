-- One identity store, two sites (spec F2.2a): tử vi and astrology keep separate guests, accounts, sessions and links.
-- Every existing row is tử vi; the default keeps inserts from code that does not yet name a site valid.

ALTER TABLE account ADD COLUMN site text NOT NULL DEFAULT 'tuvi' CHECK (site IN ('tuvi', 'astro'));
ALTER TABLE guest ADD COLUMN site text NOT NULL DEFAULT 'tuvi' CHECK (site IN ('tuvi', 'astro'));
ALTER TABLE session ADD COLUMN site text NOT NULL DEFAULT 'tuvi' CHECK (site IN ('tuvi', 'astro'));
ALTER TABLE magic_link ADD COLUMN site text NOT NULL DEFAULT 'tuvi' CHECK (site IN ('tuvi', 'astro'));
ALTER TABLE oidc_login ADD COLUMN site text NOT NULL DEFAULT 'tuvi' CHECK (site IN ('tuvi', 'astro'));
-- The site of a credential or an identity always equals its account's site (written from the same value).
ALTER TABLE account_credential ADD COLUMN site text NOT NULL DEFAULT 'tuvi' CHECK (site IN ('tuvi', 'astro'));
ALTER TABLE account_identity ADD COLUMN site text NOT NULL DEFAULT 'tuvi' CHECK (site IN ('tuvi', 'astro'));

-- The same email may own one account per site.
ALTER TABLE account DROP CONSTRAINT account_email_key;
ALTER TABLE account ADD CONSTRAINT account_site_email_key UNIQUE (site, email);

-- Step 2 of 2 of the google_sub move started in V7: no running code reads or writes account.google_sub any more.
DROP TRIGGER account_google_sub_mirror ON account;
DROP FUNCTION account_google_sub_mirror();
ALTER TABLE account DROP COLUMN google_sub;

-- A username is unique per site (citext: case-insensitive).
ALTER TABLE account_credential DROP CONSTRAINT account_credential_username_key;
ALTER TABLE account_credential ADD CONSTRAINT account_credential_site_username_key UNIQUE (site, username);

-- One subject per provider per site; still at most one identity per provider per account.
ALTER TABLE account_identity DROP CONSTRAINT account_identity_pkey;
ALTER TABLE account_identity ADD CONSTRAINT account_identity_pkey PRIMARY KEY (site, provider, subject);

-- The per-address magic-link cap counts per site.
DROP INDEX magic_link_email_created_idx;
CREATE INDEX magic_link_site_email_created_idx ON magic_link (site, email, created_at);
