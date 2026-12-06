import { createReadStream, mkdirSync, writeFileSync } from "node:fs";
import { createInterface } from "node:readline";
import { gzipSync } from "node:zlib";

const [citiesFile, alternateFile, regionsFile] = process.argv.slice(2);
if (!citiesFile || !alternateFile || !regionsFile) throw new Error("Usage: node scripts/prepare-places.mjs cities15000.txt alternateNamesV2.txt admin1CodesASCII.txt");
const lines = (path) => createInterface({ input: createReadStream(path), crlfDelay: Infinity });
const cities = new Map(), regions = new Map();
for await (const line of lines(regionsFile)) {
  const [key, name] = line.split("\t");
  regions.set(key, name);
}
for await (const line of lines(citiesFile)) {
  const [id, name, ascii, alias, lat, lon, , , country, , region, , , , population, , , zone] = line.split("\t");
  if (!id || !country || !zone) continue;
  cities.set(id, [id, name, ascii, alias, Number(lat), Number(lon), country, regions.get(country + "." + region) ?? "", Number(population), zone, {}]);
}
for await (const line of lines(alternateFile)) {
  const [, id, locale, name, preferred, , colloquial, historic] = line.split("\t");
  const language = locale === "zh-Hant" || locale === "zh-TW" ? "zh-Hant" : locale;
  if (!["en","vi","zh-Hant"].includes(language) || colloquial === "1" || historic === "1") continue;
  const city = cities.get(id);
  if (city && (!city[10][language] || preferred === "1")) city[10][language] = name;
}
mkdirSync(new URL("../data", import.meta.url), { recursive: true });
writeFileSync(new URL("../data/cities.json.gz", import.meta.url), gzipSync(JSON.stringify([...cities.values()])));
console.log("GeoNames cities:", cities.size);
