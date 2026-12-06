import assert from "node:assert/strict";
import { test } from "node:test";
import { reviewPages } from "./review-pages.mjs";

const row = (slug, impressions, ctr, position) => ({
  keys: ["https://example.test/" + slug], impressions, clicks: 0, position, ctr,
});

test("rank only published pages, by impressions and with independent reasons", () => {
  const rows = [
    row("low", 150, 0.01, 22), row("both", 300, 0.01, 12), row("account", 1000, 0, 6),
    row("rank", 100, 0.05, 5), row("small", 99, 0, 6), row("other", 350, 0.02, 21),
  ];
  const allowed = rows.filter(({ keys }) => !keys[0].endsWith("/account")).map(({ keys }) => keys[0]);
  const result = reviewPages(rows, allowed);
  assert.deepEqual(result.map(({ url, reasons }) => [url.split("/").at(-1), reasons]), [
    ["both", ["low-ctr", "position-5-to-20"]], ["low", ["low-ctr"]], ["rank", ["position-5-to-20"]],
  ]);
});

test("include the upper rank bound and require numeric measurements", () => {
  const candidate = row("rank", 100, 0.015, 20);
  assert.equal(reviewPages([candidate], candidate.keys).length, 1);
  assert.deepEqual(reviewPages([{ ...candidate, ctr: "0.01" }], candidate.keys), []);
  assert.deepEqual(reviewPages([], candidate.keys), []);
});
