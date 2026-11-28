//! Writes the daily report built from fixture data, so the owner can preview the sheets before prod runs it.
//! `cargo run -p notify-svc --example sample_report -- [OUT.xlsx]` (default `bao-cao-mau.xlsx`); CI uploads it.

use notify_svc::adapters::xlsx::XlsxRenderer;
use notify_svc::domain::report::sample;
use time::macros::date;

fn main() -> anyhow::Result<()> {
    let out = std::env::args()
        .nth(1)
        .unwrap_or_else(|| "bao-cao-mau.xlsx".to_owned());
    let bytes = XlsxRenderer::to_bytes(&sample(date!(2026 - 11 - 28)))?;
    std::fs::write(&out, &bytes)?;
    eprintln!("sample report: {out} ({} bytes)", bytes.len());
    Ok(())
}
