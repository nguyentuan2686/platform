# npm 404 on a freshly published transitive tarball broke the Lighthouse step

- Date: 2026-12-12
- Tags: build, infra

## Symptom
PR #141 `web-astro / e2e` failed after all 7 Playwright tests passed: `npx --yes @lhci/cli@0.15.1 autorun`
stopped with `npm error 404 Not Found - GET https://registry.npmjs.org/bare-fs/-/bare-fs-4.10.0.tgz`.

## Root cause
`npx` resolves `@lhci/cli`'s transitive dependencies fresh on every run (no lockfile). `bare-fs` 4.10.0 had
just been published: the registry metadata already listed it as `latest`, but the tarball was not yet served
(404 from the CDN). Nothing in the repo changed.

## Fix
`gh run rerun --failed` once the tarball is served; no code change.

## How to catch earlier
Treat an npm 404 for a tarball whose version is the package's brand-new `latest`
(`curl -s https://registry.npmjs.org/<pkg> | grep dist-tags`) as an external flake, like 429/5xx. If the same
version still 404s after an hour, it was unpublished: pin the tool's dependencies (install `@lhci/cli` from a
lockfile) instead of rerunning.

## Escalation
none (first occurrence)
