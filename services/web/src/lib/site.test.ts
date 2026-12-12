import { describe, expect, it } from "vitest";
import { TUVI_SITE } from "@/lib/site";
import { site } from "@platform/web-core/site";

// These values are live contracts on prod: cookie names in browsers, env var names in the k8s manifests, redirect
// URIs registered with Google/Meta and identity-svc. The core's own tests use a fixture, so pin the real ones here.
describe("tử vi site config", () => {
  it("is the configured site once imported", () => {
    expect(site()).toBe(TUVI_SITE);
  });

  it("keeps the prod cookie prefix, site key and env var names", () => {
    expect(TUVI_SITE).toMatchObject({
      key: "tuvi",
      service: "web",
      lang: "vi",
      cookiePrefix: "tv",
      env: { origin: "WEB_ORIGIN", googleLogin: "GOOGLE_LOGIN", facebookLogin: "FACEBOOK_LOGIN" },
    });
    expect(TUVI_SITE).not.toHaveProperty("siteHeader");
    expect(Object.fromEntries(Object.entries(TUVI_SITE.upstreams).map(([k, v]) => [k, v.env]))).toEqual({
      chart: "CHART_SVC_URL",
      reading: "READING_URL",
      identity: "IDENTITY_SVC_URL",
      payment: "PAYMENT_SVC_URL",
    });
  });

  it("keeps the registered OAuth callback paths", () => {
    expect(TUVI_SITE.routes.google.callbackPath).toBe("/vi/dang-nhap/google");
    expect(TUVI_SITE.routes.facebook.callbackPath).toBe("/vi/dang-nhap/facebook");
    expect(TUVI_SITE.routes.loginPath).toBe("/vi/dang-nhap");
  });
});
