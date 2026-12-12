import type { SiteConfig } from "../site";

/** The site the core's own tests run against: shaped like the tử vi web (services/web/src/lib/site.ts). */
export const TEST_SITE: SiteConfig = {
  key: "tuvi",
  service: "web",
  lang: "vi",
  upstreams: {
    chart: { env: "CHART_SVC_URL", fallback: "http://localhost:8082", name: "chart-svc" },
    reading: { env: "READING_URL", fallback: "http://localhost:8083", name: "reading-tuvi" },
    identity: { env: "IDENTITY_SVC_URL", fallback: "http://localhost:8084", name: "identity-svc" },
    payment: { env: "PAYMENT_SVC_URL", fallback: "http://localhost:8085", name: "payment-svc" },
  },
  env: {
    origin: "WEB_ORIGIN",
    originFallback: "http://localhost:3001",
    cookieSecureDefault: false,
    googleLogin: "GOOGLE_LOGIN",
    facebookLogin: "FACEBOOK_LOGIN",
  },
  cookiePrefix: "tv",
  routes: {
    nextPrefix: "/vi",
    defaultNext: "/vi/la-so",
    loginPath: "/vi/dang-nhap",
    accountPath: "/vi/tai-khoan",
    recoveryCodePath: "/vi/dang-nhap/ma-khoi-phuc",
    linkDonePath: "/vi/tai-khoan?lien-ket=",
    linkErrorPath: "/vi/tai-khoan?loi=lien-ket",
    google: { callbackPath: "/vi/dang-nhap/google", errorPath: "/vi/dang-nhap?loi=google" },
    facebook: { callbackPath: "/vi/dang-nhap/facebook", errorPath: "/vi/dang-nhap?loi=facebook" },
  },
  guestMerge: { upstream: "reading", path: "/internal/qa/merge" },
  authMessages: {
    username: "username rule",
    password: "password rule",
    password2: "passwords differ",
    email: "bad email",
    currentPassword: "wrong current password",
    wrongLogin: "wrong login",
    wrongCode: "wrong code",
    taken: "username taken",
    challenge: "challenge failed",
    unavailable: "try later",
    throttled: (min) => (min ? `wait ${min} min` : "wait a moment"),
  },
};
