/** The dd/MM/yyyy birth-date field: typing mask and parsing (no calendar check: see birthForm). */
export type Dmy = { y: number; m: number; d: number };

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

/**
 * Segmented fields (dd / mm / yyyy, hh : mm): what typing `raw` into segment `index` does. Digits
 * fill that segment and spill into the next ones (a paste or a fill of "15081994"); a full segment
 * moves focus on, like a time input. A first digit above `maxFirst` (4 for a day, 2 for a month)
 * cannot start a two-digit value, so it is padded ("4" -> "04") and focus moves on.
 */
export function typeIntoSegments(
  parts: string[],
  index: number,
  raw: string,
  lens: number[],
  maxFirst: number[] = [3, 1, 9],
): { parts: string[]; focus: number } {
  const next = [...parts];
  let digits = raw.replace(/\D/g, "");
  let i = index;
  next[i] = "";
  let focus = index;
  while (i < lens.length) {
    const take = digits.slice(0, lens[i]);
    digits = digits.slice(take.length);
    next[i] = take;
    focus = i;
    const full = take.length === lens[i];
    const early = take.length === 1 && lens[i] === 2 && Number(take) > (maxFirst[i] ?? 9);
    if (early) next[i] = `0${take}`;
    if ((full || early) && i < lens.length - 1) {
      focus = i + 1;
      if (digits.length === 0) break;
      i++;
      continue;
    }
    break;
  }
  return { parts: next, focus };
}

export function joinSegments(parts: string[], sep: string): string {
  return parts.every((p) => p === "") ? "" : parts.join(sep);
}

export function splitSegments(value: string, sep: string, n: number): string[] {
  const s = value ? value.split(sep) : [];
  return Array.from({ length: n }, (_, i) => s[i] ?? "");
}
