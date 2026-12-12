// @vitest-environment jsdom
import { afterEach, describe, expect, it } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { SCAM_WARNING, ScamWarning } from "./ScamWarning";

afterEach(cleanup);

describe("ScamWarning", () => {
  it("shows the fixed copy, word for word, as a labelled note", () => {
    render(<ScamWarning />);
    const copy = "Cảnh báo: Không chuyển tiền cọc, phí ship trước hay bất kỳ khoản nào để nhận lại đồ/vật nuôi; không gửi mã OTP cho bất kỳ ai.";
    expect(SCAM_WARNING).toBe(copy);
    const note = screen.getByRole("note");
    expect(note.textContent).toBe(copy);
  });
});
