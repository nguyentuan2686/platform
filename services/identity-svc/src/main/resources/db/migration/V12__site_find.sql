-- Site 'find' (Find Anything): the same identity store, a third site with its own accounts, sessions, mail and admins.
-- Each site CHECK of V8 was created inline, so Postgres named it <table>_site_check.

ALTER TABLE account DROP CONSTRAINT account_site_check;
ALTER TABLE account ADD CONSTRAINT account_site_check CHECK (site IN ('tuvi', 'astro', 'find'));
ALTER TABLE guest DROP CONSTRAINT guest_site_check;
ALTER TABLE guest ADD CONSTRAINT guest_site_check CHECK (site IN ('tuvi', 'astro', 'find'));
ALTER TABLE session DROP CONSTRAINT session_site_check;
ALTER TABLE session ADD CONSTRAINT session_site_check CHECK (site IN ('tuvi', 'astro', 'find'));
ALTER TABLE magic_link DROP CONSTRAINT magic_link_site_check;
ALTER TABLE magic_link ADD CONSTRAINT magic_link_site_check CHECK (site IN ('tuvi', 'astro', 'find'));
ALTER TABLE oidc_login DROP CONSTRAINT oidc_login_site_check;
ALTER TABLE oidc_login ADD CONSTRAINT oidc_login_site_check CHECK (site IN ('tuvi', 'astro', 'find'));
ALTER TABLE account_credential DROP CONSTRAINT account_credential_site_check;
ALTER TABLE account_credential ADD CONSTRAINT account_credential_site_check CHECK (site IN ('tuvi', 'astro', 'find'));
ALTER TABLE account_identity DROP CONSTRAINT account_identity_site_check;
ALTER TABLE account_identity ADD CONSTRAINT account_identity_site_check CHECK (site IN ('tuvi', 'astro', 'find'));

-- V11 page views: the find site counts its own page views like tuvi and astro.
ALTER TABLE page_view_day DROP CONSTRAINT page_view_day_site_check;
ALTER TABLE page_view_day ADD CONSTRAINT page_view_day_site_check CHECK (site IN ('tuvi', 'astro', 'find'));
ALTER TABLE visitor_day DROP CONSTRAINT visitor_day_site_check;
ALTER TABLE visitor_day ADD CONSTRAINT visitor_day_site_check CHECK (site IN ('tuvi', 'astro', 'find'));
