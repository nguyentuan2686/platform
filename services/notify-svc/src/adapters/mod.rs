//! Adapters: HTTP API, Postgres persistence, Kafka consumers, outbound HTTP (Telegram, Google Drive), the daily
//! report's sources (Prometheus, Grafana) and its xlsx writer, and system clock/ids.
pub mod db;
pub mod gdrive;
pub mod http;
pub mod messaging;
pub mod outbound;
pub mod report_source;
pub mod system;
pub mod xlsx;
