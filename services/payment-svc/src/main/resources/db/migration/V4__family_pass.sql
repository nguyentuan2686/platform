-- Family passes, sold on the tuvi site only. Codes are the PaymentSucceeded event contract.
insert into price (site, product_code, currency, amount, refundable_credits) values
  ('tuvi', 'FAMILY_MONTH', 'VND',  89000.00, null),
  ('tuvi', 'FAMILY_YEAR',  'VND', 699000.00, null),
  ('tuvi', 'FAMILY_MONTH', 'USD',       3.49, null),
  ('tuvi', 'FAMILY_YEAR',  'USD',      27.99, null);
