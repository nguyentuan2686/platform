/** Typing help for the "xem số" field: a mask per kind and what to send to the API. */
export type NumberKind = "sim" | "bank" | "plate";

const LIMIT: Record<NumberKind, number> = { sim: 10, bank: 19, plate: 12 };

function group(digits: string, sizes: number[]): string {
  const out: string[] = [];
  let i = 0;
  for (const s of sizes) {
    if (i >= digits.length) break;
    out.push(digits.slice(i, i + s));
    i += s;
  }
  return out.join(" ");
}

/** "0912 345 678", "1903 6655 1234 01", "30A-123.45": the value shown while the visitor types. */
export function formatNumberInput(kind: NumberKind, raw: string): string {
  if (kind === "plate") return raw.toUpperCase().replace(/[^A-Z0-9.-]/g, "").slice(0, LIMIT.plate);
  const digits = raw.replace(/\D/g, "").slice(0, LIMIT[kind]);
  return kind === "sim" ? group(digits, [4, 3, 3]) : group(digits, [4, 4, 4, 4, 3]);
}

/** Digits only for a phone or account number; a plate as typed (its letters and dots matter). */
export function numberForApi(kind: NumberKind, shown: string): string {
  return kind === "plate" ? shown.trim() : shown.replace(/\D/g, "");
}

/** A short hint while the number is incomplete, else "". */
export function numberHint(kind: NumberKind, shown: string): string {
  const n = shown.replace(/\D/g, "").length;
  if (kind === "sim" && n > 0 && n < 10) return `Còn thiếu ${10 - n} số (số di động có 10 số).`;
  if (kind === "bank" && n > 0 && n < 6) return "Số tài khoản có từ 6 đến 19 chữ số.";
  return "";
}
