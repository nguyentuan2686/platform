import { join } from "node:path";
import { describe, expect, it } from "vitest";
import { silentCatches, silentCatchOffenders } from "./catchPolicy";

describe("catch policy", () => {
  it("flags an empty catch, a log-less catch and a comment-only catch; accepts the handled forms", () => {
    const bad = [
      "try { f() } catch {}",
      "try { f() } catch (e) {}",
      "try { f() } catch { /* ignore */ }",
      "try { f() } catch (e) { x = 1 }",
      "try { f() } catch (e) { const g = () => { throw e } }", // a throw in a nested function does not count
    ];
    for (const src of bad) expect(silentCatches("x.ts", src), src).toHaveLength(1);
    const good = [
      "try { f() } catch (e) { throw e }",
      "try { f() } catch (e) { if (e instanceof X) return 1; throw e }",
      'try { f() } catch (e) { logRefusalOrThrow(e, "part"); return null }',
      'try { f() } catch (e) { degradeOrThrow(e, "part") }',
      'try { f() } catch { log("warn", "m", {}) }',
      "try { f() } catch { /* catch-ok: unparsable body is treated as empty */ }",
    ];
    for (const src of good) expect(silentCatches("x.ts", src), src).toEqual([]);
  });

  it("finds no silent catch in the core's own src", () => {
    expect(silentCatchOffenders(join(__dirname, ".."))).toEqual([]);
  });
});
