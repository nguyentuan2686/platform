//! The daily report's numbers from Prometheus (instant and range queries) and Grafana (alert state history), both
//! inside the cluster and read-only. Every query is a fixed string: nothing from a request or a user goes into it.

use std::collections::BTreeMap;

use anyhow::Context as _;
use async_trait::async_trait;
use serde::Deserialize;
use serde_json::Value;
use time::{Duration, OffsetDateTime};

use crate::application::ReportSourcePort;
use crate::domain::report::{
    AlertSpan, ContainerHealth, ContainerUsage, DiskUsage, ExhaustedWindow, HourSeries, Llm,
    ProviderLlm, Resolution,
};

/// Namespaces whose containers the report covers.
const NS: &str = r#"k8s_namespace_name=~"apps|data|observability|edge""#;
/// Route groups of the Lưu lượng sheet: (name, selector).
pub const ROUTE_GROUPS: [(&str, &str); 4] = [
    (
        "Trang web",
        r#"job="web", http_route!~"/api/.*|/health/.*""#,
    ),
    ("/api/xem-so", r#"job="web", http_route=~"/api/xem-so.*""#),
    ("Hỏi đáp", r#"job="web", http_route=~"/api/qa.*""#),
    (
        "Thanh toán",
        r#"job="payment-svc", http_route!~"/health/.*""#,
    ),
];
/// Days of history the anomaly rule compares with.
pub const HISTORY_DAYS: usize = 7;

pub struct ClusterReportSource {
    client: reqwest::Client,
    prometheus: String,
    grafana: String,
    /// Basic auth for Grafana's API (user, password); `None`: no credentials (Grafana then answers 401).
    grafana_login: Option<(String, String)>,
}

type Sample = (Value, f64);

#[derive(Deserialize)]
struct PromResponse {
    status: String,
    data: PromData,
}
#[derive(Deserialize)]
struct PromData {
    result: Vec<PromSeries>,
}
#[derive(Deserialize)]
struct PromSeries {
    metric: Value,
    #[serde(default)]
    value: Option<(f64, String)>,
    #[serde(default)]
    values: Vec<(f64, String)>,
}

fn parse(v: &str) -> f64 {
    v.parse::<f64>().unwrap_or(f64::NAN)
}

fn finite(v: f64) -> Option<f64> {
    v.is_finite().then_some(v)
}

fn label(l: &Value, k: &str) -> String {
    l[k].as_str().unwrap_or_default().to_owned()
}

/// `[86400s]`: the window from `from` to `to`, at least one second.
fn window(from: OffsetDateTime, to: OffsetDateTime) -> String {
    format!("{}s", (to - from).whole_seconds().max(1))
}

impl ClusterReportSource {
    pub fn new(client: reqwest::Client, prometheus_url: &str, grafana_url: &str) -> Self {
        Self {
            client,
            prometheus: prometheus_url.trim_end_matches('/').to_owned(),
            grafana: grafana_url.trim_end_matches('/').to_owned(),
            grafana_login: None,
        }
    }

    /// Grafana's login (anonymous access is off in the cluster); no password: call without credentials.
    #[must_use]
    pub fn with_grafana_login(mut self, user: &str, password: Option<&str>) -> Self {
        self.grafana_login = password.map(|p| (user.to_owned(), p.to_owned()));
        self
    }

    async fn prom(&self, path: &str, params: &[(&str, String)]) -> anyhow::Result<Vec<PromSeries>> {
        let res: PromResponse = self
            .client
            .get(format!("{}{path}", self.prometheus))
            .query(params)
            .send()
            .await
            .map_err(reqwest::Error::without_url)
            .context("prometheus query")?
            .error_for_status()
            .map_err(reqwest::Error::without_url)
            .context("prometheus query")?
            .json()
            .await
            .map_err(reqwest::Error::without_url)
            .context("prometheus response")?;
        if res.status != "success" {
            anyhow::bail!("prometheus answered status {}", res.status);
        }
        Ok(res.data.result)
    }

    /// Instant query at `at`.
    async fn instant(&self, q: &str, at: OffsetDateTime) -> anyhow::Result<Vec<Sample>> {
        let rows = self
            .prom(
                "/api/v1/query",
                &[
                    ("query", q.to_owned()),
                    ("time", at.unix_timestamp().to_string()),
                ],
            )
            .await?;
        Ok(rows
            .into_iter()
            .filter_map(|s| s.value.map(|(_, v)| (s.metric, parse(&v))))
            .collect())
    }

    /// Range query `[start, end]` every hour; per series its (unix seconds, value) points.
    async fn hourly(
        &self,
        q: &str,
        start: OffsetDateTime,
        end: OffsetDateTime,
    ) -> anyhow::Result<Vec<(Value, Vec<(i64, f64)>)>> {
        let rows = self
            .prom(
                "/api/v1/query_range",
                &[
                    ("query", q.to_owned()),
                    ("start", start.unix_timestamp().to_string()),
                    ("end", end.unix_timestamp().to_string()),
                    ("step", "3600".to_owned()),
                ],
            )
            .await?;
        Ok(rows
            .into_iter()
            .map(|s| {
                // Prometheus timestamps are whole seconds here (step 3600 from a whole second).
                #[allow(clippy::cast_possible_truncation)]
                let pts = s
                    .values
                    .iter()
                    .map(|(t, v)| (t.round() as i64, parse(v)))
                    .collect();
                (s.metric, pts)
            })
            .collect())
    }

    /// `{key labels -> value}` of an instant query.
    async fn by(
        &self,
        q: &str,
        at: OffsetDateTime,
        keys: &[&str],
    ) -> anyhow::Result<BTreeMap<Vec<String>, f64>> {
        Ok(self
            .instant(q, at)
            .await?
            .into_iter()
            .map(|(l, v)| (keys.iter().map(|k| label(&l, k)).collect(), v))
            .collect())
    }
}

/// Pairs Grafana alert-state annotations into spans: Alerting opens one per alert and label set, the next Normal
/// closes it. A Normal whose alert opened before `from` starts the span at `from`; spans still open have no end.
#[must_use]
pub fn pair_alerts(
    items: &[Value],
    from: OffsetDateTime,
) -> Vec<(String, OffsetDateTime, Option<OffsetDateTime>)> {
    let mut sorted: Vec<&Value> = items.iter().collect();
    sorted.sort_by_key(|a| a["time"].as_i64().unwrap_or(0));
    let mut open: BTreeMap<String, (String, OffsetDateTime)> = BTreeMap::new();
    let mut spans = Vec::new();
    for a in sorted {
        let Some(t) = a["time"].as_i64().and_then(|ms| {
            OffsetDateTime::from_unix_timestamp_nanos(i128::from(ms) * 1_000_000).ok()
        }) else {
            continue;
        };
        let name = a["alertName"].as_str().unwrap_or("?").to_owned();
        let mut tags: Vec<&str> = a["tags"]
            .as_array()
            .map_or_default(|v| v.iter().filter_map(Value::as_str).collect());
        tags.sort_unstable();
        let key = format!("{}|{}", a["alertId"], tags.join(","));
        let new = a["newState"].as_str().unwrap_or_default();
        let prev = a["prevState"].as_str().unwrap_or_default();
        if new.starts_with("Alerting") {
            open.entry(key).or_insert((name, t));
        } else if prev.starts_with("Alerting") {
            let (name, start) = open.remove(&key).unwrap_or((name, from));
            spans.push((name, start, Some(t)));
        }
    }
    spans.extend(open.into_values().map(|(name, start)| (name, start, None)));
    spans.sort_by_key(|s| s.1);
    spans
}

/// Hour `h` of the report day and of each of the `days` days before it, from hourly `increase(...[1h])` points
/// (the point at `t` covers `(t - 1h, t]`). `history[d][h]` is `None` when Prometheus had no point then.
#[must_use]
pub fn shape_hours(
    points: &[(i64, f64)],
    from: OffsetDateTime,
    hours: usize,
    days: usize,
) -> (Vec<f64>, Vec<Vec<Option<f64>>>) {
    let at: BTreeMap<i64, f64> = points
        .iter()
        .filter(|(_, v)| v.is_finite())
        .copied()
        .collect();
    let point = |day_offset: usize, h: usize| {
        let d = i64::try_from(day_offset).unwrap_or(0);
        let hh = i64::try_from(h).unwrap_or(0);
        at.get(&(from - Duration::days(d) + Duration::hours(hh + 1)).unix_timestamp())
            .copied()
    };
    let today = (0..hours).map(|h| point(0, h).unwrap_or(0.0)).collect();
    let history = (1..=days)
        .map(|d| (0..hours).map(|h| point(d, h)).collect())
        .collect();
    (today, history)
}

/// Consecutive hours with a value above 0.5 (whole skips), as windows starting at the hour's beginning.
#[must_use]
pub fn exhausted_windows(provider: &str, points: &[(i64, f64)]) -> Vec<ExhaustedWindow> {
    let mut out: Vec<ExhaustedWindow> = Vec::new();
    let mut last_end: Option<i64> = None;
    let mut sorted = points.to_vec();
    sorted.sort_by_key(|p| p.0);
    for (t, v) in sorted {
        if !v.is_finite() || v <= 0.5 {
            continue;
        }
        let start = t - 3600;
        match (out.last_mut(), last_end) {
            (Some(w), Some(end)) if end == start => w.hours += 1,
            _ => {
                if let Ok(s) = OffsetDateTime::from_unix_timestamp(start) {
                    out.push(ExhaustedWindow {
                        provider: provider.to_owned(),
                        start: s,
                        hours: 1,
                    });
                }
            }
        }
        last_end = Some(t);
    }
    out
}

// One method per report section, each a fixed list of queries: long but linear.
#[allow(clippy::too_many_lines)]
#[async_trait]
impl ReportSourcePort for ClusterReportSource {
    async fn stability(
        &self,
        from: OffsetDateTime,
        to: OffsetDateTime,
    ) -> anyhow::Result<Vec<ContainerHealth>> {
        let w = window(from, to);
        let keys = ["k8s_namespace_name", "k8s_container_name"];
        let ready = self
            .by(&format!(r#"100 * avg by (k8s_namespace_name, k8s_container_name) (avg_over_time({{__name__=~"k8s_container_ready(_ratio)?", {NS}}}[{w}]))"#), to, &keys)
            .await?;
        let restarts = self
            .by(&format!("max by (k8s_namespace_name, k8s_container_name) (max_over_time(k8s_container_restarts{{{NS}}}[{w}]) - min_over_time(k8s_container_restarts{{{NS}}}[{w}]))"), to, &keys)
            .await?;
        let bad = self
            .instant(&format!(r#"max by (k8s_namespace_name, k8s_container_name, k8s_container_status_reason) (max_over_time({{__name__=~"k8s_container_status_reason(_ratio)?", {NS}, k8s_container_status_reason=~"OOMKilled|CrashLoopBackOff|Error|ErrImagePull|ImagePullBackOff"}}[{w}])) > 0"#), to)
            .await?;
        let http = r#"http_server_request_duration_seconds_count{http_route!~"/health/.*""#;
        let requests = self
            .by(
                &format!("sum by (job) (increase({http}}}[{w}]))"),
                to,
                &["job"],
            )
            .await?;
        let errors = self
            .by(&format!(r#"100 * sum by (job) (increase({http}, http_response_status_code=~"5.."}}[{w}])) / sum by (job) (increase({http}}}[{w}]))"#), to, &["job"])
            .await?;
        let p95 = self
            .by(&format!(r#"1000 * histogram_quantile(0.95, sum by (job, le) (increase(http_server_request_duration_seconds_bucket{{http_route!~"/health/.*"}}[{w}])))"#), to, &["job"])
            .await?;
        let mut rows: BTreeMap<Vec<String>, ContainerHealth> = BTreeMap::new();
        for key in ready.keys().chain(restarts.keys()) {
            let job = vec![key[1].clone()];
            rows.entry(key.clone()).or_insert_with(|| ContainerHealth {
                namespace: key[0].clone(),
                container: key[1].clone(),
                availability_pct: ready.get(key).copied().and_then(finite),
                requests: requests.get(&job).copied().and_then(finite),
                error_pct: errors.get(&job).copied().and_then(finite),
                p95_ms: p95.get(&job).copied().and_then(finite),
                restarts: restarts.get(key).copied().and_then(finite).unwrap_or(0.0),
                bad_states: Vec::new(),
            });
        }
        for (l, _) in bad {
            if let Some(row) = rows.get_mut(&vec![label(&l, keys[0]), label(&l, keys[1])]) {
                row.bad_states
                    .push(label(&l, "k8s_container_status_reason"));
            }
        }
        Ok(rows
            .into_values()
            .filter(|r| !r.container.is_empty())
            .collect())
    }

    async fn alerts(
        &self,
        from: OffsetDateTime,
        to: OffsetDateTime,
    ) -> anyhow::Result<Vec<AlertSpan>> {
        let ms = |t: OffsetDateTime| (t.unix_timestamp_nanos() / 1_000_000).to_string();
        let mut req = self
            .client
            .get(format!("{}/api/annotations", self.grafana))
            .query(&[
                ("type", "alert"),
                ("from", &ms(from)),
                ("to", &ms(to)),
                ("limit", "5000"),
            ]);
        if let Some((user, password)) = &self.grafana_login {
            req = req.basic_auth(user, Some(password));
        }
        let items: Vec<Value> = req
            .send()
            .await
            .map_err(reqwest::Error::without_url)
            .context("grafana annotations")?
            .error_for_status()
            .map_err(reqwest::Error::without_url)
            .context("grafana annotations")?
            .json()
            .await
            .map_err(reqwest::Error::without_url)
            .context("grafana annotations response")?;
        let mut out = Vec::new();
        for (name, start, end) in pair_alerts(&items, from) {
            let resolution = match end {
                None => Resolution::StillFiring,
                Some(end) => {
                    // What happened while it fired, plus 5 minutes (a fix lands just before the alert clears).
                    let at = end + Duration::minutes(5);
                    let w = window(start, at);
                    let synced = self
                        .instant(&format!("sum(increase(argocd_app_sync_total[{w}]))"), at)
                        .await?;
                    let restarted = self
                        .instant(&format!("sum(max_over_time(k8s_container_restarts{{{NS}}}[{w}]) - min_over_time(k8s_container_restarts{{{NS}}}[{w}]))"), at)
                        .await?;
                    let any = |s: &[Sample]| s.iter().any(|(_, v)| *v > 0.5);
                    if any(&synced) {
                        Resolution::AfterDeploy
                    } else if any(&restarted) {
                        Resolution::AfterRestart
                    } else {
                        Resolution::AutoResolved
                    }
                }
            };
            out.push(AlertSpan {
                name,
                start,
                end,
                resolution,
            });
        }
        Ok(out)
    }

    async fn resources(
        &self,
        from: OffsetDateTime,
        to: OffsetDateTime,
    ) -> anyhow::Result<Vec<ContainerUsage>> {
        let w = window(from, to);
        let keys = ["k8s_namespace_name", "k8s_pod_name", "k8s_container_name"];
        let by = "by (k8s_namespace_name, k8s_pod_name, k8s_container_name)";
        let q =
            |agg: &str, metric: &str| format!("max {by} ({agg}_over_time({metric}{{{NS}}}[{w}]))");
        let cpu_avg = self.by(&q("avg", "container_cpu_usage"), to, &keys).await?;
        let cpu_max = self.by(&q("max", "container_cpu_usage"), to, &keys).await?;
        let mem_avg = self
            .by(&q("avg", "container_memory_working_set_bytes"), to, &keys)
            .await?;
        let mem_max = self
            .by(&q("max", "container_memory_working_set_bytes"), to, &keys)
            .await?;
        let cpu_limit = self
            .by(&q("max", "k8s_container_cpu_limit"), to, &keys)
            .await?;
        let mem_limit = self
            .by(&q("max", "k8s_container_memory_limit_bytes"), to, &keys)
            .await?;
        let get =
            |m: &BTreeMap<Vec<String>, f64>, k: &Vec<String>| m.get(k).copied().and_then(finite);
        let mut rows: Vec<ContainerUsage> = mem_max
            .keys()
            .chain(cpu_max.keys())
            .collect::<std::collections::BTreeSet<_>>()
            .into_iter()
            .filter(|k| !k[2].is_empty())
            .map(|k| ContainerUsage {
                namespace: k[0].clone(),
                pod: k[1].clone(),
                container: k[2].clone(),
                cpu_avg: get(&cpu_avg, k).unwrap_or(0.0),
                cpu_max: get(&cpu_max, k).unwrap_or(0.0),
                cpu_limit: get(&cpu_limit, k),
                mem_avg: get(&mem_avg, k).unwrap_or(0.0),
                mem_max: get(&mem_max, k).unwrap_or(0.0),
                mem_limit: get(&mem_limit, k),
            })
            .collect();
        rows.sort_by(|a, b| {
            (&a.namespace, &a.container, &a.pod).cmp(&(&b.namespace, &b.container, &b.pod))
        });
        Ok(rows)
    }

    async fn disks(&self, at: OffsetDateTime) -> anyhow::Result<Vec<DiskUsage>> {
        let node = ["k8s_node_name"];
        let used = self
            .by(
                "max by (k8s_node_name) (k8s_node_filesystem_usage_bytes)",
                at,
                &node,
            )
            .await?;
        let cap = self
            .by(
                "max by (k8s_node_name) (k8s_node_filesystem_capacity_bytes)",
                at,
                &node,
            )
            .await?;
        let used_y = self
            .by(
                "max by (k8s_node_name) (k8s_node_filesystem_usage_bytes offset 1d)",
                at,
                &node,
            )
            .await?;
        let mut out: Vec<DiskUsage> = used
            .iter()
            .map(|(k, u)| DiskUsage {
                name: format!("node {}", k[0]),
                used: *u,
                capacity: cap.get(k).copied().unwrap_or(0.0),
                used_a_day_ago: used_y.get(k).copied().and_then(finite),
            })
            .collect();
        let pvc = ["k8s_namespace_name", "k8s_persistentvolumeclaim_name"];
        let sel = r#"{k8s_persistentvolumeclaim_name!=""}"#;
        let grp = "max by (k8s_namespace_name, k8s_persistentvolumeclaim_name)";
        let pcap = self
            .by(&format!("{grp} (k8s_volume_capacity_bytes{sel})"), at, &pvc)
            .await?;
        let pfree = self
            .by(
                &format!("{grp} (k8s_volume_available_bytes{sel})"),
                at,
                &pvc,
            )
            .await?;
        let pcap_y = self
            .by(
                &format!("{grp} (k8s_volume_capacity_bytes{sel} offset 1d)"),
                at,
                &pvc,
            )
            .await?;
        let pfree_y = self
            .by(
                &format!("{grp} (k8s_volume_available_bytes{sel} offset 1d)"),
                at,
                &pvc,
            )
            .await?;
        for (k, c) in &pcap {
            let used_y = match (pcap_y.get(k), pfree_y.get(k)) {
                (Some(c), Some(f)) => finite(c - f),
                _ => None,
            };
            out.push(DiskUsage {
                name: format!("PVC {}/{}", k[0], k[1]),
                used: c - pfree.get(k).copied().unwrap_or(*c),
                capacity: *c,
                used_a_day_ago: used_y,
            });
        }
        Ok(out)
    }

    async fn llm(&self, from: OffsetDateTime, to: OffsetDateTime) -> anyhow::Result<Llm> {
        let w = window(from, to);
        let calls = self
            .by(
                &format!("sum by (provider, outcome) (increase(llm_calls_total[{w}]))"),
                to,
                &["provider", "outcome"],
            )
            .await?;
        let skips = self
            .by(
                &format!("sum by (provider, reason) (increase(llm_skips_total[{w}]))"),
                to,
                &["provider", "reason"],
            )
            .await?;
        let tokens = self
            .by(
                &format!("sum by (provider, direction) (increase(llm_tokens_total[{w}]))"),
                to,
                &["provider", "direction"],
            )
            .await?;
        let answers = self
            .by(
                &format!("sum by (provider, result) (increase(qa_answers_total[{w}]))"),
                to,
                &["provider", "result"],
            )
            .await?;
        let cost = self
            .by(
                &format!("sum by (provider) (increase(llm_cost_micro_usd_total[{w}]))"),
                to,
                &["provider"],
            )
            .await?;
        // The gateway's budget month is the UTC calendar month.
        let utc = to.to_offset(time::UtcOffset::UTC);
        let month_start = utc
            .replace_day(1)
            .map_or(utc, |d| d.replace_time(time::Time::MIDNIGHT));
        let month = self
            .by(
                &format!(
                    "sum by (provider) (increase(llm_cost_micro_usd_total[{}]))",
                    window(month_start, to)
                ),
                to,
                &["provider"],
            )
            .await?;
        let budget = self
            .by(
                &format!("max by (provider) (max_over_time(llm_budget_micro_usd[{w}]))"),
                to,
                &["provider"],
            )
            .await?;
        let mut providers: BTreeMap<String, ProviderLlm> = BTreeMap::new();
        let mut all_exhausted = 0.0;
        for (k, v) in &calls {
            let e = providers
                .entry(k[0].clone())
                .or_insert_with(|| ProviderLlm {
                    provider: k[0].clone(),
                    ..ProviderLlm::default()
                });
            match k[1].as_str() {
                "ok" => e.ok += v,
                "rate_limited" => e.rate_limited += v,
                "truncated" => e.truncated += v,
                "refused" => e.refused += v,
                _ => e.errors += v,
            }
        }
        for (k, v) in &skips {
            let e = providers
                .entry(k[0].clone())
                .or_insert_with(|| ProviderLlm {
                    provider: k[0].clone(),
                    ..ProviderLlm::default()
                });
            match k[1].as_str() {
                "exhausted" => e.skipped_exhausted += v,
                "daily_limit" => e.skipped_daily_limit += v,
                _ => e.skipped_budget += v,
            }
        }
        for (k, v) in &tokens {
            let e = providers
                .entry(k[0].clone())
                .or_insert_with(|| ProviderLlm {
                    provider: k[0].clone(),
                    ..ProviderLlm::default()
                });
            if k[1] == "input" {
                e.tokens_in += v;
            } else {
                e.tokens_out += v;
            }
        }
        for (k, v) in &answers {
            if k[1] == "all_providers_exhausted" {
                all_exhausted += v;
                continue;
            }
            let e = providers
                .entry(k[0].clone())
                .or_insert_with(|| ProviderLlm {
                    provider: k[0].clone(),
                    ..ProviderLlm::default()
                });
            match k[1].as_str() {
                "answered" => e.answered += v,
                "khong_du_tu_lieu" => e.khong_du_tu_lieu += v,
                "ngoai_pham_vi" => e.ngoai_pham_vi += v,
                _ => e.filter_rejected += v,
            }
        }
        for (src, set) in [(&cost, 0u8), (&month, 1), (&budget, 2)] {
            for (k, v) in src {
                let e = providers
                    .entry(k[0].clone())
                    .or_insert_with(|| ProviderLlm {
                        provider: k[0].clone(),
                        ..ProviderLlm::default()
                    });
                match set {
                    0 => e.cost_micro_usd = *v,
                    1 => e.month_spend_micro_usd = *v,
                    _ => e.budget_micro_usd = Some(*v),
                }
            }
        }
        providers.remove("none");
        providers.remove("");
        let mut exhausted = Vec::new();
        for (series_labels, pts) in self
            .hourly(
                r#"sum by (provider) (increase(llm_skips_total{reason="exhausted"}[1h]))"#,
                from + Duration::hours(1),
                to,
            )
            .await?
        {
            exhausted.extend(exhausted_windows(&label(&series_labels, "provider"), &pts));
        }
        exhausted.sort_by(|a, b| (a.start, &a.provider).cmp(&(b.start, &b.provider)));
        let mut list: Vec<ProviderLlm> = providers.into_values().collect();
        list.sort_by(|a, b| {
            b.calls()
                .total_cmp(&a.calls())
                .then_with(|| a.provider.cmp(&b.provider))
        });
        Ok(Llm {
            providers: list,
            exhausted,
            all_providers_exhausted: all_exhausted,
        })
    }

    async fn traffic(
        &self,
        from: OffsetDateTime,
        to: OffsetDateTime,
    ) -> anyhow::Result<Vec<HourSeries>> {
        let hours = usize::try_from((to - from).whole_hours()).unwrap_or(0);
        let start =
            from - Duration::days(i64::try_from(HISTORY_DAYS).unwrap_or(7)) + Duration::hours(1);
        let mut out = Vec::new();
        for (group, sel) in ROUTE_GROUPS {
            let all = self
                .hourly(
                    &format!(
                        "sum(increase(http_server_request_duration_seconds_count{{{sel}}}[1h]))"
                    ),
                    start,
                    to,
                )
                .await?;
            let rej = self
                .hourly(&format!(r#"sum(increase(http_server_request_duration_seconds_count{{{sel}, http_response_status_code=~"409|429"}}[1h]))"#), start, to)
                .await?;
            let pts = |s: &[(Value, Vec<(i64, f64)>)]| s.first().map_or_default(|(_, p)| p.clone());
            let (today, history) = shape_hours(&pts(&all), from, hours, HISTORY_DAYS);
            let (rejects, rejects_history) = shape_hours(&pts(&rej), from, hours, HISTORY_DAYS);
            out.push(HourSeries {
                group: group.to_owned(),
                today,
                history,
                rejects,
                rejects_history,
            });
        }
        Ok(out)
    }
}

#[cfg(test)]
mod tests {
    use serde_json::json;
    use time::macros::datetime;

    use super::*;

    const FROM: OffsetDateTime = datetime!(2026-11-27 17:00 UTC); // 00:00 VN on 28/11

    #[test]
    fn alert_annotations_pair_into_spans() {
        let ms = |t: OffsetDateTime| i64::try_from(t.unix_timestamp_nanos() / 1_000_000).unwrap();
        let ann = |id: i64, name: &str, new: &str, prev: &str, t: OffsetDateTime, pod: &str| json!({"alertId": id, "alertName": name, "newState": new, "prevState": prev, "time": ms(t), "tags": [format!("k8s_pod_name:{pod}")]});
        let items = vec![
            ann(
                1,
                "Pod restart loop",
                "Alerting",
                "Normal",
                FROM + Duration::hours(14),
                "a",
            ),
            ann(
                1,
                "Pod restart loop",
                "Alerting",
                "Normal",
                FROM + Duration::hours(15),
                "b",
            ),
            ann(
                1,
                "Pod restart loop",
                "Normal",
                "Alerting",
                FROM + Duration::hours(14) + Duration::minutes(20),
                "a",
            ),
            ann(
                2,
                "Disk usage high",
                "Normal",
                "Alerting",
                FROM + Duration::hours(1),
                "-",
            ), // opened yesterday
            ann(
                3,
                "Error rate high",
                "Pending",
                "Normal",
                FROM + Duration::hours(2),
                "-",
            ),
        ];
        let spans = pair_alerts(&items, FROM);
        assert_eq!(
            spans,
            vec![
                (
                    "Disk usage high".to_owned(),
                    FROM,
                    Some(FROM + Duration::hours(1))
                ),
                (
                    "Pod restart loop".to_owned(),
                    FROM + Duration::hours(14),
                    Some(FROM + Duration::hours(14) + Duration::minutes(20))
                ),
                (
                    "Pod restart loop".to_owned(),
                    FROM + Duration::hours(15),
                    None
                ),
            ]
        );
    }

    #[test]
    fn hours_are_shaped_with_gaps_as_none() {
        let t =
            |d: i64, h: i64| (FROM - Duration::days(d) + Duration::hours(h + 1)).unix_timestamp();
        let points = vec![
            (t(0, 0), 5.0),
            (t(0, 2), 7.0),
            (t(1, 0), 4.0),
            (t(2, 2), f64::NAN),
        ];
        let (today, history) = shape_hours(&points, FROM, 3, 2);
        assert_eq!(today, vec![5.0, 0.0, 7.0]);
        assert_eq!(
            history,
            vec![vec![Some(4.0), None, None], vec![None, None, None]]
        );
    }

    #[test]
    fn exhausted_hours_merge_into_windows() {
        let t = |h: i64| (FROM + Duration::hours(h)).unix_timestamp();
        let w = exhausted_windows(
            "gemini",
            &[(t(21), 3.0), (t(22), 1.0), (t(23), 0.2), (t(10), 2.0)],
        );
        assert_eq!(
            w,
            vec![
                ExhaustedWindow {
                    provider: "gemini".into(),
                    start: FROM + Duration::hours(9),
                    hours: 1
                },
                ExhaustedWindow {
                    provider: "gemini".into(),
                    start: FROM + Duration::hours(20),
                    hours: 2
                },
            ]
        );
    }

    /// Fake Prometheus + Grafana answering by query substring.
    async fn upstream() -> String {
        use axum::extract::Query;
        use axum::routing::get;
        use axum::{Json, Router};
        let vector = |rows: Value| {
            Json(json!({"status": "success", "data": {"resultType": "vector", "result": rows}}))
        };
        let app = Router::new()
            .route(
                "/api/v1/query",
                get(move |Query(q): Query<Vec<(String, String)>>| async move {
                    let query = q.into_iter().find(|(k, _)| k == "query").map_or_default(|(_, v)| v);
                    let c = |ns: &str, name: &str, v: &str| json!({"metric": {"k8s_namespace_name": ns, "k8s_container_name": name, "job": name}, "value": [1, v]});
                    let rows = if query.contains("k8s_container_ready") {
                        json!([c("apps", "web", "100"), c("apps", "reading-tuvi", "99.5")])
                    } else if query.contains("k8s_container_status_reason") {
                        json!([{"metric": {"k8s_namespace_name": "apps", "k8s_container_name": "reading-tuvi", "k8s_container_status_reason": "OOMKilled"}, "value": [1, "1"]}])
                    } else if query.contains("histogram_quantile") {
                        json!([c("apps", "web", "180"), c("apps", "reading-tuvi", "NaN")])
                    } else if query.contains("http_response_status_code=~\"5..\"") {
                        json!([c("apps", "web", "0.5")])
                    } else if query.contains("increase(http_server_request_duration_seconds_count") {
                        json!([c("apps", "web", "5000")])
                    } else if query.contains("k8s_container_restarts") && query.starts_with("max by") {
                        json!([c("apps", "reading-tuvi", "2")])
                    } else if query.contains("argocd_app_sync_total") {
                        json!([{"metric": {}, "value": [1, "1"]}])
                    } else if query.contains("llm_calls_total") {
                        json!([{"metric": {"provider": "gemini", "outcome": "ok"}, "value": [1, "60"]}, {"metric": {"provider": "gemini", "outcome": "rate_limited"}, "value": [1, "3"]}])
                    } else if query.contains("qa_answers_total") {
                        json!([{"metric": {"provider": "none", "result": "all_providers_exhausted"}, "value": [1, "2"]}, {"metric": {"provider": "gemini", "result": "ngoai_pham_vi"}, "value": [1, "1"]}])
                    } else if query.contains("llm_budget_micro_usd") {
                        json!([{"metric": {"provider": "claude"}, "value": [1, "5000000"]}])
                    } else {
                        json!([])
                    };
                    vector(rows)
                }),
            )
            .route(
                "/api/v1/query_range",
                get(|Query(q): Query<Vec<(String, String)>>| async move {
                    let query = q.iter().find(|(k, _)| k == "query").map_or_default(|(_, v)| v.clone());
                    let end: i64 = q.iter().find(|(k, _)| k == "end").map_or(0, |(_, v)| v.parse().unwrap());
                    let rows = if query.contains("llm_skips_total") {
                        json!([{"metric": {"provider": "gemini"}, "values": [[end - 3600, "4"], [end, "2"]]}])
                    } else {
                        json!([{"metric": {}, "values": [[end, "42"]]}])
                    };
                    Json(json!({"status": "success", "data": {"resultType": "matrix", "result": rows}}))
                }),
            )
            .route(
                "/api/annotations",
                // Grafana with anonymous access off: basic auth admin:test-pw, else 401.
                get(|headers: axum::http::HeaderMap| async move {
                    if headers.get("authorization").and_then(|v| v.to_str().ok()) != Some("Basic YWRtaW46dGVzdC1wdw==") {
                        return Err(axum::http::StatusCode::UNAUTHORIZED);
                    }
                    let t = |h: i64| i64::try_from((FROM + Duration::hours(h)).unix_timestamp_nanos() / 1_000_000).unwrap();
                    Ok(Json(json!([
                        {"alertId": 1, "alertName": "Error rate high", "newState": "Alerting", "prevState": "Pending", "time": t(10), "tags": []},
                        {"alertId": 1, "alertName": "Error rate high", "newState": "Normal", "prevState": "Alerting", "time": t(11), "tags": []}
                    ])))
                }),
            );
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let url = format!("http://{}", listener.local_addr().unwrap());
        tokio::spawn(async move { axum::serve(listener, app).await.unwrap() });
        url
    }

    #[tokio::test]
    async fn sections_come_from_prometheus_and_grafana() {
        let url = upstream().await;
        let s = ClusterReportSource::new(
            crate::adapters::outbound::http_client().unwrap(),
            &url,
            &url,
        )
        .with_grafana_login("admin", Some("test-pw"));
        let to = FROM + Duration::hours(23);

        let st = s.stability(FROM, to).await.unwrap();
        let web = st.iter().find(|c| c.container == "web").unwrap();
        assert_eq!(
            (
                web.availability_pct,
                web.requests,
                web.error_pct,
                web.p95_ms
            ),
            (Some(100.0), Some(5000.0), Some(0.5), Some(180.0))
        );
        let tuvi = st.iter().find(|c| c.container == "reading-tuvi").unwrap();
        assert_eq!(
            (tuvi.restarts, tuvi.p95_ms, tuvi.bad_states.clone()),
            (2.0, None, vec!["OOMKilled".to_owned()])
        );

        let alerts = s.alerts(FROM, to).await.unwrap();
        assert_eq!(alerts.len(), 1);
        assert_eq!(alerts[0].resolution, Resolution::AfterDeploy);

        let llm = s.llm(FROM, to).await.unwrap();
        assert_eq!(llm.all_providers_exhausted, 2.0);
        let gemini = llm
            .providers
            .iter()
            .find(|p| p.provider == "gemini")
            .unwrap();
        assert_eq!(
            (gemini.ok, gemini.rate_limited, gemini.ngoai_pham_vi),
            (60.0, 3.0, 1.0)
        );
        assert_eq!(
            llm.providers
                .iter()
                .find(|p| p.provider == "claude")
                .unwrap()
                .budget_micro_usd,
            Some(5_000_000.0)
        );
        assert!(llm.providers.iter().all(|p| p.provider != "none"));
        assert_eq!(llm.exhausted.len(), 1);
        assert_eq!(llm.exhausted[0].hours, 2);

        let t = s.traffic(FROM, to).await.unwrap();
        assert_eq!(t.len(), 4);
        assert_eq!(t[0].today.len(), 23);
        assert_eq!(t[0].today[22], 42.0, "the point at 23:00 is hour 22");
    }

    #[tokio::test]
    async fn grafana_without_or_with_a_wrong_login_is_an_error() {
        let url = upstream().await;
        let client = || crate::adapters::outbound::http_client().unwrap();
        let to = FROM + Duration::hours(23);
        let anonymous =
            ClusterReportSource::new(client(), &url, &url).with_grafana_login("admin", None);
        assert!(anonymous.alerts(FROM, to).await.is_err());
        let wrong = ClusterReportSource::new(client(), &url, &url)
            .with_grafana_login("admin", Some("nope"));
        assert!(wrong.alerts(FROM, to).await.is_err());
    }

    #[tokio::test]
    async fn an_unreachable_source_is_an_error() {
        let s = ClusterReportSource::new(
            crate::adapters::outbound::http_client().unwrap(),
            "http://127.0.0.1:9",
            "http://127.0.0.1:9",
        );
        assert!(s.stability(FROM, FROM + Duration::hours(1)).await.is_err());
        assert!(s.alerts(FROM, FROM + Duration::hours(1)).await.is_err());
    }
}
