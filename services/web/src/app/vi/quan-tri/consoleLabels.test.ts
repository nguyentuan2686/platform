import { describe, expect, it } from "vitest";
import {
  deviceLabel,
  grafanaUrl,
  methodLabel,
  orderState,
  orderStatusLabel,
  pathLabel,
  productLabel,
  qaKindLabel,
  qaState,
  sourceLabel,
  unansweredTotal,
  who,
} from "./consoleLabels";

describe("console labels", () => {
  it("names order statuses and colours them", () => {
    expect(orderStatusLabel("PAID")).toBe("Đã thanh toán");
    expect(orderStatusLabel("EXPIRED")).toBe("Quá hạn");
    expect(orderStatusLabel("WEIRD")).toBe("WEIRD");
    expect(orderState("PAID")).toBe("ok");
    expect(orderState("PENDING")).toBe("wait");
    expect(orderState("REFUND_REQUESTED")).toBe("bad");
    expect(orderState("EXPIRED")).toBeUndefined();
  });

  it("names products, falling back to the code", () => {
    expect(productLabel("CREDIT_5")).toBe("5 lượt");
    expect(productLabel("PASS_YEAR")).toBe("Thẻ năm");
    expect(productLabel("GIFT_X")).toBe("GIFT_X");
  });

  it("names login methods, traffic sources, pages and devices", () => {
    expect(methodLabel("google")).toBe("Google");
    expect(methodLabel("password")).toBe("Mật khẩu");
    expect(methodLabel("email_only")).toBe("Chỉ email");
    expect(methodLabel("x")).toBe("x");
    expect(sourceLabel("(truc tiep)")).toBe("Vào thẳng");
    expect(sourceLabel("(noi bo)")).toBe("Chuyển trang trong web");
    expect(sourceLabel("(khac)")).toBe("Khác");
    expect(sourceLabel("zalo")).toBe("Zalo");
    expect(sourceLabel("example.org")).toBe("example.org");
    expect(pathLabel("/(khac)")).toBe("Trang khác");
    expect(pathLabel("/vi/la-so")).toBe("/vi/la-so");
    expect(deviceLabel("mobile")).toBe("Điện thoại");
    expect(deviceLabel("tablet")).toBe("Máy tính bảng");
    expect(deviceLabel("desktop")).toBe("Máy tính");
  });

  it("names Q&A kinds in any case and colours reading statuses", () => {
    expect(qaKindLabel("PAID")).toBe("Trả phí");
    expect(qaKindLabel("free")).toBe("Miễn phí");
    expect(qaKindLabel("zzz")).toBe("zzz");
    expect(qaState("ANSWERED")).toBe("ok");
    expect(qaState("PENDING")).toBe("wait");
    expect(qaState("FAILED")).toBe("bad");
  });

  it("adds up the questions still waiting for an answer", () => {
    const u = { pending: 1, retrying: 2, failed: 3, refund_pending: 4, refused_d30: 9 };
    expect(unansweredTotal(u)).toBe(10);
  });

  it("shows an account by its display name, login name or email", () => {
    expect(who({ display_name: "An", username: "an.test", email: "a@x.vn" })).toBe("An");
    expect(who({ display_name: null, username: "an.test", email: null })).toBe("an.test");
    expect(who({ display_name: null, username: null, email: "a@x.vn" })).toBe("a@x.vn");
    expect(who({ display_name: null, username: null, email: null })).toBe("(chưa có tên)");
  });

  it("points at Grafana on the giamsat subdomain of the public domain, not on a local origin", () => {
    expect(grafanaUrl("https://xemtuvingay.com")).toBe("https://giamsat.xemtuvingay.com");
    expect(grafanaUrl("https://www.xemtuvingay.com")).toBe("https://giamsat.xemtuvingay.com");
    expect(grafanaUrl("http://localhost:3001")).toBeNull();
    expect(grafanaUrl("http://127.0.0.1:3100")).toBeNull();
    expect(grafanaUrl("nonsense")).toBeNull();
  });
});
