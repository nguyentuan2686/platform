# identity-svc Timestamps.read is not null-safe; SiteSchemaIT pins the site-aware tables

- Date: 2026-12-11
- Tags: test

## Symptom
PR #131 (admin stats APIs): `identity-svc / verify` failed in two ITs. `JdbcAdminStatsRepositoryIT` threw an NPE
reading `last_sign_in_at` for an account without sessions. `SiteSchemaIT` failed because the new `page_view_day`
and `visitor_day` tables have a `site` column the test did not list.

## Root cause
identity-svc's `Timestamps.read` calls `toInstant()` on the driver value without a null check (payment-svc's does
check), and the adapter was copied from the payment pattern. `SiteSchemaIT` lists every table with a `site` column
on purpose. Both were caught only in CI because the ITs need Testcontainers, which do not run locally.

## Fix
Added `Timestamps.readNullable` and used it for the nullable aggregate. Added the two tables to `SiteSchemaIT`.

## How to catch earlier
Before reading a nullable column or an aggregate (`max`, a left join), check the local `Timestamps` helper of that
service. When adding a table to identity-svc, grep the tests for `information_schema` (schema pin tests).

## Escalation
none (first occurrence)
