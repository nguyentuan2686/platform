import { readdir, readFile } from "node:fs/promises";
import { join } from "node:path";

const directory = ".next/static";
const chunks = (await readdir(directory, { recursive: true })).filter((path) => path.endsWith(".js"));
if (chunks.length === 0) throw new Error("No built client chunks");
const forbidden = [/X-Internal-Token/i, /(?:READING_ASTRO|ASTRO_CHART_SVC|IDENTITY_SVC|PAYMENT_SVC)_URL/,
  /INTERNAL_API_TOKEN/, /local-test-internal-token/];
const privateValues = ["INTERNAL_API_TOKEN", "READING_ASTRO_URL", "ASTRO_CHART_SVC_URL", "IDENTITY_SVC_URL", "PAYMENT_SVC_URL"]
  .map((name) => process.env[name]).filter((value) => value && value.length >= 8);
for (const path of chunks) {
  const source = await readFile(join(directory, path), "utf8");
  if (forbidden.some((prefix) => prefix.test(source)) || privateValues.some((value) => source.includes(value))) {
    throw new Error("Private configuration in client chunk " + path);
  }
}
console.log("OK client bundle");
