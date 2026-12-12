import { join } from "node:path";
import { describe, expect, it } from "vitest";
import { adClassOffenders, blockedClass, classesIn } from "./cssClassPolicy";

describe("CSS class names a content blocker would hide", () => {
  it("refuses ad, banner, sponsor and promo tokens", () => {
    for (const c of ["house-ad", "ad", "ad-slot", "ads_top", "top-banner", "sponsor", "promo-box", "advert", "inline_ad"]) {
      expect(blockedClass(c), c).toBe(true);
    }
  });

  it("allows words that merely contain those letters", () => {
    for (const c of ["header", "shadow", "loading", "badge", "add-on", "address", "heading", "padded", "upload", "inline-cta", "bannerless"]) {
      expect(blockedClass(c), c).toBe(false);
    }
  });

  it("reads classes from CSS selectors and className values, not from declarations", () => {
    expect(classesIn("a.css", ".a-b .c:hover, .d > .e { margin: 0.5px; background: url(x.png); }")).toEqual(["a-b", "c", "d", "e"]);
    expect(classesIn("a.tsx", '<p className="x y-z" /> <a className={`btn ${on ? "q" : ""}`} />')).toEqual(
      expect.arrayContaining(["x", "y-z", "btn", "q"]),
    );
  });

  it("no class in the core's own src uses one", () => {
    expect(adClassOffenders(join(__dirname, ".."))).toEqual([]);
  });
});
