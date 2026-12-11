import { describe, expect, it } from "vitest";
import { contentSecurityPolicy, securityHeaders } from "./securityHeaders";

const directives = (csp: string) =>
  Object.fromEntries(
    csp.split(";").map((d) => {
      const [name, ...values] = d.trim().split(/\s+/);
      return [name, values];
    }),
  );

const header = (key: string, dev = false) => securityHeaders({ dev }).find((h) => h.key === key)?.value;

describe("contentSecurityPolicy", () => {
  it("allows only the app itself by default and never plugins, framing or a foreign <base>", () => {
    const d = directives(contentSecurityPolicy({ dev: false }));
    expect(d["default-src"]).toEqual(["'self'"]);
    expect(d["object-src"]).toEqual(["'none'"]);
    expect(d["frame-ancestors"]).toEqual(["'none'"]);
    expect(d["base-uri"]).toEqual(["'self'"]);
    expect(d["connect-src"]).toEqual(["'self'", "https://cloudflareinsights.com"]);
  });

  it("lets the Cloudflare Web Analytics beacon the edge injects load and report", () => {
    const d = directives(contentSecurityPolicy({ dev: false }));
    expect(d["script-src"]).toContain("https://static.cloudflareinsights.com");
    expect(d["connect-src"]).toContain("https://cloudflareinsights.com");
  });

  it("lets the Turnstile widget load its script and frame", () => {
    const d = directives(contentSecurityPolicy({ dev: false }));
    expect(d["script-src"]).toContain("https://challenges.cloudflare.com");
    expect(d["frame-src"]).toEqual(["https://challenges.cloudflare.com"]);
  });

  it("shows the payment QR images from the two allowlisted QR hosts", () => {
    const d = directives(contentSecurityPolicy({ dev: false }));
    expect(d["img-src"]).toEqual(expect.arrayContaining(["'self'", "data:", "blob:", "https://qr.sepay.vn", "https://img.vietqr.io"]));
  });

  it("keeps eval out of production and allows it only for the dev server's hot reload", () => {
    expect(directives(contentSecurityPolicy({ dev: false }))["script-src"]).not.toContain("'unsafe-eval'");
    expect(directives(contentSecurityPolicy({ dev: true }))["script-src"]).toContain("'unsafe-eval'");
  });

  it("does not restrict form-action: the Google/Facebook login posts to the app and is then redirected off-site", () => {
    expect(directives(contentSecurityPolicy({ dev: false }))["form-action"]).toBeUndefined();
  });
});

describe("securityHeaders", () => {
  it("sends HSTS for one year, without includeSubDomains or preload", () => {
    expect(header("Strict-Transport-Security")).toBe("max-age=31536000");
  });

  it("forbids framing, MIME sniffing and full-URL referrers", () => {
    expect(header("X-Frame-Options")).toBe("DENY");
    expect(header("X-Content-Type-Options")).toBe("nosniff");
    expect(header("Referrer-Policy")).toBe("strict-origin-when-cross-origin");
  });

  it("turns off device APIs the sites never use", () => {
    expect(header("Permissions-Policy")).toBe("camera=(), microphone=(), geolocation=(), payment=(), usb=()");
  });

  it("carries the CSP for the given mode", () => {
    expect(header("Content-Security-Policy")).toBe(contentSecurityPolicy({ dev: false }));
    expect(header("Content-Security-Policy", true)).toBe(contentSecurityPolicy({ dev: true }));
  });
});
