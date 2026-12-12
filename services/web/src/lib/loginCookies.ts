// The shared core module (packages/web-core/src/loginCookies.ts), configured for the tử vi site.
import { TUVI_SITE } from "@/lib/site";

export * from "@platform/web-core/loginCookies";

/** The page that shows a new recovery code once (the tv_rc cookie is scoped to it). */
export const RECOVERY_CODE_PATH = TUVI_SITE.routes.recoveryCodePath;
