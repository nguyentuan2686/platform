# CLAUDE.md - working rules for this repo

Polyglot microservices platform (Java/Spring Boot + Rust), monorepo. Owner: Tuan. Builder: Claude.
Design spec: `docs/superpowers/specs/`. Plans: `docs/superpowers/plans/`. ADRs: `docs/adr/`.

## Workflow
brainstorm -> spec -> plan -> TDD (red, green, refactor) -> review -> verify (run build/tests, show evidence) -> PR -> CI -> merge -> verify-deploy -> retro.
- Trunk-based: short branch -> PR -> CI green -> Claude squash-merges. No human review required when CI is green.
- Any failure (CI, unexpected test fail, prod bug, failed deploy) triggers a retro: write a lesson (see Lessons loop).
- Never claim "done" without running the verification command and reading its output.
- Before each commit read `git diff --stat`: no deletions or files outside the task's scope. Never call a failure "pre-existing" without reproducing it on the base commit.
- System docs: `docs/system/index.html` (Vietnamese, for the owner) describes the end-to-end flows, deploy, domain and where every secret lives. A PR that changes contracts, deploy/k8s or argocd (except CD image tags), infra/bootstrap, workflows, DB migrations or web `app/api` routes updates that page in the same PR and adds one dated line to its "Lịch sử" section; if nothing it describes changed, put `docs-system: n/a <reason>` in the PR description. Hard check: CI job `system-docs` (`scripts/check-system-docs.sh`).
- Runbooks (docs/runbooks/*.md) and other owner-facing docs are written in Vietnamese; commands, paths and identifiers stay as they are.
- CI triage: read the failing log first. HTTP 429/5xx or "could not transfer artifact" from a package registry, or a `next/font` download error, is an external flake: `gh run rerun --failed` and record a lesson, no code change.
- CI triage: `cargo deny` failing with `error[vulnerability]` or `error[yanked]` on a Cargo.lock the PR did not touch is a new advisory, not a flake: bump that crate with `scripts/cargo.sh update -p <crate>` in its own PR, land it, then update the blocked PR from main.
- Every CI job that runs Maven (including the CodeQL Java extractor) restores the Maven cache (`actions/setup-java` with `cache: maven`): without it Maven Central answers 429 and the job stalls in back-off (lesson 2026-12-11-codeql-java-extraction-stall).
- CI triage: `dependency-vulns` (OSV-Scanner) or the image-check Trivy scan failing: bump the package or base image to the fixed version; only when it cannot apply or has no fix, add it to `osv-scanner.toml` / `.trivyignore` with a reason and a review date.

## Repo map
```
CLAUDE.md, .claude/{settings.json,skills/}
Cargo.toml, rust-toolchain.toml, deny.toml, tools/rust-dev/Dockerfile   # Rust workspace + dev image
contracts/{openapi/<svc>.yaml, events/<event>.schema.json, knowledge/}
knowledge/tuvi/   # reading-tuvi knowledge base (jsonl), imported at startup
services/{order-svc (Java), notify-svc (Rust), chart-svc (Rust), astro-chart-svc (Rust), reading-tuvi (Java), identity-svc (Java), payment-svc (Java), find-svc (Java), web (Next.js), web-find (Next.js)}
libs/{java/{platform-starter,reading-core,llm-core}, rust/platform-core}   # llm-core: shared LLM gateway (providers, failover, budgets, usage, metrics), opt-in auto-config platform.llm.enabled
package.json, package-lock.json, packages/web-core/   # npm workspace of the Next.js apps (web, web-astro, web-find; web-find does not use the core yet); @platform/web-core = shared web core (session, logins, identity/payment clients, upstream calls, logging, errors, SSE, admin shell, policy checks); each app configures it in src/lib/site.ts
templates/{java-service, rust-service, k8s, contracts, registration}   # rendered by scripts/new-service.sh (tokens __SERVICE__ etc.); registration/ snippets go in at `new-service: <point>` marker comments
deploy/{local/docker-compose.yml, k8s/{base,platform,components/{cloudflared-quick,cloudflared-named},overlays/{e2e,prod/{platform,tunnel,apps,sealed,domain}}}, argocd/{root.yaml,apps/}}   # k8s: Kustomize; overlays/e2e = CI kind test values; overlays/prod = Argo CD slices (prod-sealed/-platform/-tunnel/-apps), secrets.tsv = prod secret inventory, domain/domain.yaml = APP_DOMAIN
infra/bootstrap/   # idempotent prod host setup (x86/ARM): ufw, k3s, Tailscale, Sealed Secrets, Argo CD, gitops root; pins in versions.env
scripts/           # cargo.sh/cargo.ps1 (Docker Rust), k8s-validate.sh, k8s-e2e.sh + e2e-observability.sh (CI kind only), smoke-*, new-service, seal-secrets.sh, ops-kubeconfig.sh, public-url, cd-bump.sh, verify-deploy.sh, deploy-rollback.sh, pg-restore.sh, alerts-promtool.sh, check-action-pins.sh, check-system-docs.sh; tests in scripts/test/*.test.sh
docs/{system, adr, superpowers/{specs,plans}, runbooks, lessons}   # system/index.html = owner-facing system overview (kept current per PR)
.github/{workflows, dependabot.yml}
```

## Java conventions
- Java 21; base package and groupId `dev.platform`.
- Hexagonal packages per service: `domain` / `application` / `adapter`. `domain` has no Spring (or other framework) imports; enforce with ArchUnit.
- Constructor injection only; no `@Autowired` on fields.
- Records for DTOs and value objects.
- Reading services implement `KnowledgeKeyPolicy` and `QaSitePlugin` and provide their Spring wiring for `reading-core`.
- HTTP errors via RFC 9457 Problem Details; never stack traces or exception class names in responses.
- Never an empty or log-less catch (Java and web): a catch rethrows, maps an expected upstream status, or hands the error to a shared handler that logs or rethrows (web: `degradeOrThrow` / `logRefusalOrThrow` in `lib/degrade.ts`, `upstreamFailure`, `authFormError` in `lib/authErrors.ts`). A deliberate swallow (browser code, parsing untrusted input) carries a `catch-ok: <reason>` comment. Web hard check: `packages/web-core/src/testing/catchPolicy.ts`, run over each web app (`src/catchPolicy.test.ts`) and over the core itself, + ESLint `no-empty`.
- Coverage gate: >= 80% line coverage for `domain` and `application`.
- Database per service; schema changes via Flyway migrations.

## Logging / observability contract
- Every HTTP service exposes `/health/live` and `/health/ready`.
- Logs: JSON on stdout, one object per line, mandatory fields `timestamp, level, service, trace_id, span_id, message` (exact names; Rust emits the same).
- HTTP errors: `application/problem+json` with extra property `trace_id`.
- Config via env vars (12-factor); no plaintext secrets in Git.
- Events: JSON envelope `{event_id, event_type, occurred_at, data}`; W3C `traceparent` Kafka header; consumers idempotent on `event_id`. Topics are declared at startup by their producer (Java: a `NewTopic` bean; Spring consumers too), never left to broker auto-create (off in the k8s Redpanda).
- Event evolution rule: additive changes (new optional `data` fields) stay in v1, so event schemas leave `data` open and consumers ignore unknown fields; breaking changes (remove/rename/retype a field, change meaning) go to a new topic `<name>.v2` with its own schema, published alongside v1 until consumers migrate.
- Images: non-root, multi-arch `linux/amd64` + `linux/arm64`, tag `sha-<commit>`, pushed to `ghcr.io/<owner>/<service>`.
- Java Deployments keep a startupProbe window >= 600 s (120 x 5 s): a deploy bumps several JVMs at once on the small prod host and a 180 s window restart-looped them (lesson 2026-12-10).
- Dev machine is weak (2 cores / 12GB): local stack <= ~3GB (full `--profile app` is ~2.8GB without the astrology services; add `reading-astro` (512m) only with a smaller subset; identity-svc and payment-svc need `mem_limit: 512m`, the JVM off-heap alone is ~170MiB); heavy verification runs in CI. `find-svc` (512m) and `web-find` (384m) are Find Anything; run them only as the subset `postgres redpanda mailpit identity-svc find-svc web-find`.

## Rust conventions
See `.claude/skills/rust-service-conventions/SKILL.md`. No native Rust: all cargo via `scripts/cargo.sh` (Docker). Toolchain pinned in `rust-toolchain.toml`.

## Commands
- `mvn -q verify` - build, test, Spotless check, coverage gate
- `mvn spotless:apply` - auto-format
- `docker compose -f deploy/local/docker-compose.yml up -d` - local Postgres + Redpanda + otel-lgtm
- `docker compose -f deploy/local/docker-compose.yml --profile app up -d --build` - also order-svc (:8080), notify-svc (:8081) and chart-svc (:8082, stateless) and astro-chart-svc (:8086, stateless) and reading-tuvi (:8083; needs the `reading_tuvi` db), identity-svc (:8084), payment-svc (:8085) and Mailpit (SMTP :1025, UI :8025) (if a `pgdata` volume from before F1.3 exists, run `down -v` once so `init-db.sql` creates the notify, reading_tuvi, identity and payment dbs; test secrets in `deploy/local/.env.example`)
- `scripts/smoke-flow.sh http://localhost:8080 http://localhost:8081` - end-to-end: POST /orders -> notification appears
- `scripts/smoke-chart.sh http://localhost:8082` - POST /tuvi/chart happy path: 12 palaces, lunar.month 2
- `scripts/smoke-astro-chart.sh http://localhost:8086` - POST /astro/chart happy path: 12 bodies, 12 house cusps, school tropical/placidus
- `scripts/smoke-reading-astro.sh http://localhost:8087 [IDENTITY_URL]` - site-scoped guest, saved birth profile, basic reading and daily transits through astro-chart-svc. Checks Placidus fallback and solar houses.
- `scripts/smoke-reading.sh http://localhost:8083 [IDENTITY_URL]` - basic reading (15 sections, last `disclaimer`) + today (4 areas) via reading-tuvi -> chart-svc, then one SIM number check (xem số: numeric `score`, 6 criteria) as a fresh identity-svc guest
- `scripts/smoke-qa.sh` - paid/free tử vi Q&A end to end on the fake provider (needs `postgres redpanda mailpit chart-svc identity-svc reading-tuvi`; bring up with `docker compose -f deploy/local/docker-compose.yml --profile app up -d --build --no-deps <those>`; each run uses a fresh birth time because the free quota is per chart)
- `scripts/smoke-identity-payment.sh [IDENTITY_URL] [PAYMENT_URL] [MAILPIT_URL]` - guest -> magic link (read from Mailpit) -> login -> CREDIT_5 order -> simulated SePay transfer (`scripts/sepay-simulate.sh`) -> credits 6, duplicate delivery changes nothing, then username/password sign-up and login. It also checks isolated astrology mail, credentials, orders and credits for the same email and username. Low-memory subset: `docker compose -f deploy/local/docker-compose.yml --profile app up -d postgres redpanda mailpit identity-svc payment-svc`
- `scripts/smoke-find.sh http://localhost:8088 [IDENTITY_URL]` - Find Anything: password sign-up on site `find`, profile, one post per domain, public reads, list by province, JPEG upload, delete. Subset: `docker compose -f deploy/local/docker-compose.yml --profile app up -d --no-deps postgres redpanda mailpit identity-svc find-svc web-find` (`down -v` once for the new `find` db). web-find (:3003) is a workspace of the root package.json (not yet on `@platform/web-core`): gates like web with `services/web-find` (e2e: `npm ci` at the root, then `npm run e2e` in `services/web-find`) (`docs/runbooks/find.md`)
- `scripts/smoke-web.sh http://localhost:3001` - web: /health/ready 200, /vi contains "Lão Thiên Cơ", /vi/kien-thuc and /robots.txt 200, prints `OK`; web e2e (Playwright + stub upstreams, in CI job `e2e`): `npm run e2e` in services/web. Full-stack e2e (local only, never CI; real stack, password sign-up, Mailpit verification and reset mail, fake LLM, dev payment simulator): bring up `docker compose -f deploy/local/docker-compose.yml --profile app up -d --build --no-deps postgres redpanda mailpit chart-svc reading-tuvi identity-svc payment-svc web`, then `docker run --rm --network host -v "$PWD:/w" -w /w mcr.microsoft.com/playwright:v1.65.1-noble sh -c "npm ci && cd services/web && npx playwright test -c playwright.stack.config.ts"`, then `down -v`. Web env and prod rules: `docs/runbooks/web.md`
- `docker run --rm -v "$PWD:/src:ro" -v npmcache:/root/.npm -e KNOWLEDGE_DIR=/w/knowledge/tuvi node:22-alpine sh -c "mkdir -p /w/services && cd /src && cp -r package.json package-lock.json packages knowledge /w/ && cp -r services/web services/web-astro services/web-find /w/services/ && cd /w && npm ci && for p in packages/web-core services/web; do npm run lint -w \$p && npm run typecheck -w \$p && npm test -w \$p || exit 1; done && npm run build -w services/web && npm run check:bundle -w services/web"` - shared core + web (Next.js) gates; npm workspace, so install at the repo root (same for `services/web-astro` and `services/web-find`); copy, never bind-mount the sources (Vitest times out on the Windows mount); no native Node. Local: web on http://localhost:3001 (`--profile app`)
- `scripts/new-service.sh --lang java|rust --name <name> --port <8086-8999>` - scaffold a stateless HTTP service from `templates/` and register it (Maven/Cargo + Cargo.lock, ci.yml + `ci-gate`, k8s base + e2e overlay, dependabot, compose, OpenAPI stub), not prod; a refused run changes nothing. After the merge published the image and the GHCR package is public: `scripts/new-service.sh --prod <name>` in a follow-up PR (anonymous pull check, then prod overlay + CD SERVICES). Skill `new-service`; test `scripts/test/new-service.test.sh`; CI job `scaffold` renders and builds demo services in its checkout (never commit them)
- `scripts/cargo.sh <args>` (PowerShell: `scripts/cargo.ps1`) - run cargo in the dockerized Rust toolchain: `fmt --check`, `clippy --all-targets -- -D warnings`, `deny check`, `test`
- `docker run --rm -v "$PWD:/w" -w /w alpine/k8s:1.33.4 bash scripts/k8s-validate.sh` - k8s manifests: kustomize build + kubeconform + policy checks + dashboards (CI job `k8s-manifests`; `--self-test` checks the fixtures)
- kind e2e of the full stack (deploy `overlays/e2e`, every smoke script, then `scripts/e2e-observability.sh`: cross-service trace, RED/consumer/outbox/consumer-lag metrics, logs with trace_id, dashboards) runs only in CI job `k8s-e2e` (`.github/workflows/_k8s-e2e.yml`: every push to main, PRs touching `deploy/k8s/**`, `deploy/local/**`, `scripts/**` or the e2e workflow); never run kind locally. On failure read the `k8s-e2e-diagnostics` artifact first
- Prod host and GitOps (go-live order, secrets and GitHub App setup: `docs/runbooks/go-live.md`; ADR 0005). Bootstrap runs only in CI job `bootstrap` or on the prod host, never on the dev machine: `sudo --preserve-env=TS_AUTHKEY infra/bootstrap/bootstrap.sh` then `sudo infra/bootstrap/verify.sh` (`infra/bootstrap/README.md`)
- `scripts/seal-secrets.sh --cert deploy/k8s/overlays/prod/sealed/sealing-cert.crt` - seal `deploy/k8s/overlays/prod/secrets.local/*.env` (gitignored) per `secrets.tsv` into `overlays/prod/sealed/`; then `bash scripts/k8s-validate.sh --require-sealed deploy/k8s/overlays/prod`
- `scripts/public-url` - the public URL of prod (quick tunnel log, else `https://<APP_DOMAIN>`); needs kubectl to prod
- `scripts/pg-restore.sh --db <name> [--stamp latest]` - restore a backup into `<db>_restore_check` (drill); `--target <db> --overwrite` restores over the source on a host move
- `bash scripts/alerts-promtool.sh` - unit tests of the Grafana alert rules' PromQL (pinned promtool image)
- `scripts/verify-deploy.sh --app <apps> --revision <sha> [--no-smoke]` - wait until the Argo CD apps are Synced + Healthy at a commit, then smoke web via a port-forward to Traefik with `Host: <APP_DOMAIN>`; `scripts/deploy-rollback.sh --sha <bump commit> [--push]` restores the last verified deploy (reverts every CD bump since tag `deploy-verified`, which `scripts/deploy-mark-verified.sh` moves on verify success; exit 2 refused, 3 conflict, 4 superseded by a newer deploy); verify-deploy exit 1 = unhealthy (CD reverts), 4 = cluster unreachable (never reverts)
- CI jobs `ops-scripts` (shellcheck, actionlint, action SHA pins, every `scripts/test/*.test.sh`, promtool) and `bootstrap` (bootstrap twice + verify on x86 and ARM runners). Workflow `cd` (`.github/workflows/cd.yml`, after a green `ci` on main): `gate` -> `bump` (prod image tags to `sha-<commit>` as the CD GitHub App) -> `verify-deploy` (over Tailscale; on failure revert + `deploy-failed` issue). Each skips with a `::notice::` until its secrets are set

## Testing
- A test must wait on the observable end state with a deadline, never on "an operation returned 0/empty once" or a fixed sleep. Tight timeouts in a test must not turn a slow first call (fresh Kafka topic, container warm-up) into a failure. Loops end on state, not on a return value. A flake that recurs gets a fix, not a rerun.
- Shell under `set -e -o pipefail` (scripts and every workflow `run:`): never pipe a producer into an early-closing reader (`head`, `grep -q`, `grep -m`, `awk '...; exit'`: SIGPIPE, exit 141); capture first, then `grep -q ... <<<"$x"`. Hard check: `scripts/check-pipe-early-close.sh` (CI job `ops-scripts`); a deliberate case carries a `pipe-ok: <reason>` comment. A probe inside a poll loop that may fail ends in `|| <fallback>`, or the first "not yet" kills the step.
- Web: a change to a page, form or label that an e2e spec uses is done only after `npm run e2e` passed locally in the Playwright image (command under Commands), not just Vitest; first `grep -rn "<label|text|route>" services/web/e2e`. Accessible names match as substrings: a new `aria-label` must not contain an existing field label (`getByLabel('Email')` also hit "Đăng nhập bằng email"). A spec step after logout or a redirecting action waits for the landing URL first.
- A change to Q&A scope, prompt or evidence selection first greps the service ITs, `scripts/smoke-*` and web e2e specs for the questions it changes (`grep -rn "<phrase>" services/*/src/test scripts services/web*/e2e`) and runs what matches; CI-only checks (ITs, kind smoke) encoded the old behaviour twice (lesson 2026-12-11).
- React 19 resets a `<form action={...}>` to its `defaultValue`s after every action: a field that must keep the saved or typed value gets it back from the action state (`key` + `defaultValue`, or state-bound), with a test that submits and then reads the field.

## Lessons loop
Record in `docs/lessons/YYYY-MM-DD-<slug>.md` (template in `docs/lessons/README.md`). Escalation ladder:
1. First occurrence: write the lesson file only.
2. Second occurrence: add a rule to this file (or the relevant skill).
3. If automatable: make it a hard check (lint rule, ArchUnit test, CI step, hook).

Review `docs/lessons/` after each large feature; merge or prune. Personal working preferences of the owner go to Claude memory, not here.

## Never
- Commit secrets (tokens, keys, `.env`, plaintext Kubernetes Secrets; use Sealed Secrets).
- Push to `main` directly (exception: the CD bot, only under `deploy/k8s/overlays/`).
- Skip hooks (`--no-verify`) or bypass signing/CI.
- Write the owner's email or phone anywhere in the repo.
