import { readFileSync, writeFileSync } from "node:fs";

const records = {};
const root = new URL("../../../knowledge/astro/", import.meta.url);
for (const file of [
  "natal/sun-moon-signs.vi.jsonl", "natal/sun-moon-houses.vi.jsonl",
  "natal/mercury-signs.vi.jsonl", "natal/aspects.vi.jsonl",
  "transits/moon-sign-house.vi.jsonl"
]) {
  for (const line of readFileSync(new URL(file, root), "utf8").split(/\r?\n/).filter(Boolean)) {
    const record = JSON.parse(line);
    if (record.status === "approved" && record.lang === "vi") records[record.key] = record.content;
  }
}
writeFileSync(new URL("../data/approved-public.json", import.meta.url), JSON.stringify(records, null, 2) + "\n");
