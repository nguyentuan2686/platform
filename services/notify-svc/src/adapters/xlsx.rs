//! The `.xlsx` of the daily report: sheet builders (report -> plain rows, unit-tested on fixtures) and a thin writer
//! (rows -> `rust_xlsxwriter` formats). Every label is Vietnamese; no user identifier ever reaches a cell.

use rust_xlsxwriter::{Color, Format, FormatAlign, Workbook, Worksheet, XlsxError};

use crate::application::ReportRendererPort;
use crate::domain::report::{
    count, detect_anomalies, has_history, vn_date, vn_time, vnd_total, Value, Verdict,
};
use crate::domain::topup::package_label;
use crate::domain::{DailyReport, RevenueLine};

/// One cell, typed so the writer can format it.
#[derive(Debug, Clone, PartialEq)]
pub enum Cell {
    Text(String),
    Int(i64),
    Num(f64),
    /// A percentage given as 0..100.
    Pct(f64),
    Vnd(i64),
    Verdict(Verdict),
    Empty,
}

impl Cell {
    fn text(s: impl Into<String>) -> Self {
        Cell::Text(s.into())
    }
}

/// A titled table.
#[derive(Debug, Clone, PartialEq)]
pub struct Block {
    pub title: String,
    pub header: Vec<String>,
    pub rows: Vec<Vec<Cell>>,
}

#[derive(Debug, Clone, PartialEq)]
pub struct Sheet {
    pub name: &'static str,
    pub blocks: Vec<Block>,
}

const UNAVAILABLE: &str = "không lấy được";

fn hdr(cols: &[&str]) -> Vec<String> {
    cols.iter().map(|c| (*c).to_owned()).collect()
}

fn unavailable(title: &str, header: Vec<String>) -> Block {
    Block {
        title: title.to_owned(),
        header,
        rows: vec![vec![Cell::text(UNAVAILABLE)]],
    }
}

fn opt(v: Option<f64>) -> Cell {
    v.map_or(Cell::Empty, Cell::Num)
}

fn mib(bytes: f64) -> f64 {
    bytes / 1_048_576.0
}

fn gib(bytes: f64) -> f64 {
    bytes / 1_073_741_824.0
}

fn usd(micro: f64) -> f64 {
    micro / 1_000_000.0
}

/// All six sheets, in order.
#[must_use]
pub fn sheets(r: &DailyReport) -> Vec<Sheet> {
    vec![
        overview(r),
        stability(r),
        resources(r),
        revenue(r),
        llm(r),
        traffic(r),
    ]
}

#[must_use]
pub fn overview(r: &DailyReport) -> Sheet {
    let rows = r
        .overview()
        .into_iter()
        .map(|o| {
            let value = match o.value {
                Value::Text(t) => Cell::Text(t),
                Value::Count(n) => Cell::Int(count(n)),
                Value::Percent(p) => Cell::Pct(p),
                Value::Vnd(v) => Cell::Vnd(v),
                Value::Unavailable => Cell::text(UNAVAILABLE),
            };
            vec![
                Cell::text(o.area),
                Cell::text(o.item),
                value,
                o.verdict.map_or(Cell::Empty, Cell::Verdict),
                Cell::Text(o.note),
            ]
        })
        .collect();
    Sheet {
        name: "Tổng quan",
        blocks: vec![Block {
            title: format!("Báo cáo ngày {} (00:00–23:00 giờ Việt Nam)", vn_date(r.day)),
            header: hdr(&["Lĩnh vực", "Chỉ số", "Giá trị", "Đánh giá", "Ghi chú"]),
            rows,
        }],
    }
}

#[must_use]
pub fn stability(r: &DailyReport) -> Sheet {
    let h1 = hdr(&[
        "Namespace",
        "Container",
        "Sẵn sàng (%)",
        "Request",
        "Lỗi 5xx (%)",
        "p95 (ms)",
        "Khởi động lại",
        "OOM / CrashLoop",
    ]);
    let containers = match &r.stability {
        None => unavailable("Theo container", h1),
        Some(list) => Block {
            title: "Theo container".into(),
            header: h1,
            rows: list
                .iter()
                .map(|c| {
                    vec![
                        Cell::text(&c.namespace),
                        Cell::text(&c.container),
                        c.availability_pct.map_or(Cell::Empty, Cell::Pct),
                        c.requests.map_or(Cell::Empty, |n| Cell::Int(count(n))),
                        c.error_pct.map_or(Cell::Empty, Cell::Pct),
                        opt(c.p95_ms),
                        Cell::Int(count(c.restarts)),
                        Cell::Text(c.bad_states.join(", ")),
                    ]
                })
                .collect(),
        },
    };
    let h2 = hdr(&[
        "Cảnh báo",
        "Bắt đầu",
        "Kết thúc",
        "Thời lượng (phút)",
        "Kết thúc thế nào",
    ]);
    let alerts = match &r.alerts {
        None => unavailable("Cảnh báo", h2),
        Some(a) if a.is_empty() => Block {
            title: "Cảnh báo".into(),
            header: h2,
            rows: vec![vec![Cell::text("không có cảnh báo nào")]],
        },
        Some(a) => Block {
            title: "Cảnh báo".into(),
            header: h2,
            rows: a
                .iter()
                .map(|x| {
                    vec![
                        Cell::text(&x.name),
                        Cell::Text(vn_time(x.start)),
                        x.end
                            .map_or(Cell::text("đang báo"), |e| Cell::Text(vn_time(e))),
                        Cell::Int(x.duration(r.to).whole_minutes()),
                        Cell::text(x.resolution.label()),
                    ]
                })
                .collect(),
        },
    };
    Sheet {
        name: "Ổn định",
        blocks: vec![containers, alerts],
    }
}

#[must_use]
pub fn resources(r: &DailyReport) -> Sheet {
    let h1 = hdr(&[
        "Namespace",
        "Pod",
        "Container",
        "CPU TB (core)",
        "CPU max (core)",
        "CPU limit (core)",
        "RAM TB (MiB)",
        "RAM max (MiB)",
        "RAM limit (MiB)",
        "RAM max / limit (%)",
    ]);
    let usage = match &r.resources {
        None => unavailable("CPU và RAM theo container", h1),
        Some(list) => Block {
            title: "CPU và RAM theo container".into(),
            header: h1,
            rows: list
                .iter()
                .map(|c| {
                    vec![
                        Cell::text(&c.namespace),
                        Cell::text(&c.pod),
                        Cell::text(&c.container),
                        Cell::Num(c.cpu_avg),
                        Cell::Num(c.cpu_max),
                        opt(c.cpu_limit),
                        Cell::Num(mib(c.mem_avg)),
                        Cell::Num(mib(c.mem_max)),
                        opt(c.mem_limit.map(mib)),
                        c.mem_limit
                            .filter(|l| *l > 0.0)
                            .map_or(Cell::Empty, |l| Cell::Pct(100.0 * c.mem_max / l)),
                    ]
                })
                .collect(),
        },
    };
    let h2 = hdr(&[
        "Ổ",
        "Đã dùng (GiB)",
        "Dung lượng (GiB)",
        "Đã dùng (%)",
        "Tăng so với 24 giờ trước (MiB)",
    ]);
    let disks = match &r.disks {
        None => unavailable("Ổ đĩa", h2),
        Some(list) => Block {
            title: "Ổ đĩa".into(),
            header: h2,
            rows: list
                .iter()
                .map(|d| {
                    vec![
                        Cell::text(&d.name),
                        Cell::Num(gib(d.used)),
                        Cell::Num(gib(d.capacity)),
                        Cell::Pct(d.used_pct()),
                        d.used_a_day_ago.map_or(Cell::text("chưa có số liệu"), |y| {
                            Cell::Num(mib(d.used - y))
                        }),
                    ]
                })
                .collect(),
        },
    };
    Sheet {
        name: "Tài nguyên",
        blocks: vec![usage, disks],
    }
}

fn revenue_by_package(lines: &[RevenueLine], code: &str, currency: &str) -> (i64, i64) {
    lines
        .iter()
        .filter(|l| l.product_code == code && l.total.currency == currency)
        .fold((0, 0), |(n, minor), l| (n + l.count, minor + l.total.minor))
}

#[must_use]
pub fn revenue(r: &DailyReport) -> Sheet {
    let mut keys: Vec<(String, String)> = r
        .revenue_today
        .iter()
        .chain(&r.revenue_yesterday)
        .map(|l| (l.product_code.clone(), l.total.currency.clone()))
        .collect();
    keys.sort_by(|a, b| (a.1 != "VND", &a.0).cmp(&(b.1 != "VND", &b.0)));
    keys.dedup();
    let mut rows: Vec<Vec<Cell>> = keys
        .iter()
        .map(|(code, cur)| {
            let (n, minor) = revenue_by_package(&r.revenue_today, code, cur);
            let (ny, minor_y) = revenue_by_package(&r.revenue_yesterday, code, cur);
            let money = |m: i64| {
                if cur == "VND" {
                    Cell::Vnd(m / 100)
                } else {
                    Cell::Text(format!(
                        "{:.2} {cur}",
                        f64::from(i32::try_from(m).unwrap_or(i32::MAX)) / 100.0
                    ))
                }
            };
            vec![
                Cell::Text(package_label(code)),
                Cell::Int(n),
                money(minor),
                Cell::Int(ny),
                money(minor_y),
                money(minor - minor_y),
            ]
        })
        .collect();
    let (total, n) = vnd_total(&r.revenue_today);
    let (total_y, n_y) = vnd_total(&r.revenue_yesterday);
    rows.push(vec![
        Cell::text("Tổng (VND)"),
        Cell::Int(n),
        Cell::Vnd(total),
        Cell::Int(n_y),
        Cell::Vnd(total_y),
        Cell::Vnd(total - total_y),
    ]);
    Sheet {
        name: "Doanh thu",
        blocks: vec![Block {
            title: format!(
                "Doanh thu theo gói, 00:00–23:00 ngày {} so với cùng giờ hôm trước (không có thông tin người dùng)",
                vn_date(r.day)
            ),
            header: hdr(&["Gói", "Số lần", "Tổng", "Hôm qua: số lần", "Hôm qua: tổng", "Chênh lệch"]),
            rows,
        }],
    }
}

// Nineteen columns, written out: long but linear.
#[allow(clippy::too_many_lines)]
#[must_use]
pub fn llm(r: &DailyReport) -> Sheet {
    let h1 = hdr(&[
        "Provider",
        "Gọi",
        "Thành công",
        "429",
        "Bị cắt cụt",
        "Từ chối",
        "Lỗi",
        "Bỏ qua: đang chờ sau 429",
        "Bỏ qua: hết lượt ngày",
        "Bỏ qua: hết ngân sách",
        "Câu trả lời",
        "KHONG_DU_TU_LIEU",
        "NGOAI_PHAM_VI",
        "Bộ lọc chặn",
        "Token vào",
        "Token ra",
        "Chi hôm nay (USD)",
        "Chi tháng này (USD)",
        "Ngân sách tháng (USD)",
    ]);
    let h2 = hdr(&["Provider", "Từ", "Đến", "Thời lượng (giờ)"]);
    let Some(l) = &r.llm else {
        return Sheet {
            name: "LLM",
            blocks: vec![
                unavailable("Theo provider", h1),
                unavailable("Hết hạn mức", h2),
            ],
        };
    };
    let i = |v: f64| Cell::Int(count(v));
    let providers = Block {
        title: "Theo provider".into(),
        header: h1,
        rows: l
            .providers
            .iter()
            .map(|p| {
                vec![
                    Cell::text(&p.provider),
                    i(p.calls()),
                    i(p.ok),
                    i(p.rate_limited),
                    i(p.truncated),
                    i(p.refused),
                    i(p.errors),
                    i(p.skipped_exhausted),
                    i(p.skipped_daily_limit),
                    i(p.skipped_budget),
                    i(p.answered),
                    i(p.khong_du_tu_lieu),
                    i(p.ngoai_pham_vi),
                    i(p.filter_rejected),
                    i(p.tokens_in),
                    i(p.tokens_out),
                    Cell::Num(usd(p.cost_micro_usd)),
                    Cell::Num(usd(p.month_spend_micro_usd)),
                    p.budget_micro_usd
                        .map_or(Cell::text("miễn phí"), |b| Cell::Num(usd(b))),
                ]
            })
            .collect(),
    };
    let mut windows: Vec<Vec<Cell>> = l
        .exhausted
        .iter()
        .map(|w| {
            let end = w.start + time::Duration::hours(i64::from(w.hours));
            vec![
                Cell::text(&w.provider),
                Cell::Text(vn_time(w.start)),
                Cell::Text(vn_time(end)),
                Cell::Int(i64::from(w.hours)),
            ]
        })
        .collect();
    if windows.is_empty() {
        windows.push(vec![Cell::text("không provider nào hết hạn mức")]);
    }
    let verdict = if l.all_providers_exhausted > 0.0 {
        format!(
            "Hạn mức miễn phí KHÔNG đủ: {} câu hỏi thất bại vì mọi provider đều hết lượt",
            count(l.all_providers_exhausted)
        )
    } else {
        "Hạn mức miễn phí đủ: không câu hỏi nào thất bại vì hết lượt".to_owned()
    };
    Sheet {
        name: "LLM",
        blocks: vec![
            providers,
            Block {
                title: "Hết hạn mức (giờ có provider bị bỏ qua vì đang chờ sau 429)".into(),
                header: h2,
                rows: windows,
            },
            Block {
                title: verdict,
                header: Vec::new(),
                rows: vec![],
            },
        ],
    }
}

#[must_use]
pub fn traffic(r: &DailyReport) -> Sheet {
    let h2 = hdr(&[
        "Nhóm",
        "Loại",
        "Bắt đầu",
        "Thời lượng (giờ)",
        "Đỉnh / giờ",
        "Mức thường (trung vị 7 ngày)",
        "409/429 đã trả",
        "Cảnh báo trong lúc đó",
        "Kết thúc thế nào",
    ]);
    let Some(series) = &r.traffic else {
        return Sheet {
            name: "Lưu lượng",
            blocks: vec![
                unavailable("Request theo giờ", hdr(&["Giờ"])),
                unavailable("Bất thường", h2),
            ],
        };
    };
    let mut header = hdr(&["Giờ"]);
    header.extend(series.iter().map(|s| s.group.clone()));
    header.push("409/429 (tất cả)".to_owned());
    let hours = series.iter().map(|s| s.today.len()).max().unwrap_or(0);
    let hourly = Block {
        title: "Request theo giờ".into(),
        header,
        rows: (0..hours)
            .map(|h| {
                let mut row = vec![Cell::Text(format!("{h:02}:00"))];
                row.extend(
                    series
                        .iter()
                        .map(|s| Cell::Int(count(s.today.get(h).copied().unwrap_or(0.0)))),
                );
                row.push(Cell::Int(count(
                    series
                        .iter()
                        .map(|s| s.rejects.get(h).copied().unwrap_or(0.0))
                        .sum(),
                )));
                row
            })
            .collect(),
    };
    let anomalies = detect_anomalies(series, r.alerts.as_deref().unwrap_or(&[]), r.from);
    let mut rows: Vec<Vec<Cell>> = anomalies
        .iter()
        .map(|a| {
            vec![
                Cell::text(&a.group),
                Cell::text(a.kind.label()),
                Cell::Text(format!("{:02}:00", a.start_hour)),
                Cell::Int(i64::from(a.hours)),
                Cell::Int(count(a.peak)),
                Cell::Num(a.baseline),
                Cell::Int(count(a.rejects_served)),
                Cell::Text(if a.alerts.is_empty() {
                    "không".into()
                } else {
                    a.alerts.join(", ")
                }),
                Cell::Text(
                    a.ended_at_hour
                        .map_or("kéo dài tới cuối kỳ (23:00)".into(), |h| {
                            format!("trở lại bình thường lúc {h:02}:00")
                        }),
                ),
            ]
        })
        .collect();
    if rows.is_empty() {
        let msg = if series.iter().any(has_history) {
            "không có bất thường"
        } else {
            "chưa đủ dữ liệu so sánh"
        };
        rows.push(vec![Cell::text(msg)]);
    }
    Sheet {
        name: "Lưu lượng",
        blocks: vec![
            hourly,
            Block {
                title: "Bất thường: một giờ cao hơn 3 lần trung vị cùng giờ của 7 ngày trước (ít nhất 20 request, 409/429: 10)".into(),
                header: h2,
                rows,
            },
        ],
    }
}

/// Writes the sheets into an `.xlsx` with `rust_xlsxwriter`.
pub struct XlsxRenderer;

struct Formats {
    title: Format,
    header: Format,
    int: Format,
    num: Format,
    pct: Format,
    vnd: Format,
    green: Format,
    yellow: Format,
    red: Format,
    grey: Format,
}

impl Formats {
    fn new() -> Self {
        let verdict = |c: u32| {
            Format::new()
                .set_background_color(Color::RGB(c))
                .set_bold()
                .set_align(FormatAlign::Center)
        };
        Self {
            title: Format::new().set_bold().set_font_size(13),
            header: Format::new()
                .set_bold()
                .set_background_color(Color::RGB(0x00D9_E1F2))
                .set_text_wrap(),
            int: Format::new().set_num_format("#,##0"),
            num: Format::new().set_num_format("#,##0.00"),
            pct: Format::new().set_num_format("0.00%"),
            vnd: Format::new().set_num_format("#,##0 \"đ\""),
            green: verdict(0x00C6_EFCE),
            yellow: verdict(0x00FF_EB9C),
            red: verdict(0x00FF_C7CE),
            grey: verdict(0x00E7_E6E6),
        }
    }
}

fn write_cell(
    ws: &mut Worksheet,
    f: &Formats,
    row: u32,
    col: u16,
    cell: &Cell,
) -> Result<(), XlsxError> {
    // Numbers of one day's report are far below 2^53: the f64 conversions are exact.
    #[allow(clippy::cast_precision_loss)]
    match cell {
        Cell::Text(t) => ws.write_string(row, col, t).map(|_| ()),
        Cell::Int(n) => ws
            .write_number_with_format(row, col, *n as f64, &f.int)
            .map(|_| ()),
        Cell::Num(v) => ws
            .write_number_with_format(row, col, *v, &f.num)
            .map(|_| ()),
        Cell::Pct(p) => ws
            .write_number_with_format(row, col, *p / 100.0, &f.pct)
            .map(|_| ()),
        Cell::Vnd(v) => ws
            .write_number_with_format(row, col, *v as f64, &f.vnd)
            .map(|_| ()),
        Cell::Verdict(v) => {
            let fmt = match v {
                Verdict::Green => &f.green,
                Verdict::Yellow => &f.yellow,
                Verdict::Red => &f.red,
                Verdict::Unknown => &f.grey,
            };
            ws.write_string_with_format(row, col, v.label(), fmt)
                .map(|_| ())
        }
        Cell::Empty => Ok(()),
    }
}

fn write_sheet(ws: &mut Worksheet, f: &Formats, sheet: &Sheet) -> Result<(), XlsxError> {
    ws.set_name(sheet.name)?;
    let cols = sheet
        .blocks
        .iter()
        .map(|b| b.header.len().max(1))
        .max()
        .unwrap_or(1);
    for c in 0..u16::try_from(cols).unwrap_or(u16::MAX) {
        ws.set_column_width(c, if c == 0 { 30 } else { 18 })?;
    }
    let mut row: u32 = 0;
    for block in &sheet.blocks {
        ws.write_string_with_format(row, 0, &block.title, &f.title)?;
        row += 1;
        if !block.header.is_empty() {
            for (c, h) in block.header.iter().enumerate() {
                ws.write_string_with_format(
                    row,
                    u16::try_from(c).unwrap_or(u16::MAX),
                    h.as_str(),
                    &f.header,
                )?;
            }
            row += 1;
        }
        for cells in &block.rows {
            for (c, cell) in cells.iter().enumerate() {
                write_cell(ws, f, row, u16::try_from(c).unwrap_or(u16::MAX), cell)?;
            }
            row += 1;
        }
        row += 1;
    }
    Ok(())
}

impl XlsxRenderer {
    pub fn to_bytes(report: &DailyReport) -> anyhow::Result<Vec<u8>> {
        let f = Formats::new();
        let mut wb = Workbook::new();
        for sheet in sheets(report) {
            write_sheet(wb.add_worksheet(), &f, &sheet)?;
        }
        Ok(wb.save_to_buffer()?)
    }
}

impl ReportRendererPort for XlsxRenderer {
    fn render(&self, report: &DailyReport) -> anyhow::Result<Vec<u8>> {
        Self::to_bytes(report)
    }
}

#[cfg(test)]
mod tests {
    use time::macros::date;

    use super::*;
    use crate::domain::report::sample;

    fn find<'a>(s: &'a Sheet, title_prefix: &str) -> &'a Block {
        s.blocks
            .iter()
            .find(|b| b.title.starts_with(title_prefix))
            .unwrap_or_else(|| panic!("{title_prefix}"))
    }

    #[test]
    fn six_vietnamese_sheets_in_order() {
        let names: Vec<&str> = sheets(&sample(date!(2026 - 11 - 28)))
            .iter()
            .map(|s| s.name)
            .collect();
        assert_eq!(
            names,
            [
                "Tổng quan",
                "Ổn định",
                "Tài nguyên",
                "Doanh thu",
                "LLM",
                "Lưu lượng"
            ]
        );
    }

    #[test]
    fn overview_states_the_window_and_colours_verdicts() {
        let s = overview(&sample(date!(2026 - 11 - 28)));
        let b = &s.blocks[0];
        assert!(b.title.contains("28/11/2026") && b.title.contains("00:00–23:00"));
        let row = |item: &str| {
            b.rows
                .iter()
                .find(|r| r[1] == Cell::text(item))
                .unwrap_or_else(|| panic!("{item}"))
        };
        assert_eq!(row("Doanh thu (VND)")[2], Cell::Vnd(170_000));
        assert_eq!(row("Pod khởi động lại")[3], Cell::Verdict(Verdict::Red));
        // (5200 x 0.2% + 1830 x 2.3%) / 8090 requests = 0.65%: below 1%
        assert_eq!(row("Tỷ lệ lỗi 5xx")[3], Cell::Verdict(Verdict::Green));
        assert!(
            matches!(&row("Khoảng thời gian")[4], Cell::Text(t) if t.contains("23:00–24:00 không nằm trong"))
        );
    }

    #[test]
    fn stability_lists_containers_and_how_alerts_ended() {
        let s = stability(&sample(date!(2026 - 11 - 28)));
        let c = find(&s, "Theo container");
        let tuvi = c
            .rows
            .iter()
            .find(|r| r[1] == Cell::text("reading-tuvi"))
            .unwrap();
        assert_eq!(tuvi[7], Cell::text("OOMKilled"));
        assert_eq!(tuvi[6], Cell::Int(2));
        let a = find(&s, "Cảnh báo");
        assert_eq!(
            a.rows[0],
            vec![
                Cell::text("Pod restart loop"),
                Cell::text("14:05 28/11"),
                Cell::text("14:25 28/11"),
                Cell::Int(20),
                Cell::text("hết sau khi pod khởi động lại"),
            ]
        );
        assert_eq!(a.rows[1][4], Cell::text("tự hết"));
    }

    #[test]
    fn resources_show_limits_and_growth() {
        let s = resources(&sample(date!(2026 - 11 - 28)));
        let u = find(&s, "CPU và RAM");
        let tuvi = u
            .rows
            .iter()
            .find(|r| r[2] == Cell::text("reading-tuvi"))
            .unwrap();
        assert!(
            matches!(tuvi[9], Cell::Pct(p) if (p - 98.632).abs() < 0.01),
            "{:?}",
            tuvi[9]
        );
        assert_eq!(tuvi[5], Cell::Empty, "no CPU limit");
        let d = find(&s, "Ổ đĩa");
        assert!(
            matches!(d.rows[0][4], Cell::Num(m) if (m - 204.8).abs() < 0.1),
            "{:?}",
            d.rows[0][4]
        );
    }

    #[test]
    fn revenue_compares_with_yesterday_without_user_data() {
        let s = revenue(&sample(date!(2026 - 11 - 28)));
        let b = &s.blocks[0];
        assert_eq!(
            b.rows[0][..3],
            [
                Cell::text("CREDIT_1 (1 lượt)"),
                Cell::Int(2),
                Cell::Vnd(20_000)
            ]
        );
        assert_eq!(
            b.rows[1],
            vec![
                Cell::text("CREDIT_5 (5 lượt)"),
                Cell::Int(3),
                Cell::Vnd(150_000),
                Cell::Int(2),
                Cell::Vnd(100_000),
                Cell::Vnd(50_000),
            ]
        );
        assert_eq!(
            b.rows.last().unwrap()[..3],
            [Cell::text("Tổng (VND)"), Cell::Int(5), Cell::Vnd(170_000)]
        );
    }

    #[test]
    fn llm_lists_providers_quota_windows_and_the_verdict() {
        let s = llm(&sample(date!(2026 - 11 - 28)));
        let p = find(&s, "Theo provider");
        let gemini = &p.rows[0];
        assert_eq!(
            (
                gemini[0].clone(),
                gemini[1].clone(),
                gemini[3].clone(),
                gemini[11].clone()
            ),
            (
                Cell::text("gemini"),
                Cell::Int(64),
                Cell::Int(3),
                Cell::Int(3)
            )
        );
        assert_eq!(p.rows[2][18], Cell::Num(5.0), "claude budget in USD");
        assert_eq!(p.rows[0][18], Cell::text("miễn phí"));
        let w = find(&s, "Hết hạn mức");
        assert_eq!(
            w.rows[0],
            vec![
                Cell::text("gemini"),
                Cell::text("20:00 28/11"),
                Cell::text("22:00 28/11"),
                Cell::Int(2)
            ]
        );
        assert!(s.blocks[2].title.starts_with("Hạn mức miễn phí đủ"));
    }

    #[test]
    fn traffic_has_hourly_groups_and_described_anomalies() {
        let s = traffic(&sample(date!(2026 - 11 - 28)));
        let h = &s.blocks[0];
        assert_eq!(
            h.header,
            [
                "Giờ",
                "Trang web",
                "Hỏi đáp",
                "/api/xem-so",
                "Thanh toán",
                "409/429 (tất cả)"
            ]
        );
        assert_eq!(h.rows.len(), 23, "00:00..22:00");
        assert_eq!(h.rows[20][2], Cell::Int(260));
        let a = &s.blocks[1];
        assert_eq!(a.rows.len(), 2, "{:?}", a.rows);
        assert_eq!(
            a.rows[0][..5],
            [
                Cell::text("Hỏi đáp"),
                Cell::text("lưu lượng cao bất thường"),
                Cell::text("20:00"),
                Cell::Int(2),
                Cell::Int(260)
            ]
        );
        assert_eq!(a.rows[0][6], Cell::Int(47), "409/429 served during it");
        assert_eq!(a.rows[0][7], Cell::text("Error rate high"));
        assert_eq!(a.rows[0][8], Cell::text("trở lại bình thường lúc 22:00"));
    }

    #[test]
    fn without_history_traffic_says_so() {
        let mut r = sample(date!(2026 - 11 - 28));
        for s in r.traffic.as_mut().unwrap() {
            s.history.clear();
            s.rejects_history.clear();
        }
        assert_eq!(
            traffic(&r).blocks[1].rows,
            vec![vec![Cell::text("chưa đủ dữ liệu so sánh")]]
        );
    }

    #[test]
    fn unavailable_sections_say_so_and_still_render() {
        let r = DailyReport {
            stability: None,
            llm: None,
            traffic: None,
            resources: None,
            disks: None,
            alerts: None,
            ..sample(date!(2026 - 11 - 28))
        };
        for s in sheets(&r).iter().skip(1).filter(|s| s.name != "Doanh thu") {
            assert!(
                s.blocks
                    .iter()
                    .any(|b| b.rows == vec![vec![Cell::text(UNAVAILABLE)]]),
                "{}",
                s.name
            );
        }
        let bytes = XlsxRenderer::to_bytes(&r).unwrap();
        assert!(bytes.starts_with(b"PK"));
    }

    #[test]
    fn renders_a_real_xlsx() {
        let bytes = XlsxRenderer.render(&sample(date!(2026 - 11 - 28))).unwrap();
        assert!(bytes.starts_with(b"PK\x03\x04"), "zip container");
        assert!(bytes.len() > 5_000, "{} bytes", bytes.len());
    }
}
