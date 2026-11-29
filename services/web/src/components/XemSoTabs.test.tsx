import { afterEach, describe, expect, it } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { XemSoTabs } from "@/components/XemSoTabs";

afterEach(cleanup);

describe("XemSoTabs", () => {
  it("links the three kinds to their own pages and marks the current one", () => {
    render(<XemSoTabs current="so-tai-khoan" />);
    const tabs = screen.getAllByRole("link");
    expect(tabs.map((t) => [t.textContent, t.getAttribute("href")])).toEqual([
      ["SIM", "/vi/xem-so/sim"],
      ["Số tài khoản", "/vi/xem-so/so-tai-khoan"],
      ["Biển số xe", "/vi/xem-so/bien-so-xe"],
    ]);
    expect(tabs.map((t) => t.getAttribute("aria-current"))).toEqual([null, "page", null]);
  });
});
