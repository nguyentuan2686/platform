# Web chiêm tinh: giao diện "ngắm sao" (thiết kế ngắn)

Ngày: 2026-12-12. Tuấn đã duyệt hướng A trong chat.

## Ý định
Giao diện web-astro ("Người Giữ Sao") hiện chỉ có nền xanh đen phẳng, vài chấm sao, vòng hoàng đạo ở hero. Tuấn thấy đơn điệu và muốn cảm giác "ngắm sao": bầu trời có chiều sâu, chòm sao thật, chi tiết thiên văn.

## Mục tiêu
- Nền trời nhiều lớp sao lấp lánh với độ sáng khác nhau, dải Ngân Hà mờ, tinh vân tím/vàng ở góc trang, dùng chung cho mọi trang.
- Mỗi trang cung (`/vi/cung-hoang-dao/<slug>`) có hình chòm sao của cung đó (sao + đường nối), đường nối tự vẽ khi trang mở. Trang `12 cung` hiện chòm sao nhỏ trên từng thẻ.
- Trang chủ: chòm sao trôi chậm phía sau hero, thỉnh thoảng một vệt sao băng.
- Thẻ và khung: viền vàng mảnh kiểu khắc la bàn thiên văn, biểu tượng hành tinh/cung làm điểm nhấn.

## Không làm
- Bầu trời thật theo giờ sinh hoặc canvas/WebGL (nặng trên điện thoại).
- Đổi bố cục, nội dung, luồng lập bản đồ sao, Q&A.
- Thư viện JS mới. Không ảnh raster mới (chỉ CSS + SVG inline).

## Ràng buộc (cứng)
- Lighthouse CI hiện có (`services/web-astro/lighthouserc.json`): CLS <= 0.1, LCP <= 4000 ms, a11y >= 0.95. Hiệu ứng không được đổi kích thước bố cục (chỉ `transform`/`opacity`, lớp nền `position:fixed`/`absolute` + `pointer-events:none`).
- `prefers-reduced-motion: reduce`: tắt mọi chuyển động (quy tắc toàn cục đã có trong `site.css`); sao vẫn hiện tĩnh.
- Hình trang trí có `aria-hidden="true"`; hình chòm sao trên trang cung có `role="img"` + `aria-label` tiếng Việt ("Chòm sao Bạch Dương").
- Tương phản chữ giữ nguyên hoặc tốt hơn (nền mới không làm sáng vùng sau chữ).
- Font giữ nguyên `optional`; không có "Georgia" trong CSS (policy test).
- Dữ liệu chòm sao: tọa độ sao cách điệu (vẽ tay, gần hình dạng thật) cho 12 cung, trong một module TS thuần có test (12 cung, mỗi đường nối trỏ tới sao tồn tại).
- Gates: lint, typecheck, vitest, build của `services/web-astro` và e2e Playwright hiện có của web-astro phải xanh.

## Cách làm (do người làm quyết)
Tên component, cách sinh sao (CSS `radial-gradient` nhiều lớp hoặc SVG sinh tĩnh với seed cố định để server/client trùng nhau), thời lượng animation.
