import { afterEach, describe, expect, it } from "vitest";
import { cleanup, render } from "@testing-library/react";
import Privacy, { metadata as privacyMeta } from "@/app/vi/chinh-sach-rieng-tu/page";
import Terms, { metadata as termsMeta } from "@/app/vi/dieu-khoan/page";
import Refund, { metadata as refundMeta } from "@/app/vi/hoan-tien/page";
import DataDeletion, { metadata as deletionMeta } from "@/app/vi/xoa-du-lieu/page";

afterEach(cleanup);
const textOf = (el: React.ReactElement) => render(el).container.textContent ?? "";

describe("legal pages", () => {
  it("are indexable", () => {
    for (const m of [privacyMeta, termsMeta, refundMeta, deletionMeta]) {
      expect(m.robots).toMatchObject({ index: true });
      expect(m.title).toBeTruthy();
      expect(String(m.title)).not.toMatch(/ [-·] /); // the layout template adds the suffix once
    }
  });

  it("privacy covers the data, AES, 90-day retention, anonymised cross-border AI transfer and deletion", () => {
    const t = textOf(<Privacy />);
    for (const s of ["ngày giờ sinh", "AES", "90 ngày", "ẩn danh", "nước ngoài", "xóa"]) expect(t).toContain(s);
  });

  it("privacy covers saved relatives: what is kept, for this account only, how to delete, and the lock", () => {
    const t = textOf(<Privacy />);
    for (const s of ["Người thân bạn lưu", "chỉ dùng để lập lá số và luận giải cho chính tài khoản của bạn", "nút “Xóa”", "xóa cùng tài khoản", "tên gọi bạn đặt"]) {
      expect(t).toContain(s);
    }
  });

  it("privacy says the operator may read Q&A without the birth data, and ratings go with the chat", () => {
    const t = textOf(<Privacy />);
    for (const s of ["người vận hành", "không kèm ngày giờ sinh", "chất lượng", "đánh giá", "bị xóa cùng"]) {
      expect(t).toContain(s);
    }
  });

  it("privacy says how visits are counted: no outside tool or cookie, no IP kept, a daily hash deleted after 35 days", () => {
    const t = textOf(<Privacy />);
    for (const s of ["tự đếm lượt xem", "không dùng công cụ thống kê bên ngoài", "không được lưu", "đổi mỗi ngày", "35 ngày"]) {
      expect(t).toContain(s);
    }
  });

  it("terms cover the cultural positioning, no giải hạn/cúng/bùa and 18+ to buy", () => {
    const t = textOf(<Terms />);
    for (const s of ["văn hóa", "giải trí", "giải hạn", "cúng", "bùa", "18 tuổi"]) expect(t).toContain(s);
  });

  it("refund covers failed readings, unused packs, passes and how to ask", () => {
    const t = textOf(<Refund />);
    for (const s of ["24 giờ", "chưa dùng", "Thẻ tháng", "thủ công", "Giao dịch"]) expect(t).toContain(s);
  });
});

describe("data deletion (Meta requires it for Facebook Login)", () => {
  it("explains deleting the chart, history, links and the account, and removing the Facebook app", () => {
    const t = textOf(<DataDeletion />);
    for (const s of ["Xóa lá số", "lịch sử", "Gỡ liên kết", "Xóa cả tài khoản", "Ứng dụng và trang web", "30 ngày", "Người thân", "người thân đã lưu (kể cả người đã khóa)"]) {
      expect(t).toContain(s);
    }
  });

  it("is linked from the privacy page, which names the password and Facebook data", () => {
    const { container } = render(<Privacy />);
    expect(container.querySelector('a[href="/vi/xoa-du-lieu"]')).not.toBeNull();
    expect(container.textContent).toContain("Argon2id");
    expect(container.textContent).toContain("Facebook");
  });
});
