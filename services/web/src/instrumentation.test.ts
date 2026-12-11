import { afterEach, describe, expect, it, vi } from "vitest";

const m = vi.hoisted(() => ({ installShutdown: vi.fn() }));
vi.mock("@/lib/shutdown", () => m);

import { register } from "@/instrumentation";

afterEach(() => {
  delete process.env.NEXT_MANUAL_SIG_HANDLE;
  delete process.env.NEXT_RUNTIME;
  m.installShutdown.mockClear();
});

describe("register", () => {
  it("installs the shutdown handler on the Node runtime when Next leaves the signals to the app", async () => {
    process.env.NEXT_RUNTIME = "nodejs";
    process.env.NEXT_MANUAL_SIG_HANDLE = "true";
    await register();
    expect(m.installShutdown).toHaveBeenCalledTimes(1);
  });

  it("leaves the signals to Next otherwise", async () => {
    process.env.NEXT_RUNTIME = "nodejs";
    await register();
    expect(m.installShutdown).not.toHaveBeenCalled();
  });
});
