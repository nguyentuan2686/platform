import "server-only";
import { site } from "./site";

export type Level = "info" | "warn" | "error";

/**
 * One JSON object per line on stdout (platform logging contract); `service` is the site's. No trace context yet: ids
 * are empty. Never pass bodies, tokens, emails, birth or bank data in `fields`.
 */
export function log(level: Level, message: string, fields: Record<string, string> = {}): void {
  const entry = {
    ...fields,
    timestamp: new Date().toISOString(),
    level,
    service: site().service,
    trace_id: "",
    span_id: "",
    message,
  };
  process.stdout.write(`${JSON.stringify(entry)}\n`);
}
