# Runbook: SEO (đưa xemtuvingay.com lên Google)

Dành cho Tuấn. Cập nhật 2026-11-29.

## Đã làm
- **Google Search Console**: property loại Miền `xemtuvingay.com`, xác minh bằng bản ghi TXT
  `google-site-verification=…` trong DNS Cloudflare (đừng xóa bản ghi này, xóa là mất quyền xác minh).
  Sitemap `https://xemtuvingay.com/sitemap.xml` đã gửi (48 URL, Google đọc thành công).
  Đã yêu cầu lập chỉ mục `/vi` và `/vi/xem-so`.
- **Bing Webmaster Tools**: nhập từ Search Console (Bing chỉ có quyền xem), sitemap đã gửi. Bing cũng cấp kết quả
  cho Yahoo, DuckDuckGo, Ecosia và phần tìm web của ChatGPT/Copilot.
- **Trên trang** (PR SEO on-page):
  - Trang chủ nhắm cụm "xem tử vi online" và "lập lá số tử vi miễn phí" (tiêu đề, mô tả, H1).
  - Mục **Hỏi đáp về xem tử vi online** (hiện trên trang + dữ liệu có cấu trúc FAQPage), có cả cách gõ không dấu
    "xem tu vi online", "lap la so tu vi".
  - Dữ liệu có cấu trúc WebSite có thêm tên khác: "Xem Tử Vi Ngay", "xemtuvingay", các dạng không dấu.
  - Trang kiến thức có H1 đầy đủ "Cung … trong tử vi" / "Sao … trong tử vi" (đúng câu người ta tìm).
- Không làm: IndexNow (Google không dùng), nhồi từ khóa, chữ ẩn, trang tự sinh mỏng. Google phạt những thứ này.

## Đọc Search Console (mỗi 1–2 tuần)
1. https://search.google.com/search-console → chọn `xemtuvingay.com`.
2. **Hiệu suất (Performance)**: cột Truy vấn cho biết web đang hiện với từ khóa nào, vị trí trung bình, số lần hiện
   (Impressions) và số lần bấm (Clicks). Sau 2–3 tuần mới có số liệu.
   - Từ khóa có nhiều lần hiện nhưng vị trí 8–20: đáng viết thêm nội dung cho trang đó.
3. **Trang (Pages)**: trang nào đã lập chỉ mục, trang nào chưa và lý do.
   - "Trang trùng lặp, người dùng chưa chọn trang chính tắc": thường tự hết sau lần Google đọc lại (trang đã có canonical).
   - "Đã phát hiện, hiện chưa lập chỉ mục": web mới, Google chưa đủ tin; cần thêm link trỏ về (mục dưới).
4. Trang mới hoặc vừa sửa lớn: thanh tìm kiếm trên cùng → dán URL → **Yêu cầu lập chỉ mục** (giới hạn ~10 URL/ngày).

## Việc chỉ anh làm được (quan trọng nhất cho từ khóa lớn)
Từ khóa lớn như "xem tử vi", "xem tu vi online" đang có nhiều trang lâu năm chiếm top. Thứ quyết định là **link từ
trang khác trỏ về** (backlink) và người dùng thật:
- Chia sẻ link (trang chủ, Tử vi 2027 theo tuổi, Xem số) lên các group Facebook tử vi/phong thủy, Zalo, TikTok bio.
  Viết vài dòng thật, không spam cùng một nội dung nhiều nơi.
- Trả lời câu hỏi tử vi trên diễn đàn (Webtretho, Voz, Tinhte, group hỏi đáp), kèm link khi thật sự liên quan.
- Nhờ blog/fanpage quen biết giới thiệu.
- Tránh mua backlink hàng loạt: Google phạt cả domain.

## Thời gian thực tế
- Gõ đúng tên "xemtuvingay": vài ngày đến 2 tuần sau khi Google đọc lại trang chủ.
- Từ khóa dài ("tử vi 2027 tuổi Tý", "cung Phu Thê có Thái Dương", "xem biển số xe hợp mệnh"): vài tuần.
- Từ khóa lớn ("xem tử vi online", "lập lá số tử vi"): 3–6 tháng trở lên, tùy số link trỏ về.

## Lỗi thường gặp
- Đổi tên miền hoặc xóa bản ghi TXT: Search Console mất xác minh. Thêm lại bản ghi TXT (lấy trong
  Search Console → Cài đặt → Xác minh quyền sở hữu).
- Trang báo 5xx/404 hàng loạt trong mục Trang: kiểm tra prod (`docs/runbooks/alerts.md`).
