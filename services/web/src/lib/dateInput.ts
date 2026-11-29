/** The dd/MM/yyyy birth-date field: typing mask and parsing (no calendar check: see birthForm). */
export type Dmy = { y: number; m: number; d: number };

/**
 * Formats what the visitor typed as dd/MM/yyyy while they type. Digits fill day, month, year in
 * turn; any non-digit acts as a separator (a one-digit day or month before it is padded). A slash
 * is shown only once the next part has a digit, or when typed, so backspace can always remove it.
 */
export function maskDate(raw: string): string {
  const parts = ["", "", ""];
  let i = 0;
  let explicitSep = false;
  for (const ch of raw) {
    if (/\d/.test(ch)) {
      if (i < 2 && parts[i].length === 2) i++;
      if (parts[i].length < (i === 2 ? 4 : 2)) parts[i] += ch;
      explicitSep = false;
    } else if (i < 2 && parts[i].length > 0) {
      if (parts[i].length === 1) parts[i] = `0${parts[i]}`;
      i++;
      explicitSep = true;
    }
  }
  let out = parts[0];
  if (parts[1] || (i >= 1 && explicitSep && !parts[2])) out += `/${parts[1]}`;
  if (parts[2] || (i === 2 && explicitSep)) out += `/${parts[2]}`;
  return out;
}

/** d/M/yyyy with day 1-31 and month 1-12, else null. Whether the day exists depends on the calendar. */
export function parseDmy(s: string): Dmy | null {
  const r = /^(\d{1,2})\/(\d{1,2})\/(\d{4})$/.exec(s.trim());
  if (!r) return null;
  const [d, m, y] = [Number(r[1]), Number(r[2]), Number(r[3])];
  if (d < 1 || d > 31 || m < 1 || m > 12) return null;
  return { y, m, d };
}

const pad = (n: number, w = 2) => String(n).padStart(w, "0");

export function formatDmy({ y, m, d }: Dmy): string {
  return `${pad(d)}/${pad(m)}/${pad(y, 4)}`;
}
