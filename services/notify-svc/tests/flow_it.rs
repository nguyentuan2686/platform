//! End-to-end tests of the wired service (Postgres 17 + Redpanda via testcontainers). The app runs
//! in-process on a random port.
//!
//! All scenarios share one Postgres and one Redpanda container (weak dev machine) and run
//! sequentially inside a single test, so the containers are started once and removed at the end.
//! Each scenario gets its own database and consumer group; the topic is the real
//! `orders.order-placed.v1`, so a fresh group also sees earlier scenarios' events, which is
//! harmless because assertions are per order id.

use std::borrow::Cow;
use std::future::Future;
use std::sync::Arc;
use std::time::{Duration, Instant};

use anyhow::{ensure, Context as _};
use notify_svc::adapters::db::{self, NotificationRepositoryAdapter};
use notify_svc::adapters::messaging::{PAYMENTS_TOPIC, TOPIC};
use notify_svc::adapters::system::{RandomIds, SystemClock};
use notify_svc::application::NotificationService;
use notify_svc::config::{Config, TelegramConfig};
use notify_svc::domain::{Channel, OrderPlaced};
use rdkafka::admin::{AdminClient, AdminOptions, NewTopic, TopicReplication};
use rdkafka::client::DefaultClientContext;
use rdkafka::message::{Header, OwnedHeaders};
use rdkafka::producer::{FutureProducer, FutureRecord};
use rdkafka::ClientConfig;
use sqlx::PgPool;
use testcontainers::core::{ContainerPort, ContainerState, ExecCommand, WaitFor};
use testcontainers::runners::AsyncRunner;
use testcontainers::{ContainerAsync, Image, ImageExt, TestcontainersError};
use testcontainers_modules::postgres::Postgres as PostgresImage;
use tokio::io::{AsyncReadExt as _, AsyncWriteExt as _};
use tokio::net::{TcpListener, TcpStream};
use tokio::task::JoinHandle;
use tokio_util::sync::CancellationToken;
use uuid::Uuid;

const TRACEPARENT: &str = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";

// ---------------------------------------------------------------------------------------------
// Redpanda image (same as platform-core's consumer IT): the advertised address must contain the
// mapped host port, known only after start, so the container waits for a start script.
// ---------------------------------------------------------------------------------------------

const KAFKA_PORT: ContainerPort = ContainerPort::Tcp(9092);

#[derive(Debug, Clone, Default)]
struct Redpanda;

#[allow(clippy::unnecessary_literal_bound)] // signatures fixed by the `Image` trait
impl Image for Redpanda {
    fn name(&self) -> &str {
        "docker.redpanda.com/redpandadata/redpanda"
    }

    fn tag(&self) -> &str {
        "v26.1.1"
    }

    fn ready_conditions(&self) -> Vec<WaitFor> {
        vec![WaitFor::message_on_stdout("waiting for start script")]
    }

    fn entrypoint(&self) -> Option<&str> {
        Some("/bin/sh")
    }

    fn cmd(&self) -> impl IntoIterator<Item = impl Into<Cow<'_, str>>> {
        [
            "-c",
            "echo 'waiting for start script'; \
             while [ ! -f /tmp/start.sh ]; do sleep 0.1; done; exec sh /tmp/start.sh",
        ]
    }

    fn expose_ports(&self) -> &[ContainerPort] {
        &[KAFKA_PORT]
    }

    fn exec_after_start(
        &self,
        cs: ContainerState,
    ) -> Result<Vec<ExecCommand>, TestcontainersError> {
        let advertised = format!("{}:{}", cs.host(), cs.host_port_ipv4(KAFKA_PORT)?);
        let script = format!(
            "exec /entrypoint.sh redpanda start --smp 1 --memory 512M --overprovisioned \
             --check=false --node-id 0 --kafka-addr PLAINTEXT://0.0.0.0:9092 \
             --advertise-kafka-addr PLAINTEXT://{advertised}"
        );
        let write = format!("echo '{script}' > /tmp/start.tmp && mv /tmp/start.tmp /tmp/start.sh");
        Ok(vec![ExecCommand::new(["sh", "-c", write.as_str()])
            .with_container_ready_conditions(vec![
                WaitFor::message_on_stderr("Successfully started Redpanda!"),
            ])])
    }
}

// ---------------------------------------------------------------------------------------------
// Shared environment and helpers
// ---------------------------------------------------------------------------------------------

struct Env {
    _pg: ContainerAsync<PostgresImage>,
    pg_base: String,
    kafka: String,
    _redpanda: ContainerAsync<Redpanda>,
}

impl Env {
    async fn start() -> anyhow::Result<Self> {
        let (pg, redpanda) = tokio::try_join!(
            PostgresImage::default().with_tag("17-alpine").start(),
            Redpanda.start()
        )?;
        let pg_base = format!(
            "postgres://postgres:postgres@{}:{}",
            pg.get_host().await?,
            pg.get_host_port_ipv4(5432).await?
        );
        let kafka = format!(
            "{}:{}",
            redpanda.get_host().await?,
            redpanda.get_host_port_ipv4(KAFKA_PORT).await?
        );
        let admin: AdminClient<DefaultClientContext> = ClientConfig::new()
            .set("bootstrap.servers", &kafka)
            .create()?;
        for r in admin
            .create_topics(
                &[
                    NewTopic::new(TOPIC, 1, TopicReplication::Fixed(1)),
                    NewTopic::new(PAYMENTS_TOPIC, 1, TopicReplication::Fixed(1)),
                ],
                &AdminOptions::new(),
            )
            .await?
        {
            r.map_err(|(t, e)| anyhow::anyhow!("create topic {t}: {e}"))?;
        }
        Ok(Self {
            _pg: pg,
            pg_base,
            kafka,
            _redpanda: redpanda,
        })
    }

    /// URL of a freshly created, empty database.
    async fn new_db_url(&self) -> anyhow::Result<String> {
        let name = format!("t_{}", Uuid::new_v4().simple());
        let admin = PgPool::connect(&format!("{}/postgres", self.pg_base)).await?;
        sqlx::query(sqlx::AssertSqlSafe(format!("CREATE DATABASE {name}")))
            .execute(&admin)
            .await?;
        admin.close().await;
        Ok(format!("{}/{name}", self.pg_base))
    }

    async fn produce(&self, payload: &[u8], traceparent: Option<&str>) -> anyhow::Result<()> {
        self.produce_to(TOPIC, "OrderPlaced", payload, traceparent)
            .await
    }

    async fn produce_to(
        &self,
        topic: &str,
        event_type: &str,
        payload: &[u8],
        traceparent: Option<&str>,
    ) -> anyhow::Result<()> {
        let producer: FutureProducer = ClientConfig::new()
            .set("bootstrap.servers", &self.kafka)
            .set("message.timeout.ms", "10000")
            .create()?;
        let mut headers = OwnedHeaders::new().insert(Header {
            key: "event_type",
            value: Some(event_type),
        });
        if let Some(tp) = traceparent {
            headers = headers.insert(Header {
                key: "traceparent",
                value: Some(tp),
            });
        }
        producer
            .send(
                FutureRecord::to(topic)
                    .key("order")
                    .payload(payload)
                    .headers(headers),
                Duration::from_secs(10),
            )
            .await
            .map_err(|(e, _)| e)
            .context("produce")?;
        Ok(())
    }
}

/// Nothing listens on port 9: Telegram off, Prometheus/Grafana unreachable (the summary then waits or has gaps).
const NOWHERE: &str = "http://127.0.0.1:9";

fn config(db_url: String, kafka: &str) -> Config {
    Config {
        db_url,
        kafka_bootstrap_servers: kafka.to_owned(),
        port: 0,
        kafka_group_id: format!("g-{}", Uuid::new_v4().simple()),
        service_name: "notify-svc".to_owned(),
        payments_group_id: format!("p-{}", Uuid::new_v4().simple()),
        telegram: None,
        telegram_api_url: NOWHERE.to_owned(),
        prometheus_url: NOWHERE.to_owned(),
        grafana_url: NOWHERE.to_owned(),
        grafana_user: "admin".to_owned(),
        grafana_password: None,
        gdrive: None,
        gdrive_missing: notify_svc::config::GDRIVE_KEYS.to_vec(),
    }
}

/// Fake Telegram Bot API: records every sent text; its base URL.
async fn fake_telegram() -> anyhow::Result<(String, Arc<std::sync::Mutex<Vec<String>>>)> {
    use axum::routing::post;
    let texts: Arc<std::sync::Mutex<Vec<String>>> = Arc::default();
    let seen = texts.clone();
    let app = axum::Router::new().route(
        "/botTEST-TOKEN/sendMessage",
        post(move |axum::Json(b): axum::Json<serde_json::Value>| {
            let seen = seen.clone();
            async move {
                seen.lock()
                    .unwrap()
                    .push(b["text"].as_str().unwrap_or_default().to_owned());
                axum::Json(serde_json::json!({"ok": true}))
            }
        }),
    );
    let listener = TcpListener::bind("127.0.0.1:0").await?;
    let url = format!("http://{}", listener.local_addr()?);
    tokio::spawn(async move { axum::serve(listener, app).await });
    Ok((url, texts))
}

/// `PaymentSucceeded` envelope as payment-svc publishes it (contract v1).
fn payment_envelope(
    event_id: Uuid,
    order_id: Uuid,
    product: &str,
    amount: &str,
    paid_at: time::OffsetDateTime,
) -> Vec<u8> {
    let paid_at = paid_at
        .format(&time::format_description::well_known::Rfc3339)
        .expect("formattable");
    serde_json::to_vec(&serde_json::json!({
        "event_id": event_id,
        "event_type": "PaymentSucceeded",
        "occurred_at": paid_at,
        "data": {
            "order_id": order_id, "order_code": "TV1", "account_id": Uuid::new_v4(),
            "product_code": product, "site": "tuvi", "amount": amount, "currency": "VND",
            "provider": "SEPAY", "paid_at": paid_at, "chart_profile_id": null
        },
    }))
    .expect("serializable")
}

/// Envelope as order-svc's outbox relay publishes it.
fn envelope(event_id: Uuid, order_id: Uuid, total: &str) -> Vec<u8> {
    serde_json::to_vec(&serde_json::json!({
        "event_id": event_id,
        "event_type": "OrderPlaced",
        "occurred_at": "2026-11-24T10:15:30.123456Z",
        "data": {
            "order_id": order_id,
            "customer_id": "cust-1",
            "total": total,
            "item_count": 2
        },
    }))
    .expect("serializable")
}

struct RunningApp {
    addr: std::net::SocketAddr,
    shutdown: CancellationToken,
    task: JoinHandle<anyhow::Result<()>>,
}

impl RunningApp {
    async fn start(cfg: Config) -> anyhow::Result<Self> {
        let listener = TcpListener::bind("127.0.0.1:0").await?;
        let addr = listener.local_addr()?;
        let shutdown = CancellationToken::new();
        let task = tokio::spawn(notify_svc::app::serve(cfg, listener, shutdown.clone()));
        Ok(Self {
            addr,
            shutdown,
            task,
        })
    }

    async fn get(&self, path: &str) -> anyhow::Result<(u16, serde_json::Value)> {
        http_get(self.addr, path).await
    }

    /// Cancels and expects a clean, prompt exit.
    async fn stop(self) -> anyhow::Result<()> {
        self.shutdown.cancel();
        tokio::time::timeout(Duration::from_secs(10), self.task)
            .await
            .context("app did not stop within 10s")??
            .context("app returned an error")
    }
}

/// Minimal HTTP/1.1 GET (no client crate needed); returns status and JSON body.
async fn http_get(
    addr: std::net::SocketAddr,
    path: &str,
) -> anyhow::Result<(u16, serde_json::Value)> {
    let mut stream = TcpStream::connect(addr).await?;
    let req = format!("GET {path} HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n");
    stream.write_all(req.as_bytes()).await?;
    let mut raw = Vec::new();
    stream.read_to_end(&mut raw).await?;
    let text = String::from_utf8(raw)?;
    let (head, body) = text.split_once("\r\n\r\n").context("no header end")?;
    let status: u16 = head
        .split_whitespace()
        .nth(1)
        .context("no status")?
        .parse()?;
    let body = if body.is_empty() {
        serde_json::Value::Null
    } else {
        serde_json::from_str(body).with_context(|| format!("body {body:?}"))?
    };
    Ok((status, body))
}

async fn wait_for<F, Fut>(what: &str, within: Duration, mut check: F) -> anyhow::Result<()>
where
    F: FnMut() -> Fut,
    Fut: Future<Output = anyhow::Result<bool>>,
{
    let deadline = Instant::now() + within;
    loop {
        match check().await {
            Ok(true) => return Ok(()),
            Ok(false) | Err(_) if Instant::now() < deadline => {
                tokio::time::sleep(Duration::from_millis(200)).await;
            }
            Ok(false) => anyhow::bail!("timed out after {within:?} waiting for {what}"),
            Err(e) => return Err(e.context(format!("waiting for {what}"))),
        }
    }
}

async fn listed_orders(app: &RunningApp) -> anyhow::Result<Vec<String>> {
    let (status, body) = app.get("/notifications?limit=200").await?;
    ensure!(status == 200, "GET /notifications -> {status}: {body}");
    Ok(body
        .as_array()
        .context("array")?
        .iter()
        .filter_map(|n| n["orderId"].as_str().map(str::to_owned))
        .collect())
}

/// Waits until the app's consumer has joined its group and processed something (a warm-up event),
/// so the 10s budget below measures processing, not the group join.
async fn warm_up(env: &Env, app: &RunningApp) -> anyhow::Result<()> {
    let order = Uuid::new_v4();
    env.produce(&envelope(Uuid::new_v4(), order, "1.00"), None)
        .await?;
    wait_for("warm-up event listed", Duration::from_secs(60), || async {
        Ok(listed_orders(app).await?.contains(&order.to_string()))
    })
    .await
}

async fn count_rows(db_url: &str, order: Uuid) -> anyhow::Result<i64> {
    let pool = PgPool::connect(db_url).await?;
    let n = sqlx::query_scalar("SELECT count(*) FROM notifications WHERE order_id = $1")
        .bind(order)
        .fetch_one(&pool)
        .await?;
    pool.close().await;
    Ok(n)
}

// ---------------------------------------------------------------------------------------------
// Scenarios
// ---------------------------------------------------------------------------------------------

/// `NotificationService::record` + the SQL adapter against the real schema.
async fn record_and_list_against_real_db(env: &Env) -> anyhow::Result<()> {
    let pool = db::connect(&env.new_db_url().await?).await?;
    db::migrate(&pool).await?;
    db::migrate(&pool).await?; // idempotent

    let timeout: String = sqlx::query_scalar("SHOW statement_timeout")
        .fetch_one(&pool)
        .await?;
    ensure!(timeout == "10s", "statement_timeout = {timeout}");

    let service = NotificationService::new(
        NotificationRepositoryAdapter::new(pool.clone()),
        Arc::new(SystemClock),
        Arc::new(RandomIds),
    );
    let mut recorded = Vec::new();
    for i in 0..3u32 {
        let e = OrderPlaced {
            order_id: Uuid::new_v4(),
            customer_id: format!("c-{i}"),
            total: "10.00".into(),
            item_count: i + 1,
        };
        let mut tx = pool.begin().await?;
        recorded.push(service.record(&mut tx, &e).await?);
        tx.commit().await?;
        tokio::time::sleep(Duration::from_millis(5)).await;
    }
    let listed = service.list(Some(2)).await?;
    ensure!(listed.len() == 2, "limit honoured");
    ensure!(listed[0] == recorded[2], "newest first: {:?}", listed[0]);
    ensure!(listed[1] == recorded[1], "second newest");
    ensure!(listed[0].channel() == Channel::Log, "channel round-trips");

    // Rolled-back transaction leaves no row.
    let e = OrderPlaced {
        order_id: Uuid::new_v4(),
        customer_id: "c".into(),
        total: "1.00".into(),
        item_count: 1,
    };
    let mut tx = pool.begin().await?;
    service.record(&mut tx, &e).await?;
    tx.rollback().await?;
    ensure!(
        service.list(None).await?.len() == 3,
        "rollback discarded the row"
    );

    let ready = db::PgReadiness::new(pool.clone());
    ensure!(
        platform_core::http::ReadinessCheck::ready(&ready).await,
        "ready"
    );
    pool.close().await;
    ensure!(
        !platform_core::http::ReadinessCheck::ready(&ready).await,
        "closed pool is not ready"
    );
    Ok(())
}

async fn consumes_order_placed_end_to_end(env: &Env) -> anyhow::Result<()> {
    let app = RunningApp::start(config(env.new_db_url().await?, &env.kafka)).await?;
    let outcome = async {
        warm_up(env, &app).await?;
        let (status, body) = app.get("/health/ready").await?;
        ensure!(status == 200, "ready -> {status}: {body}");

        let order = Uuid::new_v4();
        env.produce(&envelope(Uuid::new_v4(), order, "25.50"), Some(TRACEPARENT))
            .await?;
        wait_for("order listed", Duration::from_secs(10), || async {
            Ok(listed_orders(&app).await?.contains(&order.to_string()))
        })
        .await?;
        let (_, body) = app.get("/notifications?limit=1").await?;
        ensure!(
            body[0]["orderId"] == order.to_string(),
            "newest first: {body}"
        );
        ensure!(
            body[0]["message"] == format!("Order {order} placed: 2 item(s), total 25.50"),
            "message: {body}"
        );
        Ok(())
    }
    .await;
    app.stop().await?;
    outcome
}

async fn duplicate_event_id_yields_one_row(env: &Env) -> anyhow::Result<()> {
    let db_url = env.new_db_url().await?;
    let app = RunningApp::start(config(db_url.clone(), &env.kafka)).await?;
    let outcome = async {
        warm_up(env, &app).await?;
        let (event_id, order) = (Uuid::new_v4(), Uuid::new_v4());
        let payload = envelope(event_id, order, "5.00");
        env.produce(&payload, None).await?;
        env.produce(&payload, None).await?;
        // A later marker event proves both copies were consumed (single partition, in order).
        let marker = Uuid::new_v4();
        env.produce(&envelope(Uuid::new_v4(), marker, "1.00"), None)
            .await?;
        wait_for("marker listed", Duration::from_secs(10), || async {
            Ok(listed_orders(&app).await?.contains(&marker.to_string()))
        })
        .await?;
        let rows = count_rows(&db_url, order).await?;
        ensure!(rows == 1, "duplicate produced {rows} rows");
        Ok(())
    }
    .await;
    app.stop().await?;
    outcome
}

async fn invalid_data_is_skipped_and_consumer_continues(env: &Env) -> anyhow::Result<()> {
    let db_url = env.new_db_url().await?;
    let app = RunningApp::start(config(db_url.clone(), &env.kafka)).await?;
    let outcome = async {
        warm_up(env, &app).await?;
        let bad_total = Uuid::new_v4();
        env.produce(&envelope(Uuid::new_v4(), bad_total, "abc"), None)
            .await?;
        let missing_field = serde_json::to_vec(&serde_json::json!({
            "event_id": Uuid::new_v4(),
            "event_type": "OrderPlaced",
            "occurred_at": "2026-11-24T10:15:30Z",
            "data": {"order_id": Uuid::new_v4()}
        }))?;
        env.produce(&missing_field, None).await?;
        // Valid JSON and domain-valid, but Postgres rejects NUL in text (SQLSTATE 22021).
        let nul_customer = Uuid::new_v4();
        let nul_event = serde_json::to_vec(&serde_json::json!({
            "event_id": Uuid::new_v4(),
            "event_type": "OrderPlaced",
            "occurred_at": "2026-11-24T10:15:30Z",
            "data": {"order_id": nul_customer, "customer_id": "c\u{0}1",
                     "total": "1.00", "item_count": 1}
        }))?;
        env.produce(&nul_event, None).await?;
        let good = Uuid::new_v4();
        env.produce(&envelope(Uuid::new_v4(), good, "3.00"), None)
            .await?;
        wait_for(
            "valid event after invalid ones",
            Duration::from_secs(10),
            || async { Ok(listed_orders(&app).await?.contains(&good.to_string())) },
        )
        .await?;
        ensure!(
            count_rows(&db_url, bad_total).await? == 0,
            "invalid total stored"
        );
        ensure!(
            count_rows(&db_url, nul_customer).await? == 0,
            "NUL customer_id stored"
        );
        Ok(())
    }
    .await;
    app.stop().await?;
    outcome
}

async fn kafka_unavailable_http_still_serves(env: &Env) -> anyhow::Result<()> {
    let started = Instant::now();
    let app = RunningApp::start(config(env.new_db_url().await?, "127.0.0.1:1")).await?;
    let outcome = async {
        wait_for("/health/live 200", Duration::from_secs(5), || async {
            Ok(app.get("/health/live").await?.0 == 200)
        })
        .await?;
        eprintln!(
            "  /health/live 200 after {}ms with Kafka down",
            started.elapsed().as_millis()
        );
        let (status, body) = app.get("/notifications").await?;
        ensure!(
            status == 200 && body == serde_json::json!([]),
            "{status}: {body}"
        );
        let (status, _) = app.get("/health/ready").await?;
        ensure!(status == 200, "ready reflects DB only");
        ensure!(!app.task.is_finished(), "app still running");
        Ok(())
    }
    .await;
    app.stop().await?;
    outcome
}

async fn missing_database_fails_fast(env: &Env) -> anyhow::Result<()> {
    let url = format!("{}/does_not_exist", env.pg_base);
    let app = RunningApp::start(config(url, &env.kafka)).await?;
    let res = tokio::time::timeout(Duration::from_secs(15), app.task)
        .await
        .context("app did not fail within 15s")??;
    ensure!(res.is_err(), "startup must fail without a database");
    Ok(())
}

async fn scalar(db_url: &str, sql: &'static str) -> anyhow::Result<i64> {
    let pool = PgPool::connect(db_url).await?;
    let n = sqlx::query_scalar(sql).fetch_one(&pool).await?;
    pool.close().await;
    Ok(n)
}

/// A top-up arrives three times (same event twice, then a new event id for the same order) next to an old replayed
/// payment: one payments row per order and exactly one Telegram message (the recent one). Nothing else reaches
/// Telegram: the daily report goes to Google Drive only.
async fn payment_succeeded_is_recorded_and_announced_once(env: &Env) -> anyhow::Result<()> {
    let db_url = env.new_db_url().await?;
    let (telegram_url, texts) = fake_telegram().await?;
    let mut cfg = config(db_url.clone(), &env.kafka);
    cfg.telegram = Some(TelegramConfig {
        bot_token: "TEST-TOKEN".into(),
        chat_id: "1".into(),
    });
    cfg.telegram_api_url = telegram_url;
    let app = RunningApp::start(cfg).await?;
    let outcome = async {
        let now = time::OffsetDateTime::now_utc();
        let (event, order, old_order) = (Uuid::new_v4(), Uuid::new_v4(), Uuid::new_v4());
        let fresh = payment_envelope(event, order, "CREDIT_5", "50000.00", now);
        env.produce_to(PAYMENTS_TOPIC, "PaymentSucceeded", &fresh, None)
            .await?;
        env.produce_to(PAYMENTS_TOPIC, "PaymentSucceeded", &fresh, None)
            .await?;
        let again = payment_envelope(Uuid::new_v4(), order, "CREDIT_5", "50000.00", now);
        env.produce_to(PAYMENTS_TOPIC, "PaymentSucceeded", &again, None)
            .await?;
        let old = payment_envelope(
            Uuid::new_v4(),
            old_order,
            "CREDIT_1",
            "10000.00",
            now - time::Duration::hours(3),
        );
        env.produce_to(PAYMENTS_TOPIC, "PaymentSucceeded", &old, None)
            .await?;

        // the consumer group join dominates: same budget as the order warm-up
        wait_for("both payments stored", Duration::from_secs(60), || async {
            Ok(scalar(&db_url, "SELECT count(*) FROM payments").await? == 2)
        })
        .await?;
        let topup = |t: &String| t.starts_with("💰 Nạp tiền");
        wait_for("top-up message sent", Duration::from_secs(30), || async {
            Ok(texts.lock().unwrap().iter().any(topup))
        })
        .await?;
        let sent: Vec<String> = texts
            .lock()
            .unwrap()
            .iter()
            .filter(|t| topup(t))
            .cloned()
            .collect();
        ensure!(sent.len() == 1, "exactly one top-up message: {sent:?}");
        let all = texts.lock().unwrap().clone();
        ensure!(all.len() == 1, "only the top-up reaches Telegram: {all:?}");
        ensure!(
            sent[0].contains("Gói: CREDIT_5 (5 lượt)\nSố tiền: 50.000đ\nLúc: "),
            "text: {}",
            sent[0]
        );
        ensure!(
            scalar(
                &db_url,
                "SELECT count(*) FROM telegram_outbox WHERE status = 'pending'"
            )
            .await?
                == 0,
            "outbox drained"
        );
        Ok(())
    }
    .await;
    app.stop().await?;
    outcome
}

/// The daily report's Postgres side: one `daily_reports` row per day (a second record of the day is ignored), and
/// revenue summed per package for a half-open window.
async fn report_log_and_revenue_against_real_db(env: &Env) -> anyhow::Result<()> {
    use notify_svc::adapters::db::TelegramStoreAdapter;
    use notify_svc::application::{PaymentRepositoryPort, ReportLogPort};
    use time::macros::{date, datetime};

    let pool = db::connect(&env.new_db_url().await?).await?;
    db::migrate(&pool).await?;
    let store = TelegramStoreAdapter::new(pool.clone());
    let day = date!(2026 - 11 - 28);
    let now = datetime!(2026-11-28 16:00 UTC);
    ensure!(!store.is_done(day).await?, "fresh day");
    store.record(day, "skipped_no_drive", 12_345, now).await?;
    store.record(day, "uploaded", 1, now).await?;
    ensure!(store.is_done(day).await?, "recorded");
    let status: String = sqlx::query_scalar("SELECT status FROM daily_reports WHERE day = $1")
        .bind(day)
        .fetch_one(&pool)
        .await?;
    ensure!(status == "skipped_no_drive", "first record kept: {status}");

    for (order, product, minor, paid) in [
        (
            1u128,
            "CREDIT_5",
            5_000_000i64,
            datetime!(2026-11-27 17:00 UTC),
        ),
        (2, "CREDIT_5", 5_000_000, datetime!(2026-11-28 15:59 UTC)),
        (3, "CREDIT_1", 1_000_000, datetime!(2026-11-28 16:00 UTC)), // at `to`: excluded
    ] {
        sqlx::query("INSERT INTO payments (order_id, product_code, amount_minor, currency, paid_at) VALUES ($1, $2, $3, 'VND', $4)")
            .bind(Uuid::from_u128(order))
            .bind(product)
            .bind(minor)
            .bind(paid)
            .execute(&pool)
            .await?;
    }
    let lines = store
        .revenue(
            datetime!(2026-11-27 17:00 UTC),
            datetime!(2026-11-28 16:00 UTC),
        )
        .await?;
    ensure!(
        lines.len() == 1
            && lines[0].product_code == "CREDIT_5"
            && lines[0].count == 2
            && lines[0].total.minor == 10_000_000,
        "revenue: {lines:?}"
    );
    pool.close().await;
    Ok(())
}

macro_rules! scenario {
    ($env:expr, $failures:expr, $name:ident) => {{
        let t = Instant::now();
        let res = $name($env).await;
        eprintln!(
            "scenario {} ... {} ({:.1}s)",
            stringify!($name),
            if res.is_ok() { "ok" } else { "FAILED" },
            t.elapsed().as_secs_f64()
        );
        if let Err(e) = res {
            $failures.push(format!("{}: {e:#}", stringify!($name)));
        }
    }};
}

#[test]
fn notify_svc_flow_integration() {
    let rt = tokio::runtime::Builder::new_multi_thread()
        .worker_threads(2)
        .enable_all()
        .build()
        .expect("runtime");
    rt.block_on(async {
        let started = Instant::now();
        let env = Env::start().await.expect("containers start");
        eprintln!(
            "containers ready in {:.1}s",
            started.elapsed().as_secs_f64()
        );
        let mut failures: Vec<String> = Vec::new();
        scenario!(&env, failures, record_and_list_against_real_db);
        scenario!(&env, failures, report_log_and_revenue_against_real_db);
        scenario!(&env, failures, kafka_unavailable_http_still_serves);
        scenario!(&env, failures, missing_database_fails_fast);
        scenario!(&env, failures, consumes_order_placed_end_to_end);
        scenario!(&env, failures, duplicate_event_id_yields_one_row);
        scenario!(
            &env,
            failures,
            invalid_data_is_skipped_and_consumer_continues
        );
        scenario!(
            &env,
            failures,
            payment_succeeded_is_recorded_and_announced_once
        );
        eprintln!("flow IT total {:.1}s", started.elapsed().as_secs_f64());
        assert!(
            failures.is_empty(),
            "failed scenarios:\n{}",
            failures.join("\n")
        );
    });
}
