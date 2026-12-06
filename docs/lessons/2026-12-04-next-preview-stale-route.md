# Verify route changes against a fresh Next.js server

- Date: 2026-12-04
- Tags: build | test

## Symptom

The metadata test received a 404 from the Windows-hosted Docker preview after a knowledge route had been added. The running server could still serve the original routes.

## Root cause

The test reused a long-running development server on a host bind mount. The new route was available from the same checkout after restarting that server.

## Fix

Restarted the local preview and verified the new route. The CI metadata test starts a production build from the checked-out source.

## How to catch earlier

Check a newly added route in an isolated production build before attributing a response from the development preview to the new code.

## Escalation

none
