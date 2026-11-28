//! The daily Excel report (`bao-cao-YYYY-MM-DD.xlsx`): which day is due at 23:00 local time, the window it covers,
//! what it contains, the green/yellow/red verdicts and the traffic anomaly rule. Pure: no IO, no xlsx format.

use time::{Date, Duration, OffsetDateTime, Time};

use super::revenue::RevenueLine;
use super::topup::VN_OFFSET;

/// Local time at which a day's report is generated; it covers 00:00 to this time.
pub const REPORT_AT: Time = match Time::from_hms(23, 0, 0) {
    Ok(t) => t,
    Err(_) => Time::MIDNIGHT, // unreachable: 23:00:00 is valid
};

/// The latest local day whose 23:00 has passed at `now` (a pod down at 23:00 catches up with the same day).
#[must_use]
pub fn report_day(now: OffsetDateTime) -> Date {
    (now.to_offset(VN_OFFSET) - Duration::hours(23)).date()
}

/// `[day 00:00, day 23:00)` local time.
#[must_use]
pub fn report_window(day: Date) -> (OffsetDateTime, OffsetDateTime) {
    let from = day.with_time(Time::MIDNIGHT).assume_offset(VN_OFFSET);
    (from, day.with_time(REPORT_AT).assume_offset(VN_OFFSET))
}

/// `bao-cao-2026-11-28.xlsx`.
#[must_use]
pub fn file_name(day: Date) -> String {
    format!("bao-cao-{day}.xlsx")
}

/// `2026-11-28` -> `28/11/2026`.
#[must_use]
pub fn vn_date(day: Date) -> String {
    format!(
        "{:02}/{:02}/{}",
        day.day(),
        u8::from(day.month()),
        day.year()
    )
}

/// `HH:MM dd/MM` local time.
#[must_use]
pub fn vn_time(t: OffsetDateTime) -> String {
    super::topup::local_time(t)
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Verdict {
    Green,
    Yellow,
    Red,
    /// The data could not be read.
    Unknown,
}

impl Verdict {
    #[must_use]
    pub fn label(self) -> &'static str {
        match self {
            Verdict::Green => "Tốt",
            Verdict::Yellow => "Cần xem",
            Verdict::Red => "Xấu",
            Verdict::Unknown => "Không rõ",
        }
    }

    /// Green when `v <= good`, yellow when `v <= warn`, else red (lower is better).
    #[must_use]
    pub fn lower_is_better(v: f64, good: f64, warn: f64) -> Self {
        if v <= good {
            Verdict::Green
        } else if v <= warn {
            Verdict::Yellow
        } else {
            Verdict::Red
        }
    }
}

/// Health of one container over the window.
#[derive(Debug, Clone, PartialEq)]
pub struct ContainerHealth {
    pub namespace: String,
    pub container: String,
    /// Share of samples in which the container was ready, in percent.
    pub availability_pct: Option<f64>,
    /// HTTP requests (health probes excluded), when the container is an HTTP service.
    pub requests: Option<f64>,
    pub error_pct: Option<f64>,
    pub p95_ms: Option<f64>,
    pub restarts: f64,
    /// Waiting/terminated reasons seen (`OOMKilled`, `CrashLoopBackOff`, ...).
    pub bad_states: Vec<String>,
}

/// How an alert ended.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Resolution {
    AutoResolved,
    StillFiring,
    AfterRestart,
    AfterDeploy,
}

impl Resolution {
    #[must_use]
    pub fn label(self) -> &'static str {
        match self {
            Resolution::AutoResolved => "tự hết",
            Resolution::StillFiring => "vẫn đang báo",
            Resolution::AfterRestart => "hết sau khi pod khởi động lại",
            Resolution::AfterDeploy => "hết sau một lần deploy/rollback",
        }
    }
}

#[derive(Debug, Clone, PartialEq)]
pub struct AlertSpan {
    pub name: String,
    pub start: OffsetDateTime,
    pub end: Option<OffsetDateTime>,
    pub resolution: Resolution,
}

impl AlertSpan {
    /// Until `end`, or until `window_end` while still firing.
    #[must_use]
    pub fn duration(&self, window_end: OffsetDateTime) -> Duration {
        self.end.unwrap_or(window_end) - self.start
    }
}

/// CPU in cores, memory in bytes.
#[derive(Debug, Clone, PartialEq)]
pub struct ContainerUsage {
    pub namespace: String,
    pub pod: String,
    pub container: String,
    pub cpu_avg: f64,
    pub cpu_max: f64,
    pub cpu_limit: Option<f64>,
    pub mem_avg: f64,
    pub mem_max: f64,
    pub mem_limit: Option<f64>,
}

/// A node filesystem or a PVC, in bytes.
#[derive(Debug, Clone, PartialEq)]
pub struct DiskUsage {
    /// `node <name>` or `PVC <namespace>/<claim>`.
    pub name: String,
    pub used: f64,
    pub capacity: f64,
    pub used_a_day_ago: Option<f64>,
}

impl DiskUsage {
    #[must_use]
    pub fn used_pct(&self) -> f64 {
        if self.capacity > 0.0 {
            100.0 * self.used / self.capacity
        } else {
            0.0
        }
    }
}

/// One provider's LLM use over the window (counter increases).
#[derive(Debug, Clone, PartialEq, Default)]
pub struct ProviderLlm {
    pub provider: String,
    pub ok: f64,
    pub rate_limited: f64,
    pub truncated: f64,
    pub refused: f64,
    pub errors: f64,
    pub skipped_exhausted: f64,
    pub skipped_daily_limit: f64,
    pub skipped_budget: f64,
    pub answered: f64,
    pub khong_du_tu_lieu: f64,
    pub ngoai_pham_vi: f64,
    pub filter_rejected: f64,
    pub tokens_in: f64,
    pub tokens_out: f64,
    pub cost_micro_usd: f64,
    pub month_spend_micro_usd: f64,
    pub budget_micro_usd: Option<f64>,
}

impl ProviderLlm {
    #[must_use]
    pub fn calls(&self) -> f64 {
        self.ok + self.rate_limited + self.truncated + self.refused + self.errors
    }
}

/// Consecutive hours in which a provider was skipped because it was backing off after 429s.
#[derive(Debug, Clone, PartialEq)]
pub struct ExhaustedWindow {
    pub provider: String,
    pub start: OffsetDateTime,
    pub hours: u32,
}

#[derive(Debug, Clone, PartialEq, Default)]
pub struct Llm {
    pub providers: Vec<ProviderLlm>,
    pub exhausted: Vec<ExhaustedWindow>,
    /// Questions that failed because every provider was exhausted: the free quota was not enough.
    pub all_providers_exhausted: f64,
}

/// Requests per hour of one route group: `today[h]` is local hour `h` of the report day, `history[d][h]` the same
/// hour `d + 1` days earlier (`None`: no data then). `rejects*`: the 409/429 answers of the same group.
#[derive(Debug, Clone, PartialEq)]
pub struct HourSeries {
    pub group: String,
    pub today: Vec<f64>,
    pub history: Vec<Vec<Option<f64>>>,
    pub rejects: Vec<f64>,
    pub rejects_history: Vec<Vec<Option<f64>>>,
}

/// Anomaly thresholds: an hour above `ANOMALY_FACTOR` times the median of the same hour on the previous days, with
/// at least `MIN_REQUESTS` (409/429: `MIN_REJECTS`); at least `MIN_HISTORY_DAYS` days of history to compare.
pub const ANOMALY_FACTOR: f64 = 3.0;
pub const MIN_REQUESTS: f64 = 20.0;
pub const MIN_REJECTS: f64 = 10.0;
pub const MIN_HISTORY_DAYS: usize = 3;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum AnomalyKind {
    Traffic,
    Rejects,
}

impl AnomalyKind {
    #[must_use]
    pub fn label(self) -> &'static str {
        match self {
            AnomalyKind::Traffic => "lưu lượng cao bất thường",
            AnomalyKind::Rejects => "409/429 tăng vọt",
        }
    }
}

#[derive(Debug, Clone, PartialEq)]
pub struct Anomaly {
    pub group: String,
    pub kind: AnomalyKind,
    pub start_hour: u8,
    pub hours: u8,
    pub peak: f64,
    pub baseline: f64,
    /// 409/429 the group answered during the anomaly.
    pub rejects_served: f64,
    /// Alerts that fired during it.
    pub alerts: Vec<String>,
    /// First normal hour after it, `None` when it lasted until the end of the window.
    pub ended_at_hour: Option<u8>,
}

fn median(mut v: Vec<f64>) -> Option<f64> {
    if v.is_empty() {
        return None;
    }
    v.sort_by(f64::total_cmp);
    let n = v.len();
    Some(if n % 2 == 1 {
        v[n / 2]
    } else {
        f64::midpoint(v[n / 2 - 1], v[n / 2])
    })
}

/// Median of hour `h` over the history days that have data, when there are at least [`MIN_HISTORY_DAYS`].
fn baseline(history: &[Vec<Option<f64>>], h: usize) -> Option<f64> {
    let values: Vec<f64> = history
        .iter()
        .filter_map(|d| d.get(h).copied().flatten())
        .collect();
    if values.len() < MIN_HISTORY_DAYS {
        return None;
    }
    median(values)
}

/// True when the series has enough history to judge any hour.
#[must_use]
pub fn has_history(s: &HourSeries) -> bool {
    (0..s.today.len()).any(|h| baseline(&s.history, h).is_some())
}

/// Anomalies of every series; consecutive anomalous hours of one kind form one anomaly. `from` is the window start
/// (local midnight), used to place alerts in hours.
#[must_use]
pub fn detect_anomalies(
    series: &[HourSeries],
    alerts: &[AlertSpan],
    from: OffsetDateTime,
) -> Vec<Anomaly> {
    let mut out = Vec::new();
    for s in series {
        for (kind, values, history, min) in [
            (AnomalyKind::Traffic, &s.today, &s.history, MIN_REQUESTS),
            (
                AnomalyKind::Rejects,
                &s.rejects,
                &s.rejects_history,
                MIN_REJECTS,
            ),
        ] {
            let flagged: Vec<Option<f64>> = (0..values.len())
                .map(|h| {
                    let v = values[h];
                    baseline(history, h).filter(|b| v >= min && v > ANOMALY_FACTOR * b.max(1.0))
                })
                .collect();
            let mut h = 0;
            while h < values.len() {
                let Some(first_base) = flagged[h] else {
                    h += 1;
                    continue;
                };
                let start = h;
                let (mut peak, mut base) = (values[h], first_base);
                while h + 1 < values.len() && flagged[h + 1].is_some() {
                    h += 1;
                    if values[h] > peak {
                        peak = values[h];
                        base = flagged[h].unwrap_or(base);
                    }
                }
                let end = h + 1; // exclusive
                let rejects_served = s.rejects[start..end.min(s.rejects.len())].iter().sum();
                let span_from = from + Duration::hours(i64::try_from(start).unwrap_or(0));
                let span_to = from + Duration::hours(i64::try_from(end).unwrap_or(0));
                let mut names: Vec<String> = alerts
                    .iter()
                    .filter(|a| a.start < span_to && a.end.is_none_or(|e| e > span_from))
                    .map(|a| a.name.clone())
                    .collect();
                names.dedup();
                out.push(Anomaly {
                    group: s.group.clone(),
                    kind,
                    start_hour: u8::try_from(start).unwrap_or(0),
                    hours: u8::try_from(end - start).unwrap_or(u8::MAX),
                    peak,
                    baseline: base,
                    rejects_served,
                    alerts: names,
                    ended_at_hour: (end < values.len()).then(|| u8::try_from(end).unwrap_or(0)),
                });
                h += 1;
            }
        }
    }
    out
}

/// A Tổng quan value.
#[derive(Debug, Clone, PartialEq)]
pub enum Value {
    Text(String),
    Count(f64),
    Percent(f64),
    Vnd(i64),
    Unavailable,
}

/// One Tổng quan row.
#[derive(Debug, Clone, PartialEq)]
pub struct OverviewRow {
    pub area: &'static str,
    pub item: &'static str,
    pub value: Value,
    pub verdict: Option<Verdict>,
    pub note: String,
}

/// Everything the report shows; a `None` section could not be read in time (`không lấy được`).
#[derive(Debug, Clone, PartialEq)]
pub struct DailyReport {
    pub day: Date,
    pub from: OffsetDateTime,
    pub to: OffsetDateTime,
    pub generated_at: OffsetDateTime,
    pub stability: Option<Vec<ContainerHealth>>,
    pub alerts: Option<Vec<AlertSpan>>,
    pub resources: Option<Vec<ContainerUsage>>,
    pub disks: Option<Vec<DiskUsage>>,
    pub revenue_today: Vec<RevenueLine>,
    pub revenue_yesterday: Vec<RevenueLine>,
    pub llm: Option<Llm>,
    pub traffic: Option<Vec<HourSeries>>,
}

/// Total VND (whole dong) and count of a revenue list (VND lines only).
#[must_use]
pub fn vnd_total(lines: &[RevenueLine]) -> (i64, i64) {
    lines
        .iter()
        .filter(|l| l.total.currency == "VND")
        .fold((0, 0), |(sum, n), l| {
            (sum + l.total.minor / 100, n + l.count)
        })
}

impl DailyReport {
    #[must_use]
    pub fn anomalies(&self) -> Vec<Anomaly> {
        self.traffic.as_ref().map_or_default(|t| {
            detect_anomalies(t, self.alerts.as_deref().unwrap_or(&[]), self.from)
        })
    }

    /// The Tổng quan rows, in order.
    // One block per area, each a few rows: long but linear.
    #[allow(clippy::too_many_lines)]
    #[must_use]
    pub fn overview(&self) -> Vec<OverviewRow> {
        let row = |area, item, value, verdict, note: String| OverviewRow {
            area,
            item,
            value,
            verdict,
            note,
        };
        let mut rows = vec![row(
            "Chung",
            "Khoảng thời gian",
            Value::Text(format!(
                "00:00–23:00 ngày {} (giờ Việt Nam)",
                vn_date(self.day)
            )),
            None,
            format!(
                "tạo lúc {}; giờ 23:00–24:00 không nằm trong báo cáo nào",
                vn_time(self.generated_at)
            ),
        )];

        if let Some(s) = &self.stability {
            let avail: Vec<f64> = s.iter().filter_map(|c| c.availability_pct).collect();
            let uptime = if avail.is_empty() {
                100.0
            } else {
                avail.iter().sum::<f64>() / f64::from(u32::try_from(avail.len()).unwrap_or(1))
            };
            let min = avail.iter().copied().fold(100.0, f64::min);
            rows.push(row(
                "Ổn định",
                "Uptime trung bình",
                Value::Percent(uptime),
                Some(Verdict::lower_is_better(100.0 - min, 0.5, 2.0)),
                format!("thấp nhất {min:.2}%"),
            ));
            let req: f64 = s.iter().filter_map(|c| c.requests).sum();
            let err_req: f64 = s
                .iter()
                .filter_map(|c| Some(c.requests? * c.error_pct? / 100.0))
                .sum();
            let err = if req > 0.0 {
                100.0 * err_req / req
            } else {
                0.0
            };
            rows.push(row(
                "Ổn định",
                "Tổng request",
                Value::Count(req),
                None,
                String::new(),
            ));
            rows.push(row(
                "Ổn định",
                "Tỷ lệ lỗi 5xx",
                Value::Percent(err),
                Some(Verdict::lower_is_better(err, 1.0, 5.0)),
                String::new(),
            ));
            let restarts: f64 = s.iter().map(|c| c.restarts).sum();
            let bad = s.iter().filter(|c| !c.bad_states.is_empty()).count();
            rows.push(row(
                "Ổn định",
                "Pod khởi động lại",
                Value::Count(restarts),
                Some(if bad > 0 {
                    Verdict::Red
                } else {
                    Verdict::lower_is_better(restarts, 0.0, 3.0)
                }),
                if bad > 0 {
                    format!("{bad} container OOM/CrashLoop")
                } else {
                    String::new()
                },
            ));
        } else {
            rows.push(row(
                "Ổn định",
                "Uptime trung bình",
                Value::Unavailable,
                Some(Verdict::Unknown),
                String::new(),
            ));
            rows.push(row(
                "Ổn định",
                "Tổng request",
                Value::Unavailable,
                None,
                String::new(),
            ));
            rows.push(row(
                "Ổn định",
                "Tỷ lệ lỗi 5xx",
                Value::Unavailable,
                Some(Verdict::Unknown),
                String::new(),
            ));
        }
        rows.push(match &self.alerts {
            Some(a) => {
                let firing = a
                    .iter()
                    .filter(|x| x.resolution == Resolution::StillFiring)
                    .count();
                let n = f64::from(u32::try_from(a.len()).unwrap_or(u32::MAX));
                row(
                    "Ổn định",
                    "Cảnh báo đã bắn",
                    Value::Count(n),
                    Some(if firing > 0 {
                        Verdict::Red
                    } else {
                        Verdict::lower_is_better(n, 0.0, 2.0)
                    }),
                    if firing > 0 {
                        format!("{firing} vẫn đang báo")
                    } else {
                        String::new()
                    },
                )
            }
            None => row(
                "Ổn định",
                "Cảnh báo đã bắn",
                Value::Unavailable,
                Some(Verdict::Unknown),
                String::new(),
            ),
        });

        let (rev, n) = vnd_total(&self.revenue_today);
        let (rev_y, _) = vnd_total(&self.revenue_yesterday);
        rows.push(row(
            "Doanh thu",
            "Doanh thu (VND)",
            Value::Vnd(rev),
            None,
            format!(
                "hôm qua cùng giờ {}",
                super::topup::Money {
                    minor: rev_y * 100,
                    currency: "VND".into()
                }
                .display()
            ),
        ));
        rows.push(row(
            "Doanh thu",
            "Số lần nạp",
            Value::Count(f64::from(u32::try_from(n).unwrap_or(u32::MAX))),
            None,
            String::new(),
        ));

        match &self.llm {
            Some(l) => {
                let answered: f64 = l.providers.iter().map(|p| p.answered).sum();
                rows.push(row(
                    "LLM",
                    "Câu trả lời của LLM",
                    Value::Count(answered),
                    Some(Verdict::lower_is_better(
                        l.all_providers_exhausted,
                        0.0,
                        3.0,
                    )),
                    if l.all_providers_exhausted > 0.0 {
                        format!(
                            "{} câu hỏi hết mọi provider: hạn mức miễn phí không đủ",
                            count(l.all_providers_exhausted)
                        )
                    } else {
                        "hạn mức miễn phí đủ".to_owned()
                    },
                ));
            }
            None => rows.push(row(
                "LLM",
                "Câu trả lời của LLM",
                Value::Unavailable,
                Some(Verdict::Unknown),
                String::new(),
            )),
        }

        match (&self.resources, &self.disks) {
            (Some(r), Some(d)) => {
                let mem = r
                    .iter()
                    .filter_map(|c| {
                        c.mem_limit
                            .filter(|l| *l > 0.0)
                            .map(|l| 100.0 * c.mem_max / l)
                    })
                    .fold(0.0, f64::max);
                let disk = d.iter().map(DiskUsage::used_pct).fold(0.0, f64::max);
                rows.push(row(
                    "Tài nguyên",
                    "RAM cao nhất / limit",
                    Value::Percent(mem),
                    Some(Verdict::lower_is_better(mem, 80.0, 95.0)),
                    String::new(),
                ));
                rows.push(row(
                    "Tài nguyên",
                    "Ổ đĩa đầy nhất",
                    Value::Percent(disk),
                    Some(Verdict::lower_is_better(disk, 70.0, 85.0)),
                    String::new(),
                ));
            }
            _ => rows.push(row(
                "Tài nguyên",
                "RAM / ổ đĩa",
                Value::Unavailable,
                Some(Verdict::Unknown),
                String::new(),
            )),
        }

        rows.push(match &self.traffic {
            Some(t) => {
                let a = self.anomalies();
                let n = f64::from(u32::try_from(a.len()).unwrap_or(u32::MAX));
                let note = if t.iter().any(has_history) {
                    String::new()
                } else {
                    "chưa đủ dữ liệu so sánh".to_owned()
                };
                row(
                    "Lưu lượng",
                    "Bất thường phát hiện",
                    Value::Count(n),
                    Some(if a.is_empty() {
                        Verdict::Green
                    } else {
                        Verdict::Yellow
                    }),
                    note,
                )
            }
            None => row(
                "Lưu lượng",
                "Bất thường phát hiện",
                Value::Unavailable,
                Some(Verdict::Unknown),
                String::new(),
            ),
        });
        rows
    }
}

/// A counter increase as a whole number (Prometheus extrapolates, so it is fractional).
#[must_use]
pub fn count(v: f64) -> i64 {
    // Rounded first; counters of one day fit i64 easily.
    #[allow(clippy::cast_possible_truncation)]
    let n = v.max(0.0).round() as i64;
    n
}

/// Fixture data: the CI preview report and the sheet tests. Deterministic.
#[must_use]
// Fixture data, written out.
#[allow(clippy::too_many_lines)]
pub fn sample(day: Date) -> DailyReport {
    use super::topup::Money;
    let (from, to) = report_window(day);
    let vnd = |dong: i64| Money {
        minor: dong * 100,
        currency: "VND".into(),
    };
    let health = |ns: &str,
                  c: &str,
                  avail: f64,
                  req: Option<f64>,
                  err: Option<f64>,
                  p95: Option<f64>,
                  restarts: f64,
                  bad: &[&str]| ContainerHealth {
        namespace: ns.into(),
        container: c.into(),
        availability_pct: Some(avail),
        requests: req,
        error_pct: err,
        p95_ms: p95,
        restarts,
        bad_states: bad.iter().map(|s| (*s).to_owned()).collect(),
    };
    let usage = |ns: &str, pod: &str, c: &str, cpu: (f64, f64, f64), mem_mib: (f64, f64, f64)| {
        ContainerUsage {
            namespace: ns.into(),
            pod: pod.into(),
            container: c.into(),
            cpu_avg: cpu.0,
            cpu_max: cpu.1,
            cpu_limit: (cpu.2 > 0.0).then_some(cpu.2),
            mem_avg: mem_mib.0 * 1_048_576.0,
            mem_max: mem_mib.1 * 1_048_576.0,
            mem_limit: Some(mem_mib.2 * 1_048_576.0),
        }
    };
    let gib = |g: f64| g * 1_073_741_824.0;
    let flat = |base: f64| -> Vec<f64> {
        (0..23)
            .map(|h| {
                if (8..22).contains(&h) {
                    base
                } else {
                    base / 4.0
                }
            })
            .collect()
    };
    let mut qa_today = flat(40.0);
    qa_today[20] = 260.0;
    qa_today[21] = 180.0;
    let mut rejects = vec![0.0; 23];
    rejects[20] = 35.0;
    rejects[21] = 12.0;
    let hist = |base: f64| -> Vec<Vec<Option<f64>>> {
        (0..7)
            .map(|_| flat(base).into_iter().map(Some).collect())
            .collect()
    };
    DailyReport {
        day,
        from,
        to,
        generated_at: to + Duration::seconds(5),
        stability: Some(vec![
            health(
                "apps",
                "web",
                100.0,
                Some(5200.0),
                Some(0.2),
                Some(180.0),
                0.0,
                &[],
            ),
            health(
                "apps",
                "reading-tuvi",
                99.1,
                Some(1830.0),
                Some(2.3),
                Some(4200.0),
                2.0,
                &["OOMKilled"],
            ),
            health(
                "apps",
                "identity-svc",
                100.0,
                Some(920.0),
                Some(0.0),
                Some(35.0),
                0.0,
                &[],
            ),
            health(
                "apps",
                "payment-svc",
                100.0,
                Some(140.0),
                Some(0.0),
                Some(48.0),
                0.0,
                &[],
            ),
            health("apps", "notify-svc", 100.0, None, None, None, 0.0, &[]),
            health("data", "postgres", 100.0, None, None, None, 0.0, &[]),
        ]),
        alerts: Some(vec![
            AlertSpan {
                name: "Pod restart loop".into(),
                start: from + Duration::hours(14) + Duration::minutes(5),
                end: Some(from + Duration::hours(14) + Duration::minutes(25)),
                resolution: Resolution::AfterRestart,
            },
            AlertSpan {
                name: "Error rate high".into(),
                start: from + Duration::hours(20) + Duration::minutes(10),
                end: Some(from + Duration::hours(21) + Duration::minutes(2)),
                resolution: Resolution::AutoResolved,
            },
        ]),
        resources: Some(vec![
            usage(
                "apps",
                "web-7f9c6d5b8-q2w3e",
                "web",
                (0.04, 0.31, 0.0),
                (180.0, 240.0, 384.0),
            ),
            usage(
                "apps",
                "reading-tuvi-5d8f7c6b9-r4t5y",
                "reading-tuvi",
                (0.11, 0.85, 0.0),
                (430.0, 505.0, 512.0),
            ),
            usage(
                "apps",
                "notify-svc-6c7d8e9f0-u6i7o",
                "notify-svc",
                (0.01, 0.05, 0.0),
                (22.0, 31.0, 128.0),
            ),
            usage(
                "data",
                "postgres-0",
                "postgres",
                (0.05, 0.40, 0.0),
                (210.0, 260.0, 512.0),
            ),
        ]),
        disks: Some(vec![
            DiskUsage {
                name: "node tuvi-prod-1".into(),
                used: gib(14.2),
                capacity: gib(29.0),
                used_a_day_ago: Some(gib(14.0)),
            },
            DiskUsage {
                name: "PVC data/pgdata-postgres-0".into(),
                used: gib(0.62),
                capacity: gib(5.0),
                used_a_day_ago: Some(gib(0.61)),
            },
            DiskUsage {
                name: "PVC observability/lgtm-data".into(),
                used: gib(2.4),
                capacity: gib(5.0),
                used_a_day_ago: Some(gib(2.3)),
            },
        ]),
        revenue_today: vec![
            RevenueLine {
                product_code: "CREDIT_5".into(),
                count: 3,
                total: vnd(150_000),
            },
            RevenueLine {
                product_code: "CREDIT_1".into(),
                count: 2,
                total: vnd(20_000),
            },
        ],
        revenue_yesterday: vec![RevenueLine {
            product_code: "CREDIT_5".into(),
            count: 2,
            total: vnd(100_000),
        }],
        llm: Some(Llm {
            providers: vec![
                ProviderLlm {
                    provider: "gemini".into(),
                    ok: 61.0,
                    rate_limited: 3.0,
                    skipped_exhausted: 9.0,
                    answered: 55.0,
                    khong_du_tu_lieu: 3.0,
                    ngoai_pham_vi: 2.0,
                    filter_rejected: 1.0,
                    tokens_in: 152_000.0,
                    tokens_out: 41_000.0,
                    ..ProviderLlm::default()
                },
                ProviderLlm {
                    provider: "groq".into(),
                    ok: 14.0,
                    truncated: 1.0,
                    answered: 13.0,
                    khong_du_tu_lieu: 1.0,
                    tokens_in: 33_000.0,
                    tokens_out: 9_800.0,
                    ..ProviderLlm::default()
                },
                ProviderLlm {
                    provider: "claude".into(),
                    skipped_budget: 0.0,
                    budget_micro_usd: Some(5_000_000.0),
                    month_spend_micro_usd: 1_250_000.0,
                    ..ProviderLlm::default()
                },
            ],
            exhausted: vec![ExhaustedWindow {
                provider: "gemini".into(),
                start: from + Duration::hours(20),
                hours: 2,
            }],
            all_providers_exhausted: 0.0,
        }),
        traffic: Some(vec![
            HourSeries {
                group: "Trang web".into(),
                today: flat(200.0),
                history: hist(190.0),
                rejects: vec![0.0; 23],
                rejects_history: hist(0.0),
            },
            HourSeries {
                group: "Hỏi đáp".into(),
                today: qa_today,
                history: hist(38.0),
                rejects,
                rejects_history: hist(0.0),
            },
            HourSeries {
                group: "/api/xem-so".into(),
                today: flat(30.0),
                history: hist(28.0),
                rejects: vec![0.0; 23],
                rejects_history: hist(0.0),
            },
            HourSeries {
                group: "Thanh toán".into(),
                today: flat(4.0),
                history: hist(4.0),
                rejects: vec![0.0; 23],
                rejects_history: hist(0.0),
            },
        ]),
    }
}

#[cfg(test)]
mod tests {
    use time::macros::{date, datetime};

    use super::*;

    #[test]
    fn report_is_due_from_2300_and_covers_midnight_to_2300() {
        assert_eq!(
            report_day(datetime!(2026-11-28 15:59 UTC)),
            date!(2026 - 11 - 27),
            "22:59 VN"
        );
        assert_eq!(
            report_day(datetime!(2026-11-28 16:00 UTC)),
            date!(2026 - 11 - 28),
            "23:00 VN"
        );
        assert_eq!(
            report_day(datetime!(2026-11-29 09:00 UTC)),
            date!(2026 - 11 - 28),
            "next afternoon, catch-up"
        );
        let (from, to) = report_window(date!(2026 - 11 - 28));
        assert_eq!(
            (from, to),
            (
                datetime!(2026-11-27 17:00 UTC),
                datetime!(2026-11-28 16:00 UTC)
            )
        );
        assert_eq!(file_name(date!(2026 - 11 - 28)), "bao-cao-2026-11-28.xlsx");
        assert_eq!(vn_date(date!(2026 - 01 - 05)), "05/01/2026");
    }

    fn series(today: Vec<f64>, history_days: usize, base: f64) -> HourSeries {
        let n = today.len();
        HourSeries {
            group: "g".into(),
            rejects: vec![0.0; n],
            rejects_history: vec![vec![Some(0.0); n]; history_days],
            history: vec![vec![Some(base); n]; history_days],
            today,
        }
    }

    #[test]
    fn anomaly_is_three_times_the_median_and_merges_consecutive_hours() {
        let mut today = vec![10.0; 23];
        today[9] = 31.0; // not > 3x10 with >= 20? 31 > 30 and >= 20: anomalous
        today[10] = 50.0;
        today[11] = 29.0; // back to normal (<= 30)
        today[15] = 25.0; // > 20 but not > 30
        let (from, _) = report_window(date!(2026 - 11 - 28));
        let alerts = vec![AlertSpan {
            name: "Latency p95 high".into(),
            start: from + Duration::hours(10) + Duration::minutes(5),
            end: None,
            resolution: Resolution::StillFiring,
        }];
        let a = detect_anomalies(&[series(today, 7, 10.0)], &alerts, from);
        assert_eq!(a.len(), 1, "{a:?}");
        assert_eq!(
            (a[0].start_hour, a[0].hours, a[0].peak, a[0].baseline),
            (9, 2, 50.0, 10.0)
        );
        assert_eq!(a[0].ended_at_hour, Some(11));
        assert_eq!(a[0].alerts, vec!["Latency p95 high".to_owned()]);
        assert_eq!(a[0].kind, AnomalyKind::Traffic);
    }

    #[test]
    fn small_numbers_and_short_history_are_never_anomalies() {
        let mut today = vec![1.0; 23];
        today[3] = 15.0; // 15x the median but below MIN_REQUESTS
        assert_eq!(
            detect_anomalies(&[series(today, 7, 1.0)], &[], OffsetDateTime::UNIX_EPOCH),
            Vec::<Anomaly>::new()
        );
        let mut today = vec![10.0; 23];
        today[3] = 500.0;
        let s = series(today, 2, 10.0);
        assert!(!has_history(&s));
        assert_eq!(
            detect_anomalies(&[s], &[], OffsetDateTime::UNIX_EPOCH),
            Vec::<Anomaly>::new(),
            "2 days < MIN_HISTORY_DAYS"
        );
    }

    #[test]
    fn an_anomaly_at_the_end_of_the_window_has_no_end() {
        let mut today = vec![10.0; 23];
        today[22] = 100.0;
        let a = detect_anomalies(&[series(today, 3, 10.0)], &[], OffsetDateTime::UNIX_EPOCH);
        assert_eq!(a[0].ended_at_hour, None);
    }

    #[test]
    fn sample_report_has_one_anomaly_and_sensible_overview() {
        let r = sample(date!(2026 - 11 - 28));
        let a = r.anomalies();
        assert_eq!(a.len(), 2, "Q&A traffic and its 409/429: {a:?}");
        assert!(a.iter().all(|x| x.group == "Hỏi đáp" && x.start_hour == 20));
        let rows = r.overview();
        let get = |item: &str| {
            rows.iter()
                .find(|x| x.item == item)
                .unwrap_or_else(|| panic!("{item}"))
        };
        assert_eq!(get("Doanh thu (VND)").value, Value::Vnd(170_000));
        assert_eq!(get("Số lần nạp").value, Value::Count(5.0));
        assert_eq!(
            get("Pod khởi động lại").verdict,
            Some(Verdict::Red),
            "OOMKilled"
        );
        assert_eq!(get("Cảnh báo đã bắn").verdict, Some(Verdict::Yellow));
        assert_eq!(
            get("RAM cao nhất / limit").verdict,
            Some(Verdict::Red),
            "505/512 MiB"
        );
        assert_eq!(get("Bất thường phát hiện").value, Value::Count(2.0));
        assert!(
            matches!(&get("Khoảng thời gian").value, Value::Text(t) if t.contains("00:00–23:00 ngày 28/11/2026"))
        );
    }

    #[test]
    fn unreadable_sections_are_unknown_not_green() {
        let r = DailyReport {
            stability: None,
            alerts: None,
            llm: None,
            traffic: None,
            resources: None,
            ..sample(date!(2026 - 11 - 28))
        };
        let rows = r.overview();
        assert!(
            rows.iter()
                .filter(|x| x.value == Value::Unavailable)
                .count()
                >= 5
        );
        assert!(rows
            .iter()
            .filter(|x| x.value == Value::Unavailable)
            .all(|x| x.verdict.is_none_or(|v| v == Verdict::Unknown)));
    }

    #[test]
    fn verdict_thresholds() {
        assert_eq!(Verdict::lower_is_better(1.0, 1.0, 5.0), Verdict::Green);
        assert_eq!(Verdict::lower_is_better(1.1, 1.0, 5.0), Verdict::Yellow);
        assert_eq!(Verdict::lower_is_better(5.1, 1.0, 5.0), Verdict::Red);
        assert_eq!(count(11.6), 12);
        assert_eq!(count(-3.0), 0);
        assert_eq!(median(vec![3.0, 1.0, 2.0, 10.0]), Some(2.5));
    }
}
