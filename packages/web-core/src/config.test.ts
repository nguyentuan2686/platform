import { afterEach, describe, expect, it } from "vitest";
import { coreConfig, upstreamUrl } from "./config";
import { configureSite, resetSiteForTests, site } from "./site";
import { TEST_SITE } from "./test/site";

const KEYS = [
  "CHART_SVC_URL",
  "READING_URL",
  "IDENTITY_SVC_URL",
  "PAYMENT_SVC_URL",
  "INTERNAL_API_TOKEN",
  "ADMIN_API_TOKEN",
  "ADMIN_ACCOUNT_IDS",
  "WEB_ORIGIN",
  "COOKIE_SECURE",
  "GOOGLE_LOGIN",
  "FACEBOOK_LOGIN",
  "EMAIL_RESET",
  "TURNSTILE_SITE_KEY",
  "DEV_PAYMENT_SIMULATOR",
  "DEPLOY_ENV",
  "SEPAY_WEBHOOK_AUTH",
  "SEPAY_WEBHOOK_SECRET",
];

afterEach(() => {
  for (const k of KEYS) delete process.env[k];
  resetSiteForTests();
  configureSite(TEST_SITE);
});

describe("coreConfig", () => {
  it("has the documented defaults", () => {
    const c = coreConfig();
    expect(upstreamUrl("chart")).toBe("http://localhost:8082");
    expect(upstreamUrl("reading")).toBe("http://localhost:8083");
    expect(upstreamUrl("identity")).toBe("http://localhost:8084");
    expect(upstreamUrl("payment")).toBe("http://localhost:8085");
    expect(c.internalToken).toBe("");
    expect(c.adminToken).toBe("");
    expect(c.adminIds.size).toBe(0);
    expect(c.webOrigin).toBe("http://localhost:3001");
    expect(c.cookieSecure).toBe(false);
    expect(c.googleLogin).toBe(false);
    expect(c.facebookLogin).toBe(false);
    expect(c.emailReset).toBe(false);
    expect(c.turnstileSiteKey).toBe("");
    expect(c.simulatorEnabled).toBe(false);
    expect(c.deployEnv).toBe("local");
    expect(c.sepayWebhookAuth).toBe("apikey");
    expect(c.sepayWebhookSecret).toBe("");
    expect(Object.isFrozen(c)).toBe(true);
  });

  it("reads the environment at call time", () => {
    process.env.IDENTITY_SVC_URL = "http://identity:1";
    process.env.INTERNAL_API_TOKEN = "local-test-x";
    process.env.ADMIN_ACCOUNT_IDS = " a-1 , b-2,,";
    process.env.COOKIE_SECURE = "1";
    process.env.GOOGLE_LOGIN = "1";
    process.env.FACEBOOK_LOGIN = "1";
    process.env.EMAIL_RESET = "1";
    process.env.TURNSTILE_SITE_KEY = "1x00000000000000000000AA";
    process.env.WEB_ORIGIN = "https://tuvi.example/";
    const c = coreConfig();
    expect(upstreamUrl("identity")).toBe("http://identity:1");
    expect(c.internalToken).toBe("local-test-x");
    expect([...c.adminIds]).toEqual(["a-1", "b-2"]);
    expect(c.cookieSecure).toBe(true);
    expect(c.googleLogin).toBe(true);
    expect(c.facebookLogin).toBe(true);
    expect(c.emailReset).toBe(true);
    expect(c.turnstileSiteKey).toBe("1x00000000000000000000AA");
    expect(c.webOrigin).toBe("https://tuvi.example");
  });

  it("enables the payment simulator only outside prod", () => {
    process.env.DEV_PAYMENT_SIMULATOR = "1";
    expect(coreConfig().simulatorEnabled).toBe(true);
    process.env.DEPLOY_ENV = "prod";
    expect(coreConfig().simulatorEnabled).toBe(false);
    process.env.DEPLOY_ENV = "local";
    process.env.DEV_PAYMENT_SIMULATOR = "0";
    expect(coreConfig().simulatorEnabled).toBe(false);
  });

  it("refuses an upstream the site did not declare", () => {
    expect(() => upstreamUrl("nope")).toThrow(/unknown upstream/);
  });

  it("takes the site's env names and its secure-cookie default (only 0 or 1 override it)", () => {
    resetSiteForTests();
    configureSite({
      ...TEST_SITE,
      key: "astro",
      env: { origin: "X_ORIGIN", originFallback: "http://localhost:3002", cookieSecureDefault: true, googleLogin: "X_GOOGLE", facebookLogin: "X_FB" },
    });
    expect(coreConfig().webOrigin).toBe("http://localhost:3002");
    expect(coreConfig().cookieSecure).toBe(true);
    process.env.COOKIE_SECURE = "yes";
    expect(coreConfig().cookieSecure).toBe(true);
    process.env.COOKIE_SECURE = "0";
    expect(coreConfig().cookieSecure).toBe(false);
    process.env.GOOGLE_LOGIN = "1";
    expect(coreConfig().googleLogin).toBe(false);
    process.env.X_GOOGLE = "1";
    expect(coreConfig().googleLogin).toBe(true);
    delete process.env.X_GOOGLE;
  });
});

describe("site registry", () => {
  it("throws a wiring error before configureSite and refuses a second, different site", () => {
    resetSiteForTests();
    expect(() => site()).toThrow(/configureSite\(\) was not called/);
    configureSite(TEST_SITE);
    expect(() => configureSite({ ...TEST_SITE, key: "other" })).toThrow(/already configured/);
    expect(() => configureSite({ ...TEST_SITE })).not.toThrow();
  });
});
