import "server-only";
import "@/lib/site";
import { coreConfig, env, positiveInt, upstreamUrl, type CoreConfig } from "@platform/web-core/config";

/** Server configuration, read from the environment at call time (12-factor). Never sent to the browser. */
export type Config = CoreConfig &
  Readonly<{
    chartUrl: string;
    readingUrl: string;
    identityUrl: string;
    paymentUrl: string;
    qaStreamTimeoutMs: number;
    knowledgeDir: string;
  }>;

/** The core's settings (tokens, origin, cookies, logins, payment simulator) plus the tử vi web's own. */
export function cfg(): Config {
  return Object.freeze({
    ...coreConfig(),
    chartUrl: upstreamUrl("chart"),
    readingUrl: upstreamUrl("reading"),
    identityUrl: upstreamUrl("identity"),
    paymentUrl: upstreamUrl("payment"),
    qaStreamTimeoutMs: positiveInt(env("QA_STREAM_TIMEOUT_MS"), 95000),
    knowledgeDir: env("KNOWLEDGE_DIR", "../../knowledge/tuvi"),
  });
}
