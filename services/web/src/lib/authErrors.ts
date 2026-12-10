// The shared core module (packages/web-core/src/authErrors.ts), configured for the tử vi site.
import { TUVI_SITE } from "@/lib/site";

export * from "@platform/web-core/authErrors";

/** The password forms' messages, in Lão Thiên Cơ's voice (SiteConfig.authMessages). */
export const MSG = TUVI_SITE.authMessages;
