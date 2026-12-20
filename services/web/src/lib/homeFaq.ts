import { PASS_TERMS } from "@/lib/products";
import type { Faq } from "@/lib/seo";

const FM = PASS_TERMS.FAMILY_MONTH;

/**
 * The home page FAQ, rendered visibly and as FAQPage JSON-LD (the two must match). It answers what
 * people ask before they use the tool, in the words they search with; one item names the unaccented
 * forms, because many type "xem tu vi online" without diacritics. No promise beyond a cultural reading.
 */
export const HOME_FAQ: readonly Faq[] = [
  {
    q: "Xem tử vi online ở đây có mất phí không?",
    a: "Lập lá số tử vi 12 cung và đọc phần luận giải cơ bản là miễn phí. Mục Hỏi thầy cho 3 câu hỏi miễn phí ngày đầu, sau đó 1 câu mỗi ngày; muốn hỏi thêm thì nạp lượt.",
  },
  {
    q: "Cần những thông tin gì để lập lá số tử vi?",
    a: "Ngày sinh, giờ sinh và giới tính. Bạn nhập ngày giờ sinh, hệ thống tự đổi sang âm lịch Việt rồi an sao vào 12 cung. Giờ sinh quyết định cung Mệnh, nên càng đúng giờ thì lá số càng sát.",
  },
  {
    q: "Không nhớ giờ sinh thì có xem tử vi được không?",
    a: "Vẫn lập được lá số, nhưng cung Mệnh và vị trí nhiều sao phụ thuộc giờ sinh. Nên hỏi lại người nhà; nếu chỉ biết khoảng giờ, hãy chọn giờ gần nhất và đọc phần luận giải như một tham khảo.",
  },
  {
    q: "Luận giải lá số dựa trên đâu?",
    a: "Theo Tử Vi Đẩu Số: an sao theo âm lịch Việt, luận giải lấy từ kho tư liệu biên soạn theo kinh sách cổ. Nội dung mang tính tham khảo văn hóa và giải trí, không thay cho lời khuyên chuyên môn.",
  },
  {
    q: "Gõ không dấu như \"xem tu vi online\" hay \"lap la so tu vi\" có tìm được trang này không?",
    a: "Có. Xem Tử Vi Ngay (xemtuvingay.com) là trang xem tử vi online và lập lá số tử vi miễn phí; gõ có dấu hay không dấu đều dẫn về đây.",
  },
  {
    q: "Ngoài lá số, trang còn xem được gì?",
    a: "Tử vi năm 2027 cho 12 con giáp, vận trong ngày (Hôm nay), xem số điện thoại, số tài khoản và biển số xe có hợp mệnh không, và mục Hỏi thầy để hỏi riêng về lá số của bạn.",
  },
  {
    q: "Có xem tử vi cho bố mẹ, vợ chồng, con cái được không?",
    a: `Được. Tài khoản lưu thêm tối đa 2 người thân; xem lá số và luận giải của họ miễn phí. Hỏi thầy theo lá số riêng của người thân cần gói Gia đình: Gia đình tháng ${FM.questions} câu trong ${FM.days} ngày, Gia đình năm hỏi không giới hạn trong ${PASS_TERMS.FAMILY_YEAR.days} ngày.`,
  },
  {
    q: "Thông tin ngày giờ sinh có được giữ kín không?",
    a: "Ngày giờ sinh chỉ dùng để lập lá số; khi lưu thì được mã hóa và không bao giờ xuất hiện trong đường dẫn hay trang công khai. Chi tiết ở trang Chính sách riêng tư.",
  },
];
