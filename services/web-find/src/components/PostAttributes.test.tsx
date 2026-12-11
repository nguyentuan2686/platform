// @vitest-environment jsdom
import { afterEach, describe, expect, it } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { PostAttributes } from "./PostAttributes";

afterEach(cleanup);

describe("PostAttributes", () => {
  it("renders each attribute as a term with its Vietnamese label and value", () => {
    render(<PostAttributes rows={[{ label: "Loại đồ", value: "Ví / bóp" }, { label: "Màu", value: "Đen" }]} />);
    const terms = screen.getAllByRole("term").map((t) => t.textContent);
    const values = screen.getAllByRole("definition").map((d) => d.textContent);
    expect(terms).toEqual(["Loại đồ", "Màu"]);
    expect(values).toEqual(["Ví / bóp", "Đen"]);
  });

  it("renders nothing for no attributes", () => {
    const { container } = render(<PostAttributes rows={[]} />);
    expect(container.innerHTML).toBe("");
  });
});
