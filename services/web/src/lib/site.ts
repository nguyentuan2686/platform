import "server-only";
import { configureSite, type SiteConfig } from "@platform/web-core/site";
import { DEFAULT_NEXT } from "@/lib/safeNext";

/**
 * The tử vi site as the shared core (@platform/web-core) sees it. Every module that uses the core server-side imports
 * this file first (the src/lib/* bindings do), so the core is configured before its first call.
 */
export const TUVI_SITE: SiteConfig = {
  key: "tuvi",
  service: "web",
  // No X-Site: identity-svc and reading-tuvi default to tử vi.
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
    defaultNext: DEFAULT_NEXT,
    loginPath: "/vi/dang-nhap",
    accountPath: "/vi/tai-khoan",
    recoveryCodePath: "/vi/dang-nhap/ma-khoi-phuc",
    linkDonePath: "/vi/tai-khoan?lien-ket=",
    linkErrorPath: "/vi/tai-khoan?loi=lien-ket",
    // Registered with identity-svc (OIDC_REDIRECT_URIS) and in the Meta app (Valid OAuth Redirect URI).
    google: { callbackPath: "/vi/dang-nhap/google", errorPath: "/vi/dang-nhap?loi=google" },
    facebook: { callbackPath: "/vi/dang-nhap/facebook", errorPath: "/vi/dang-nhap?loi=facebook" },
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
    taken: "Tên đăng nhập này đã có người dùng, con chọn tên khác nhé.",
    challenge: "Bước xác minh chống máy chưa qua, con thử lại nhé.",
    unavailable: "Lão Thiên Cơ cần một lát. Con thử lại sau ít phút nhé.",
    throttled: (min) =>
      min ? `Thử quá nhiều lần. Con đợi khoảng ${min} phút rồi thử lại nhé.` : "Thử quá nhiều lần. Con đợi một lát rồi thử lại nhé.",
  },
};

configureSite(TUVI_SITE);
