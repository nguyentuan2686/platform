import { cleanup, render } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const nav = vi.hoisted(() => ({ pathname: "/vi" }));
vi.mock("next/navigation", () => ({ usePathname: () => nav.pathname }));

import { PageViewBeacon } from "@/components/PageViewBeacon";

let beacon: ReturnType<typeof vi.fn>;
const sent = () => beacon.mock.calls.map((c: unknown[]) => [c[0], JSON.parse(String(c[1]))]);

function at(path: string) {
  nav.pathname = path;
  window.history.replaceState(null, "", `${path}?secret=1`);
}

beforeEach(() => {
  beacon = vi.fn(() => true);
  Object.defineProperty(navigator, "sendBeacon", { value: beacon, configurable: true });
  Object.defineProperty(navigator, "webdriver", { value: false, configurable: true });
  Object.defineProperty(document, "referrer", { value: "https://www.google.com/", configurable: true });
  at("/vi");
});
afterEach(() => {
  cleanup();
  Object.defineProperty(document, "visibilityState", { value: "visible", configurable: true });
});

describe("PageViewBeacon", () => {
  it("sends the path without its query and the referrer on first load", () => {
    render(<PageViewBeacon />);
    expect(sent()).toEqual([["/api/pv", { path: "/vi", ref: "https://www.google.com/" }]]);
  });

  it("sends again on a client-side navigation, with the previous page as referrer", () => {
    const { rerender } = render(<PageViewBeacon />);
    at("/vi/la-so");
    rerender(<PageViewBeacon />);
    expect(sent()[1]).toEqual(["/api/pv", { path: "/vi/la-so", ref: `${window.location.origin}/vi` }]);
  });

  it.each(["/vi/quan-tri", "/vi/quan-tri/nguoi-dung", "/api/x"])("skips %s", (path) => {
    at(path);
    render(<PageViewBeacon />);
    expect(beacon).not.toHaveBeenCalled();
  });

  it("skips automated browsers and prerendered pages", () => {
    Object.defineProperty(navigator, "webdriver", { value: true, configurable: true });
    render(<PageViewBeacon />);
    cleanup();
    Object.defineProperty(navigator, "webdriver", { value: false, configurable: true });
    Object.defineProperty(document, "visibilityState", { value: "prerender", configurable: true });
    render(<PageViewBeacon />);
    expect(beacon).not.toHaveBeenCalled();
  });

  it("falls back to a keepalive fetch without sendBeacon", () => {
    Object.defineProperty(navigator, "sendBeacon", { value: undefined, configurable: true });
    const f = vi.fn(async () => new Response(null, { status: 204 }));
    vi.stubGlobal("fetch", f);
    render(<PageViewBeacon />);
    expect(f).toHaveBeenCalledWith("/api/pv", expect.objectContaining({ method: "POST", keepalive: true }));
    vi.unstubAllGlobals();
  });
});
