import { makeSafeNext } from "@platform/web-core/safeNext";

/** Where to land after login when nothing (or nothing safe) was asked for. */
export const DEFAULT_NEXT = "/vi/la-so";

/** An on-site post-login path: `raw` when it is a plain /vi path, else /vi/la-so (no open redirect). Client-safe. */
export const safeNext = makeSafeNext("/vi", DEFAULT_NEXT);
