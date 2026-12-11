import { readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";

/**
 * Hard check: no font stack in src falls back to Georgia. Georgia has no Vietnamese precomposed letters, so
 * "Bản đồ sao" rendered as "Bản đô` sao" whenever a web font (font-display: optional) missed the first paint
 * (local preview, 2026-12-11). Fallbacks use "Times New Roman", which covers Vietnamese.
 */
function cssFiles(dir: string): string[] {
  return readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    if (statSync(path).isDirectory()) return cssFiles(path);
    return path.endsWith(".css") ? [path] : [];
  });
}

describe("font fallbacks", () => {
  it("no stylesheet falls back to Georgia", () => {
    const offenders = cssFiles(__dirname).filter((file) => /georgia/i.test(readFileSync(file, "utf8")));
    expect(offenders).toEqual([]);
  });
});
