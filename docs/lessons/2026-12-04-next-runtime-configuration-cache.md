# Start each deployment configuration with a clean server cache

- Date: 2026-12-04
- Tags: build | test

## Symptom

The multilingual preflight initially showed a Vietnamese homepage without the language selector, even though the new process enabled English and Traditional Chinese.

## Root cause

The preflight copied a running Next.js standalone directory, including its generated route cache for the Vietnamese-only configuration.

## Fix

Started a new process from the same build in an isolated directory without the copied route cache. That verified the enabled languages, canonical and robots settings, and account response caching under the second configuration.

## How to catch earlier

Use a clean copy of the production build when verifying a different set of runtime environment values. Check both cold and cached responses.

## Escalation

none
