import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { useState } from "react";
import { afterEach, describe, expect, it } from "vitest";
import { SegmentedInput } from "./ui/SegmentedInput";

afterEach(cleanup);

const DATE = [
  { label: "Ngày", placeholder: "dd", len: 2 },
  { label: "Tháng", placeholder: "mm", len: 2 },
  { label: "Năm", placeholder: "yyyy", len: 4 },
];

function DateField({ initial = "", disabled }: { initial?: string; disabled?: boolean }) {
  const [value, setValue] = useState(initial);
  return (
    <form data-testid="form">
      <SegmentedInput name="date" idPrefix="d" sep="/" segments={DATE} value={value} onChange={setValue} disabled={disabled} />
    </form>
  );
}

describe("SegmentedInput", () => {
  it("spreads typed digits over the segments and posts the joined value", () => {
    render(<DateField />);
    fireEvent.change(screen.getByLabelText("Ngày"), { target: { value: "15081994" } });
    expect((screen.getByLabelText("Ngày") as HTMLInputElement).value).toBe("15");
    expect((screen.getByLabelText("Tháng") as HTMLInputElement).value).toBe("08");
    expect((screen.getByLabelText("Năm") as HTMLInputElement).value).toBe("1994");
    expect(new FormData(screen.getByTestId("form") as HTMLFormElement).get("date")).toBe("15/08/1994");
  });

  it("disables every segment and does not post a disabled value", () => {
    render(<DateField initial="15/08/1994" disabled />);
    for (const label of ["Ngày", "Tháng", "Năm"]) expect((screen.getByLabelText(label) as HTMLInputElement).disabled).toBe(true);
    expect(new FormData(screen.getByTestId("form") as HTMLFormElement).get("date")).toBeNull();
  });

  it("stays enabled without the prop", () => {
    render(<DateField initial="15/08/1994" />);
    expect((screen.getByLabelText("Năm") as HTMLInputElement).disabled).toBe(false);
  });
});
