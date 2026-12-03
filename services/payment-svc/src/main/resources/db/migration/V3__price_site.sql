-- The original catalog belongs to tuvi. Astro starts at the same prices and can change separately.
ALTER TABLE price ADD COLUMN site text NOT NULL DEFAULT 'tuvi' CHECK (site IN ('tuvi', 'astro'));
ALTER TABLE price DROP CONSTRAINT price_pkey;
ALTER TABLE price ADD CONSTRAINT price_pkey PRIMARY KEY (site, product_code, currency);

INSERT INTO price (site, product_code, currency, amount, refundable_credits, active)
SELECT 'astro', product_code, currency, amount, refundable_credits, active
FROM price
WHERE site = 'tuvi';
