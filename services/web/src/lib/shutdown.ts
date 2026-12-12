import "server-only";
import type { Server } from "node:net";
import { log } from "@/lib/log";
import { flushPageViews } from "@/lib/pageViewSink";

// Graceful shutdown of the standalone server when NEXT_MANUAL_SIG_HANDLE is set (the web image sets it). Next then
// installs no SIGTERM/SIGINT handler of its own, so this one does what Next did (stop accepting, let open requests
// finish) and, in addition, flushes the counted page views before the process exits.

export type ShutdownDeps = {
  closeServers: () => Promise<void>;
  flush: () => Promise<void>;
  exit: (code: number) => void;
  /** Open requests get this long to finish (k8s sends SIGKILL after 30 s). */
  closeMs?: number;
  /** The last page-view flush gets this long. */
  flushMs?: number;
};

/** `p`, or nothing after `ms`; a failure is logged, never thrown. */
function within(p: Promise<void>, ms: number, what: string): Promise<void> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  const deadline = new Promise<void>((resolve) => {
    timer = setTimeout(() => {
      log("warn", "shutdown step timed out", { step: what });
      resolve();
    }, ms);
  });
  const done = p.then(
    () => undefined,
    (e: unknown) => log("error", "shutdown step failed", { step: what, error: e instanceof Error ? e.name : "unknown" }),
  );
  return Promise.race([done, deadline]).finally(() => clearTimeout(timer));
}

/** The signal handler: close the servers, flush, exit 0. A second signal while it runs does nothing. */
export function gracefulShutdown(deps: ShutdownDeps): () => Promise<void> {
  let started = false;
  return async () => {
    if (started) return;
    started = true;
    await within(deps.closeServers(), deps.closeMs ?? 20_000, "close");
    await within(deps.flush(), deps.flushMs ?? 3_000, "page-view flush");
    deps.exit(0);
  };
}

/** Stops the servers accepting connections and resolves when their open requests are done. */
export function closeServers(servers: readonly Server[]): Promise<void> {
  return Promise.all(
    servers.map(
      (s) =>
        new Promise<void>((resolve) => {
          s.close(() => resolve());
          (s as Server & { closeIdleConnections?: () => void }).closeIdleConnections?.();
        }),
    ),
  ).then(() => undefined);
}

/** The listening servers of this process (Next creates the HTTP server and does not hand it out). */
export function listeningServers(): Server[] {
  const handles = (process as unknown as { _getActiveHandles?: () => unknown[] })._getActiveHandles?.() ?? [];
  return handles.filter(
    (h): h is Server => typeof h === "object" && h !== null && typeof (h as Server).close === "function" && (h as Server).listening === true,
  );
}

/** Installs the SIGTERM/SIGINT handler (instrumentation.ts, only when NEXT_MANUAL_SIG_HANDLE is set). */
export function installShutdown(): void {
  const handler = gracefulShutdown({
    closeServers: () => closeServers(listeningServers()),
    flush: flushPageViews,
    exit: (code) => process.exit(code),
  });
  process.on("SIGTERM", () => void handler());
  process.on("SIGINT", () => void handler());
}
