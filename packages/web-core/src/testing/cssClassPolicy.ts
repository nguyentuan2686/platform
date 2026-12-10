import { readdirSync, readFileSync } from "node:fs";
import { join, relative } from "node:path";

/**
 * Hard check: no CSS class in src/** reads like an ad to a content blocker. EasyList's cosmetic
 * filters hide elements by class (`.house-ad`, `.ad-banner`, `.sponsor`...), so the "Lập lá số miễn
 * phí" button on /vi/tu-vi-2027 was invisible to the owner's uBlock (2026-12-09). A class is refused
 * when one of its hyphen- or underscore-separated tokens is a blocked word.
 */
const BLOCKED = new Set([
  "ad",
  "ads",
  "adv",
  "advert",
  "adverts",
  "advertisement",
  "advertising",
  "banner",
  "banners",
  "sponsor",
  "sponsors",
  "sponsored",
  "promo",
  "promos",
  "promoted",
  "promotion",
]);

/** True when `name` (one class) has a blocked token, e.g. `house-ad`, `ad_slot`, `top-banner`. */
export function blockedClass(name: string): boolean {
  return name
    .toLowerCase()
    .split(/[-_]+/)
    .some((token) => BLOCKED.has(token));
}



function files(dir: string): string[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((d) => {
    const p = join(dir, d.name);
    if (d.isDirectory()) return files(p);
    return /\.(tsx?|css)$/.test(d.name) && !/\.test\.tsx?$/.test(d.name) && !d.name.endsWith(".d.ts") ? [p] : [];
  });
}

/** Every class a file uses: CSS selectors (`.name`) and the words of `className` string values. */
export function classesIn(path: string, text: string): string[] {
  if (path.endsWith(".css")) {
    const noComments = text.replace(/\/\*[\s\S]*?\*\//g, "");
    // selectors only: drop declaration blocks, so `0.5px` or `url(a.png)` never read as classes
    const selectors = noComments.replace(/\{[^{}]*\}/g, " ");
    return [...selectors.matchAll(/\.(-?[A-Za-z_][\w-]*)/g)].map((m) => m[1]);
  }
  const out: string[] = [];
  for (const m of text.matchAll(/className\s*=\s*/g)) {
    // the attribute value: a quoted string, or a {...} expression (braces balanced) whose string
    // and template literals hold the classes (`btn ${on ? "q" : ""}`, cx("a", c && "b"))
    let i = m.index + m[0].length;
    let value = "";
    if (text[i] === "{") {
      let depth = 0;
      const from = i;
      for (; i < text.length; i++) {
        if (text[i] === "{") depth++;
        else if (text[i] === "}" && --depth === 0) break;
      }
      value = text.slice(from + 1, i);
    } else if (text[i] === '"' || text[i] === "'") {
      value = text.slice(i, text.indexOf(text[i], i + 1) + 1);
    }
    for (const s of value.matchAll(/"([^"]*)"|'([^']*)'/g)) out.push(...(s[1] ?? s[2]).split(/\s+/));
    for (const s of value.matchAll(/`([^`]*)`/g)) out.push(...s[1].replace(/\$\{[^}]*\}/g, " ").split(/\s+/));
  }
  return out.filter((c) => /^[A-Za-z_-][\w-]*$/.test(c));
}

/** `path: class` of every blocked class in the .ts/.tsx/.css files under `dir` (tests excluded); paths relative to `dir`. */
export function adClassOffenders(dir: string): string[] {
  return files(dir).flatMap((f) =>
    classesIn(f, readFileSync(f, "utf8"))
      .filter(blockedClass)
      .map((c) => `${relative(dir, f)}: ${c}`),
  );
}

