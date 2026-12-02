import { describe, expect, it } from "vitest";
import { formatNumberInput, numberForApi, numberHint } from "@/lib/numberInput";

describe("formatNumberInput", () => {
  it("groups a phone number 4-3-3 and keeps 10 digits", () => {
    expect(formatNumberInput("sim", "0912345678")).toBe("0912 345 678");
    expect(formatNumberInput("sim", "0912-345.67899")).toBe("0912 345 678");
    expect(formatNumberInput("sim", "09123")).toBe("0912 3");
    expect(formatNumberInput("sim", "abc")).toBe("");
  });

  it("groups an account number by 4, up to 19 digits", () => {
    expect(formatNumberInput("bank", "1903 6655 1234 01")).toBe("1903 6655 1234 01");
    expect(formatNumberInput("bank", "12345678901234567890123")).toBe("1234 5678 9012 3456 789");
  });

  it("upper-cases a plate and keeps only plate characters", () => {
    expect(formatNumberInput("plate", "30a-123.45")).toBe("30A-123.45");
    expect(formatNumberInput("plate", "51 g 678 90!")).toBe("51G67890");
  });
});

describe("numberForApi", () => {
  it("sends digits only for phone and account, the plate as typed", () => {
    expect(numberForApi("sim", "0912 345 678")).toBe("0912345678");
    expect(numberForApi("bank", "1903 6655")).toBe("19036655");
    expect(numberForApi("plate", "30A-123.45")).toBe("30A-123.45");
  });
});

describe("numberHint", () => {
  it("says what is still missing for a phone, and nothing once complete", () => {
    expect(numberHint("sim", "0912 345")).toBe("Còn thiếu 3 số (số di động có 10 số).");
    expect(numberHint("sim", "0912 345 678")).toBe("");
    expect(numberHint("bank", "1234")).toBe("Số tài khoản có từ 6 đến 19 chữ số.");
    expect(numberHint("bank", "1234 56")).toBe("");
    expect(numberHint("plate", "")).toBe("");
  });
});
