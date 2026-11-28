//! The daily report use case: at 23:00 local time build `bao-cao-YYYY-MM-DD.xlsx` once per day and upload it.

use std::sync::Arc;

use time::Duration;

use super::ports::{
    Clock, PaymentRepositoryPort, ReportLogPort, ReportRendererPort, ReportSourcePort,
    ReportUploadPort, Uploaded,
};
use crate::domain::report::{file_name, report_day, report_window};
use crate::domain::DailyReport;

/// How long after 23:00 the report waits for Prometheus/Grafana before it is written with gaps.
pub const SOURCE_GRACE: Duration = Duration::minutes(45);
/// How long a failing upload is retried before the day is recorded as `upload_failed`.
pub const UPLOAD_DEADLINE: Duration = Duration::hours(6);

/// What a tick did.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ReportTick {
    AlreadyDone,
    /// A source or the upload failed; tried again next tick.
    Waiting,
    /// Recorded with this status: `uploaded`, `replaced`, `skipped_no_drive` or `upload_failed`.
    Done(&'static str),
}

pub struct ReportService<P, L> {
    payments: P,
    log: L,
    source: Arc<dyn ReportSourcePort>,
    renderer: Arc<dyn ReportRendererPort>,
    uploader: Option<Arc<dyn ReportUploadPort>>,
    clock: Arc<dyn Clock>,
}

impl<P: PaymentRepositoryPort, L: ReportLogPort> ReportService<P, L> {
    pub fn new(
        payments: P,
        log: L,
        source: Arc<dyn ReportSourcePort>,
        renderer: Arc<dyn ReportRendererPort>,
        uploader: Option<Arc<dyn ReportUploadPort>>,
        clock: Arc<dyn Clock>,
    ) -> Self {
        Self {
            payments,
            log,
            source,
            renderer,
            uploader,
            clock,
        }
    }

    #[must_use]
    pub fn uploads(&self) -> bool {
        self.uploader.is_some()
    }

    /// Builds the report of the due day from its sources (any section may be `None`).
    pub async fn build(&self, allow_gaps: bool) -> anyhow::Result<Option<DailyReport>> {
        let now = self.clock.now();
        let day = report_day(now);
        let (from, to) = report_window(day);
        let s = &self.source;
        let (stability, alerts, resources, disks, llm, traffic) = (
            s.stability(from, to).await,
            s.alerts(from, to).await,
            s.resources(from, to).await,
            s.disks(to).await,
            s.llm(from, to).await,
            s.traffic(from, to).await,
        );
        let errors: Vec<String> = [
            stability.as_ref().err(),
            alerts.as_ref().err(),
            resources.as_ref().err(),
            disks.as_ref().err(),
            llm.as_ref().err(),
            traffic.as_ref().err(),
        ]
        .into_iter()
        .flatten()
        .map(|e| format!("{e:#}"))
        .collect();
        if !errors.is_empty() {
            if !allow_gaps {
                return Ok(None);
            }
            for e in &errors {
                tracing::warn!(error = %e, error_type = "ReportSourceUnavailable", %day, "daily report written without one section");
            }
        }
        let day_ago = Duration::days(1);
        Ok(Some(DailyReport {
            day,
            from,
            to,
            generated_at: now,
            stability: stability.ok(),
            alerts: alerts.ok(),
            resources: resources.ok(),
            disks: disks.ok(),
            revenue_today: self.payments.revenue(from, to).await?,
            revenue_yesterday: self.payments.revenue(from - day_ago, to - day_ago).await?,
            llm: llm.ok(),
            traffic: traffic.ok(),
        }))
    }

    /// Once per local day after 23:00: build, render, upload (or skip without Drive), record.
    pub async fn tick(&self) -> anyhow::Result<ReportTick> {
        let now = self.clock.now();
        let day = report_day(now);
        if self.log.is_done(day).await? {
            return Ok(ReportTick::AlreadyDone);
        }
        let (_, to) = report_window(day);
        let Some(report) = self.build(now >= to + SOURCE_GRACE).await? else {
            return Ok(ReportTick::Waiting);
        };
        let bytes = self.renderer.render(&report)?;
        let size = bytes.len();
        let name = file_name(day);
        let status = match &self.uploader {
            None => {
                tracing::warn!(%day, bytes = size, "daily report generated; GDRIVE_* not configured, upload skipped");
                "skipped_no_drive"
            }
            Some(up) => match up.upload(&name, bytes).await {
                Ok(Uploaded::Created) => "uploaded",
                Ok(Uploaded::Replaced) => "replaced",
                Err(e) if now < to + UPLOAD_DEADLINE => {
                    tracing::warn!(error = %format!("{e:#}"), error_type = "ReportUploadFailed", %day, "daily report upload failed; retrying");
                    return Ok(ReportTick::Waiting);
                }
                Err(e) => {
                    tracing::error!(error = %format!("{e:#}"), error_type = "ReportUploadFailed", %day, "daily report upload failed; giving up for this day");
                    "upload_failed"
                }
            },
        };
        self.log.record(day, status, size, now).await?;
        tracing::info!(%day, status, bytes = size, file = %name, "daily report done");
        Ok(ReportTick::Done(status))
    }
}

#[cfg(test)]
mod tests {
    use std::collections::BTreeMap;
    use std::sync::Mutex;

    use async_trait::async_trait;
    use sqlx::{Postgres, Transaction};
    use time::macros::{date, datetime};
    use time::{Date, OffsetDateTime};

    use super::*;
    use crate::domain::report::{
        sample, AlertSpan, ContainerHealth, ContainerUsage, DiskUsage, HourSeries, Llm,
    };
    use crate::domain::{RevenueLine, TopUp};

    struct At(Mutex<OffsetDateTime>);
    impl Clock for At {
        fn now(&self) -> OffsetDateTime {
            *self.0.lock().unwrap()
        }
    }

    #[derive(Default)]
    struct Db {
        done: Mutex<BTreeMap<Date, String>>,
        ranges: Mutex<Vec<(OffsetDateTime, OffsetDateTime)>>,
    }
    #[async_trait]
    impl PaymentRepositoryPort for Arc<Db> {
        async fn save(
            &self,
            _: &mut Transaction<'_, Postgres>,
            _: &TopUp,
            _: Option<&str>,
            _: OffsetDateTime,
        ) -> anyhow::Result<bool> {
            unreachable!("not used by the report")
        }
        async fn revenue(
            &self,
            from: OffsetDateTime,
            to: OffsetDateTime,
        ) -> anyhow::Result<Vec<RevenueLine>> {
            self.ranges.lock().unwrap().push((from, to));
            Ok(vec![])
        }
    }
    #[async_trait]
    impl ReportLogPort for Arc<Db> {
        async fn is_done(&self, day: Date) -> anyhow::Result<bool> {
            Ok(self.done.lock().unwrap().contains_key(&day))
        }
        async fn record(
            &self,
            day: Date,
            status: &str,
            _: usize,
            _: OffsetDateTime,
        ) -> anyhow::Result<()> {
            self.done.lock().unwrap().insert(day, status.to_owned());
            Ok(())
        }
    }

    /// Serves the sample report's sections; `prometheus_down` fails the Prometheus ones.
    struct Source {
        prometheus_down: bool,
    }
    impl Source {
        fn s() -> crate::domain::DailyReport {
            sample(date!(2026 - 11 - 28))
        }
        fn check(&self) -> anyhow::Result<()> {
            if self.prometheus_down {
                anyhow::bail!("prometheus unreachable")
            }
            Ok(())
        }
    }
    #[async_trait]
    impl ReportSourcePort for Source {
        async fn stability(
            &self,
            _: OffsetDateTime,
            _: OffsetDateTime,
        ) -> anyhow::Result<Vec<ContainerHealth>> {
            self.check()?;
            Ok(Self::s().stability.unwrap())
        }
        async fn alerts(
            &self,
            _: OffsetDateTime,
            _: OffsetDateTime,
        ) -> anyhow::Result<Vec<AlertSpan>> {
            Ok(Self::s().alerts.unwrap())
        }
        async fn resources(
            &self,
            _: OffsetDateTime,
            _: OffsetDateTime,
        ) -> anyhow::Result<Vec<ContainerUsage>> {
            self.check()?;
            Ok(Self::s().resources.unwrap())
        }
        async fn disks(&self, _: OffsetDateTime) -> anyhow::Result<Vec<DiskUsage>> {
            self.check()?;
            Ok(Self::s().disks.unwrap())
        }
        async fn llm(&self, _: OffsetDateTime, _: OffsetDateTime) -> anyhow::Result<Llm> {
            self.check()?;
            Ok(Self::s().llm.unwrap())
        }
        async fn traffic(
            &self,
            _: OffsetDateTime,
            _: OffsetDateTime,
        ) -> anyhow::Result<Vec<HourSeries>> {
            self.check()?;
            Ok(Self::s().traffic.unwrap())
        }
    }

    struct Renderer;
    impl ReportRendererPort for Renderer {
        fn render(&self, r: &crate::domain::DailyReport) -> anyhow::Result<Vec<u8>> {
            Ok(format!("{}|{}", r.day, r.stability.is_some()).into_bytes())
        }
    }

    #[derive(Default)]
    struct Drive {
        files: Mutex<BTreeMap<String, Vec<u8>>>,
        fail: bool,
    }
    #[async_trait]
    impl ReportUploadPort for Drive {
        async fn upload(&self, name: &str, bytes: Vec<u8>) -> anyhow::Result<Uploaded> {
            if self.fail {
                anyhow::bail!("drive 503");
            }
            let replaced = self
                .files
                .lock()
                .unwrap()
                .insert(name.to_owned(), bytes)
                .is_some();
            Ok(if replaced {
                Uploaded::Replaced
            } else {
                Uploaded::Created
            })
        }
    }

    fn service(
        db: &Arc<Db>,
        now: OffsetDateTime,
        prometheus_down: bool,
        drive: Option<Arc<Drive>>,
    ) -> ReportService<Arc<Db>, Arc<Db>> {
        ReportService::new(
            db.clone(),
            db.clone(),
            Arc::new(Source { prometheus_down }),
            Arc::new(Renderer),
            drive.map(|d| d as Arc<dyn ReportUploadPort>),
            Arc::new(At(Mutex::new(now))),
        )
    }

    const AT_2300: OffsetDateTime = datetime!(2026-11-28 16:00 UTC);

    #[tokio::test]
    async fn uploads_once_per_day_covering_midnight_to_2300() {
        let db = Arc::new(Db::default());
        let drive = Arc::new(Drive::default());
        let s = service(&db, AT_2300, false, Some(drive.clone()));
        assert_eq!(s.tick().await.unwrap(), ReportTick::Done("uploaded"));
        assert_eq!(s.tick().await.unwrap(), ReportTick::AlreadyDone);
        assert_eq!(
            drive.files.lock().unwrap()["bao-cao-2026-11-28.xlsx"],
            b"2026-11-28|true"
        );
        let ranges = db.ranges.lock().unwrap().clone();
        assert_eq!(
            ranges,
            vec![
                (datetime!(2026-11-27 17:00 UTC), AT_2300),
                (
                    datetime!(2026-11-26 17:00 UTC),
                    datetime!(2026-11-27 16:00 UTC)
                ),
            ],
            "today 00:00-23:00 and the same hours yesterday"
        );
    }

    #[tokio::test]
    async fn a_rerun_of_the_day_replaces_the_file() {
        let drive = Arc::new(Drive::default());
        let first = Arc::new(Db::default());
        service(&first, AT_2300, false, Some(drive.clone()))
            .tick()
            .await
            .unwrap();
        let fresh_log = Arc::new(Db::default()); // e.g. the day's row deleted to regenerate it
        let again = service(
            &fresh_log,
            AT_2300 + Duration::hours(1),
            false,
            Some(drive.clone()),
        );
        assert_eq!(again.tick().await.unwrap(), ReportTick::Done("replaced"));
        assert_eq!(drive.files.lock().unwrap().len(), 1);
    }

    #[tokio::test]
    async fn without_drive_the_report_is_generated_and_the_upload_skipped() {
        let db = Arc::new(Db::default());
        let s = service(&db, AT_2300, false, None);
        assert!(!s.uploads());
        assert_eq!(
            s.tick().await.unwrap(),
            ReportTick::Done("skipped_no_drive")
        );
        assert_eq!(
            db.done.lock().unwrap()[&date!(2026 - 11 - 28)],
            "skipped_no_drive"
        );
    }

    #[tokio::test]
    async fn waits_for_prometheus_then_writes_with_gaps() {
        let db = Arc::new(Db::default());
        let drive = Arc::new(Drive::default());
        let early = service(
            &db,
            AT_2300 + Duration::minutes(10),
            true,
            Some(drive.clone()),
        );
        assert_eq!(early.tick().await.unwrap(), ReportTick::Waiting);
        let late = service(&db, AT_2300 + SOURCE_GRACE, true, Some(drive.clone()));
        assert_eq!(late.tick().await.unwrap(), ReportTick::Done("uploaded"));
        assert_eq!(
            drive.files.lock().unwrap()["bao-cao-2026-11-28.xlsx"],
            b"2026-11-28|false"
        );
    }

    #[tokio::test]
    async fn a_failing_upload_is_retried_until_the_deadline() {
        let db = Arc::new(Db::default());
        let drive = Arc::new(Drive {
            fail: true,
            ..Drive::default()
        });
        let s = service(&db, AT_2300, false, Some(drive.clone()));
        assert_eq!(s.tick().await.unwrap(), ReportTick::Waiting);
        assert!(db.done.lock().unwrap().is_empty());
        let late = service(&db, AT_2300 + UPLOAD_DEADLINE, false, Some(drive));
        assert_eq!(
            late.tick().await.unwrap(),
            ReportTick::Done("upload_failed")
        );
    }

    #[tokio::test]
    async fn before_2300_the_previous_day_is_due() {
        let db = Arc::new(Db::default());
        let s = service(&db, AT_2300 - Duration::minutes(1), false, None);
        s.tick().await.unwrap();
        assert!(db.done.lock().unwrap().contains_key(&date!(2026 - 11 - 27)));
    }
}
