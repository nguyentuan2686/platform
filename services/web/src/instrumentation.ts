/**
 * Next calls register() once at server start. With NEXT_MANUAL_SIG_HANDLE set (the web image sets it), Next leaves
 * SIGTERM/SIGINT to the app: lib/shutdown.ts closes the server, flushes the counted page views, then exits.
 */
export async function register(): Promise<void> {
  if (process.env.NEXT_RUNTIME === "nodejs" && process.env.NEXT_MANUAL_SIG_HANDLE) {
    const { installShutdown } = await import("@/lib/shutdown");
    installShutdown();
  }
}
