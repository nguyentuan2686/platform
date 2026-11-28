# A workspace reqwest feature broke the OTLP exporter of every Rust binary

- Date: 2026-11-28
- Tags: build | test

## Symptom
PR #71 CI: `chart-svc`, `astro-chart-svc` and `notify-svc` `verify` failed in
`platform-core --test exporter_log_throttle` with "No rustls crypto provider is configured". In kind,
notify-svc crash-looped at startup with `building OTLP span exporter: ... blocking HTTP client panicked`.

## Root cause
notify-svc added `reqwest` with `rustls-no-provider` (TLS for Telegram/Drive on ring). Cargo unifies a
crate's features across the build, so the reqwest that opentelemetry-otlp uses for its blocking client got
rustls too. With `rustls-no-provider`, any reqwest client built before a process-wide provider is
installed panics. notify-svc installed ring only when it built its own client, which happens after
`telemetry::init` builds the exporter. Local checks ran `-p notify-svc` and never `test --workspace`, and
no notify-svc test calls `telemetry::init` with an OTLP endpoint.

## Fix
`platform_core::telemetry::install_crypto_provider()` (ring, idempotent) runs first in `telemetry::init`.
The exporter test calls it before building its exporter. notify-svc's `http_client()` uses it too.

## How to catch earlier
After changing workspace dependencies or features, run `scripts/cargo.sh test --workspace`, the same as
CI, not only the touched package. Shared crates see the union of all features.

## Escalation
none (first occurrence)
