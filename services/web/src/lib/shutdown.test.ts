import { createServer, type Server } from "node:http";
import type { AddressInfo } from "node:net";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { closeServers, gracefulShutdown, listeningServers } from "@/lib/shutdown";

let out: ReturnType<typeof vi.spyOn>;
beforeEach(() => {
  out = vi.spyOn(process.stdout, "write").mockReturnValue(true);
});
afterEach(() => {
  out.mockRestore();
  vi.useRealTimers();
});

describe("gracefulShutdown", () => {
  it("closes the servers, then flushes the page views, then exits 0", async () => {
    const steps: string[] = [];
    const handler = gracefulShutdown({
      closeServers: async () => void steps.push("close"),
      flush: async () => void steps.push("flush"),
      exit: (code) => void steps.push(`exit ${code}`),
    });
    await handler();
    expect(steps).toEqual(["close", "flush", "exit 0"]);
  });

  it("gives up on a flush that outlives its deadline and still exits", async () => {
    vi.useFakeTimers();
    const exit = vi.fn();
    const handler = gracefulShutdown({ closeServers: async () => undefined, flush: () => new Promise(() => undefined), exit, flushMs: 3000 });
    const done = handler();
    await vi.advanceTimersByTimeAsync(2999);
    expect(exit).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(1);
    await done;
    expect(exit).toHaveBeenCalledWith(0);
    expect(out.mock.calls.map((c: unknown[]) => String(c[0])).join("")).toContain("shutdown step timed out");
  });

  it("gives up waiting for open requests after its deadline", async () => {
    vi.useFakeTimers();
    const flush = vi.fn(async () => undefined);
    const exit = vi.fn();
    const done = gracefulShutdown({ closeServers: () => new Promise(() => undefined), flush, exit, closeMs: 20_000 })();
    await vi.advanceTimersByTimeAsync(20_000);
    await done;
    expect(flush).toHaveBeenCalled();
    expect(exit).toHaveBeenCalledWith(0);
  });

  it("still exits when the flush fails, and runs once on a repeated signal", async () => {
    const exit = vi.fn();
    const flush = vi.fn(async () => {
      throw new Error("x");
    });
    const handler = gracefulShutdown({ closeServers: async () => undefined, flush, exit });
    await Promise.all([handler(), handler()]);
    expect(flush).toHaveBeenCalledTimes(1);
    expect(exit).toHaveBeenCalledTimes(1);
  });
});

describe("closeServers", () => {
  it("finds the listening server, lets an open request finish, then resolves", async () => {
    let release: (() => void) | undefined;
    const server: Server = createServer((_req, res) => {
      release = () => res.end("ok");
    });
    await new Promise<void>((r) => server.listen(0, "127.0.0.1", r));
    expect(listeningServers()).toContain(server);
    const port = (server.address() as AddressInfo).port;
    const pending = fetch(`http://127.0.0.1:${port}/`).then((r) => r.text());
    await vi.waitFor(() => expect(release).toBeDefined());
    await new Promise((r) => setTimeout(r, 50));
    let closed = false;
    const closing = closeServers([server]).then(() => (closed = true));
    await new Promise((r) => setTimeout(r, 50));
    expect(closed).toBe(false);
    release?.();
    expect(await pending).toBe("ok");
    await closing;
    expect(server.listening).toBe(false);
  });
});
