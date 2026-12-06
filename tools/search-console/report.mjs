import { readFile } from "node:fs/promises";
import { reviewPages } from "./review-pages.mjs";

const [dataPath, publicPagesPath] = process.argv.slice(2);
if (!dataPath || !publicPagesPath) {
  console.error("Usage: node tools/search-console/report.mjs <search-analytics.json> <public-pages.json>");
  process.exitCode = 1;
} else {
  const read = async (path) => JSON.parse((await readFile(path, "utf8")).replace(/^\uFEFF/, ""));
  const [response, publicPages] = await Promise.all([read(dataPath), read(publicPagesPath)]);
  if (!Array.isArray(publicPages) || publicPages.some((url) => typeof url !== "string") ||
      response.rows !== undefined && !Array.isArray(response.rows)) {
    throw Error("Expected page-dimension Search Analytics rows and a list of public URLs.");
  }
  console.log(JSON.stringify(reviewPages(response.rows ?? [], publicPages), null, 2));
}
