const MIN_IMPRESSIONS = 100;
const LOW_CTR = 0.015;

export function reviewPages(rows, publicPages) {
  const eligible = new Set(publicPages);
  return rows.flatMap((row) => {
    const [url] = row.keys ?? [];
    if (!eligible.has(url) || ![row.clicks, row.impressions, row.ctr, row.position].every(Number.isFinite) ||
      row.impressions < MIN_IMPRESSIONS) return [];

    const reasons = [];
    if (row.ctr < LOW_CTR) reasons.push("low-ctr");
    if (row.position >= 5 && row.position <= 20) reasons.push("position-5-to-20");
    if (!reasons.length) return [];

    const { clicks, impressions, ctr, position } = row;
    return [{ url, clicks, impressions, ctr, position, reasons }];
  }).sort((a, b) => b.impressions - a.impressions || a.url.localeCompare(b.url));
}
