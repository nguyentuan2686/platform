import "server-only";
import { configureSite, type SiteConfig } from "@platform/web-core/site";

/**
 * The chiêm tinh site as the shared core (@platform/web-core) sees it. Server code that uses the core imports this
 * file first, so the core is configured before its first call.
 */
export const ASTRO_SITE: SiteConfig = {
  key: "astro",
  service: "web-astro",
  // identity-svc and reading-astro keep astrology data apart by X-Site.
  siteHeader: "astro",
  lang: "vi",
  upstreams: {
    identity: { env: "IDENTITY_SVC_URL", fallback: "http://127.0.0.1:8084", name: "identity-svc" },
    chart: { env: "ASTRO_CHART_SVC_URL", fallback: "http://127.0.0.1:8086", name: "astro-chart-svc" },
    reading: { env: "READING_ASTRO_URL", fallback: "http://127.0.0.1:8087", name: "reading-astro" },
    payment: { env: "PAYMENT_SVC_URL", fallback: "http://127.0.0.1:8085", name: "payment-svc" },
  },
  env: {
    origin: "WEB_ASTRO_ORIGIN",
    originFallback: "http://localhost:3002",
    // Secure cookies unless COOKIE_SECURE=0 (plain-http loopback only).
    cookieSecureDefault: true,
    googleLogin: "ASTRO_GOOGLE_LOGIN",
    facebookLogin: "ASTRO_FACEBOOK_LOGIN",
  },
  cookiePrefix: "astro",
  routes: {
    nextPrefix: "/vi",
    defaultNext: "/vi/tai-khoan",
    loginPath: "/vi/tai-khoan",
    accountPath: "/vi/tai-khoan",
    // No recovery-code page: the account workspace shows the code from the sign-up answer.
    recoveryCodePath: "/vi/tai-khoan",
    linkDonePath: "/vi/tai-khoan?lien-ket=",
    linkErrorPath: "/vi/tai-khoan?oauth=error",
    // Registered with identity-svc and the providers as the astro site's own callbacks.
    google: { callbackPath: "/api/auth/google/callback", errorPath: "/vi/tai-khoan?oauth=error" },
    facebook: { callbackPath: "/api/auth/facebook/callback", errorPath: "/vi/tai-khoan?oauth=error" },
  },
  guestMerge: { upstream: "reading", path: "/internal/qa/merge" },
  authMessages: {
    username: "Tên đăng nhập 3–30 ký tự: chữ thường không dấu, số, dấu chấm, gạch ngang, gạch dưới.",
    password: "Mật khẩu cần ít nhất 10 ký tự, không quá phổ biến và không chứa tên đăng nhập.",
    password2: "Hai lần nhập mật khẩu chưa giống nhau.",
    email: "Email chưa đúng.",
    currentPassword: "Mật khẩu hiện tại chưa đúng.",
    wrongLogin: "Tên đăng nhập hoặc mật khẩu chưa đúng.",
    wrongCode: "Tên đăng nhập hoặc mã khôi phục chưa đúng.",
    taken: "Tên đăng nhập này đã có người dùng. Bạn chọn tên khác nhé.",
    challenge: "Bước xác minh chống máy chưa qua. Bạn thử lại nhé.",
    unavailable: "Dịch vụ tạm thời gián đoạn. Bạn có thể thử lại.",
    throttled: (min) => (min ? `Thử quá nhiều lần. Bạn đợi khoảng ${min} phút rồi thử lại.` : "Thử quá nhiều lần. Bạn đợi một lát rồi thử lại."),
  },
};

configureSite(ASTRO_SITE);
