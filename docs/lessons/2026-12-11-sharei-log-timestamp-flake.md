# ShareIT failed because a log timestamp contained the birth time

- Date: 2026-12-11
- Tags: test, flake

## Symptom
PR #133 (workflow-only change), `identity-svc / verify`: `ShareIT.guest_shares_the_profile_and_the_lookup_returns_the_decrypted_birth`
failed with "no birth data in the logs ... not to contain 05:30". The test had passed on main minutes before.

## Root cause
The test asserts the captured log output does not contain the birth time `05:30`. Every JSON log line starts with an
ISO timestamp; the run happened at `04:05:30Z`, so the timestamp itself contained `05:30`. Any HH:MM below 60:00 shows up
as MM:SS once an hour, so the test failed for one second in every hour of wall-clock time.

## Fix
Mask ISO timestamps (`yyyy-mm-ddThh:mm:ss(.f)Z` → `<ts>`) in the captured output before the privacy assertions.

## How to catch earlier
A "value must not appear in logs" assertion must use a value that cannot occur in generated text (timestamps, ids), or
strip that text first. Other tests checked: no other log assertion uses a bare HH:MM value.

## Escalation
none (first occurrence)
