// Seeded, deterministic numbers for the admin dashboard stubs (identity, payment, reading): a believable month of a
// small site, so the e2e can assert exact figures and the screenshots look like a real console. Test data only.

const DAY_MS = 86400_000;
const VN_MS = 7 * 3600_000;

/** Today's Vietnam calendar day, yyyy-mm-dd. */
export const vnToday = () => new Date(Date.now() + VN_MS).toISOString().slice(0, 10);
const dayBefore = (day, n) => new Date(Date.parse(`${day}T00:00:00Z`) - n * DAY_MS).toISOString().slice(0, 10);

/** 30 entries, oldest first, ending today; `f(i)` gives the value of entry i (0 = 29 days ago). */
export function series(f) {
  const today = vnToday();
  return Array.from({ length: 30 }, (_, i) => ({ day: dayBefore(today, 29 - i), value: Math.max(0, Math.round(f(i))) }));
}

/** A wavy daily curve: a base growing over the month, a weekly rhythm and some deterministic noise. */
export const wave = (base, growth, amp, seed = 1) => (i) =>
  base + growth * i + amp * Math.sin((i + seed) * 0.9) + (amp / 2) * Math.cos((i * seed) % 7);

/** The window object of the spec from a series (today, 7 and 30 days) plus the given previous periods and total. */
export function windowOf(s, { prev_d7, prev_d30, total }) {
  const sum = (a) => a.reduce((t, p) => t + p.value, 0);
  const w = { today: s[29].value, d7: sum(s.slice(23)), d30: sum(s), prev_d7, prev_d30 };
  return total === undefined ? w : { total, ...w };
}

/** Adds `n` to today in a window (a live event the stub saw during the test). */
export function bump(w, n) {
  return { ...w, ...(w.total !== undefined ? { total: w.total + n } : {}), today: w.today + n, d7: w.d7 + n, d30: w.d30 + n };
}

export const zero = () => ({ total: 0, today: 0, d7: 0, d30: 0, prev_d7: 0, prev_d30: 0 });
