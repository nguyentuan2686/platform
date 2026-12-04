# F2.5 — Web chiêm tinh và ra mắt

Phạm vi theo [thiết kế F2, §4.1, §4.5–4.6 và §6](../specs/2026-11-28-f2-chiem-tinh-design.md). Có thể dựng preview từ hợp đồng chart hiện có và fixtures của các service. Tích hợp thật sau khi các hợp đồng identity, payment, reading và Q&A ổn định. Tên miền và gửi mail thật thuộc bước ra mắt.

## 1. App và ngôn ngữ

- [ ] Tạo `services/web-astro` theo phiên bản Next.js và cách tự host font của web hiện hữu. Dùng `next-intl` với `vi`, `en`, `zh-Hant`, thêm bảng slug và `ENABLED_LOCALES=vi` lúc ra mắt. URL locale đã chỉ định có ưu tiên. Với URL gốc áp dụng thứ tự cookie, quốc gia IP, `Accept-Language`, rồi `vi`. Kiểm tra locale tắt, đổi ngôn ngữ, crawler và đường dẫn trực tiếp.
- [ ] Dùng bảng màu đêm, viền đồng và giao diện Người Giữ Sao theo thiết kế đã duyệt. Tự host Great Vibes, Cormorant Garamond và Spectral. Kiểm tra tương phản, bàn phím, trình đọc màn hình và `prefers-reduced-motion`. Chụp preview desktop/mobile để Tuấn duyệt trước khi push thay đổi UI.

## 2. Lập bản đồ sao, luận giải và tài khoản

- [ ] Đóng gói GeoNames `cities15000` cùng lát tên thay thế cho ba locale ở phía server, kèm attribution. Test tìm bỏ dấu, nhiều thành phố trùng tên, zone và giới hạn kết quả `/api/places`. Form lưu ngày giờ, trạng thái biết giờ, nơi sinh và hệ nhà theo hợp đồng identity. Hiển thị lỗi DST và các trường hợp giờ chưa biết hoặc dùng Whole Sign dự phòng.
- [ ] Vẽ vòng natal SVG từ dữ kiện chart, kèm bảng dữ kiện đọc được bằng bàn phím/trình đọc màn hình. Tích hợp luận cơ bản, Hôm nay, hỏi đáp SSE và trạng thái trống/lỗi. Xác nhận màu sắc, chia cột và cỡ chữ trên điện thoại với preview trước khi phát hành.
- [ ] Nối BFF tới identity/payment/Q&A theo `astro` với session riêng, luồng đăng nhập, hồ sơ, xác minh email, reset mật khẩu, lịch sử hỏi đáp và mua lượt. Đối chiếu đường dẫn email đã chốt trong F2.2a. Kiểm tra người dùng cùng email trên hai site có tài khoản và số lượt riêng. Kiểm tra QR/đơn hàng bằng simulator local. Áp dụng quy tắc hiện hữu cho Origin/CSRF, share và dữ liệu sinh.

## 3. Nội dung và SEO

- [ ] Tạo trang tĩnh về 12 cung, 10 hành tinh, 12 nhà và các góc chiếu. Dùng URL bản địa hóa, canonical/hreflang cho locale bật, sitemap/robots, JSON-LD và ảnh chia sẻ. Kiểm tra route riêng tư và URL share theo chính sách trong spec.
- [ ] Tạo trang chiêm tinh theo ngày, tuần, tháng cho 12 cung và trang năm theo §4.6. Chốt dữ liệu transit dùng cho trang công khai qua engine trước khi triển khai. Nội dung dựng từ dữ kiện và kho. Kiểm tra cache qua ranh giới ngày và `lastmod` khớp kỳ dữ liệu đang phục vụ.
- [ ] Thêm CI cho ngân sách Lighthouse và kiểm tra metadata ở HTML trả về. Khi có Search Console, bổ sung workflow tuần đọc số liệu và tạo issue cho trang nhiều impression nhưng CTR thấp hoặc đứng hạng 5–20, theo §4.6. Cấu hình secret theo workflow hiện có của repo.

## 4. Xem trước và go-live

- [ ] Chạy lint, typecheck, unit test, build, bundle check, Playwright stub lẫn smoke tích hợp. Trình bày preview và kết quả để Tuấn duyệt thay đổi UI. Hoàn tất OpenAPI, Compose, Kustomize e2e, system docs và `ci-gate`.
- [ ] Sau khi chủ dự án chốt brand/domain và thiết lập DNS, tunnel hostname, SPF/DKIM, SMTP và Search Console, nối `ASTRO_DOMAIN`, cấu hình mail/OAuth của trang và ingress riêng. Thực hiện deploy có giám sát và kiểm tra từ ngoài đối với health, form, checkout, callback, mail thật, sitemap. Chốt bằng smoke của cả chiêm tinh và tử vi.

## Bản xem trước local ngày 2026-12-04

- Có trang tiếng Việt, vòng sao, hồ sơ sinh, luận cơ bản, Hôm nay, Hỏi đáp SSE, tài khoản và mua lượt. Đã mở preview desktop và mobile trong Chrome. Tiếng Anh, Hoa phồn thể có cấu hình locale và bản dịch trang chủ, điều hướng.
- Có bộ tra thành phố GeoNames ở server, 12 trang cung, các bài về hành tinh, nhà, góc chiếu và trang theo ngày, tuần, tháng, năm 2027. Trang năm trình bày một mốc Mặt Trăng đầu mỗi tháng theo giờ Việt Nam.
- Đã chạy luồng hồ sơ đến câu trả lời SSE trên stack local và luồng checkout qua SePay simulator. Luồng thanh toán thử tạo đúng QR, cập nhật trạng thái và cộng lượt một lần khi webhook gửi lại.
- Có OpenAPI, Compose, Kustomize e2e, CI kiểm HTML và cấu hình ngân sách Lighthouse. Preview tắt chỉ mục.
- Cổng ra mắt còn duyệt giao diện và thiết lập tên miền, DNS, tunnel, mail thật, OAuth và Search Console. Trước khi ra mắt cần xác minh CI trên runner, smoke từ bên ngoài và kiểm tra trợ năng thủ công bằng trình đọc màn hình.

### Kết quả kiểm tra local

- 4 unit test và 5 Playwright đã qua. Luồng tích hợp trả lời câu hỏi dùng lượt tặng của tài khoản thử, nên có thể lặp lại độc lập với hạn mức miễn phí theo mạng.
- Mailpit xác minh luồng gửi và đổi liên kết đăng nhập qua web chiêm tinh. Cùng một email tạo hai tài khoản riêng cho hai trang.
- Bản standalone trả danh sách thành phố, trang năm gồm 12 mốc từ engine, và sitemap công khai có ngày kỳ dữ liệu. Hồ sơ và tài khoản nằm ngoài sitemap.
- Kiểm tra Compose, Kustomize e2e, actionlint, system-docs và các tham chiếu OpenAPI đã qua. Chạy đầy đủ trên GitHub Actions và kind thuộc bước xác minh nhánh khi có quyền push.
- Lighthouse giả lập di động đo LCP trung vị 3,31 giây ở trang chủ và 3,33 giây ở trang Bạch Dương. CLS là 0, điểm trợ năng tự động là 100/100 và JavaScript truyền tải khoảng 121 KB ở cả hai trang. Ngân sách hồi quy local là LCP 4,0 giây, CLS 0,1 và JavaScript 200 KB. Cả sáu lượt đo qua ngưỡng này. Mục tiêu tối ưu LCP 2,5 giây trước khi ra mắt vẫn mở.

### Dùng chung với web tử vi

- Identity dùng chung email link, mật khẩu, khôi phục, xác minh và Google/Facebook. Mỗi trang có callback, cookie và phiên đăng nhập riêng. Cùng email tạo một tài khoản cho mỗi trang.
- Payment dùng chung bảng giá, tạo đơn, VietQR, webhook SePay và cộng lượt. Catalog lọc theo trang. Đơn chiêm tinh có tiền tố CT, đơn tử vi có tiền tố TV. Cấu hình tài khoản nhận SePay dùng chung theo cấu hình hiện tại của payment-svc. Lượt hỏi được hạch toán theo tài khoản của từng trang.
- Hai web dùng chung reading-core cho hạ tầng Hỏi đáp. Engine, kho nội dung và hồ sơ sinh của từng loại luận theo hợp đồng riêng.

### Bổ sung sau bản xem trước đầu

- Đã nối Google/Facebook qua Identity. Trang chiêm tinh có callback riêng và từ chối callback sai state, lệch phiên hoặc bị phát lại. Hai nút chỉ hiện khi bật cấu hình. Kiểm tra với nhà cung cấp thật cần OAuth client và danh sách callback của tên miền.
- Tách trang chủ khỏi mã màn hình tài khoản, hồ sơ và Hỏi đáp. Thêm ảnh chia sẻ PNG, Twitter card, BreadcrumbList và FAQPage.
- Ngày công khai được tính theo giờ Việt Nam và sitemap chọn một ngày nhất quán trong mỗi lần sinh. Unit test phủ nửa đêm, giao năm, tuần bắt đầu thứ Hai và 12 mốc tháng năm 2027.
- Bộ lọc báo cáo Search Console dùng chung cho hai web đã qua fixture local. Mỗi trang cung cấp danh sách URL từ sitemap và dữ liệu Search Analytics theo page. Job hằng tuần và tạo issue chờ quyền đọc property.
- Lint, typecheck, build production, kiểm bundle, 12 unit test web và 7 Playwright đã qua. Smoke checkout giả lập trên preview xác minh đơn CT, QR, webhook gửi lại và cộng lượt một lần.
- Tách trang chủ giảm First Load JS do Next.js báo từ 118 KB xuống 106 KB. Lighthouse chạy riêng ghi LCP trung vị 3,85 giây ở trang chủ và 2,95 giây ở trang Bạch Dương, đạt ngưỡng hồi quy 4,0 giây. Một lượt chạy trước đó đo trang chủ 4,13 giây. Cần xác nhận độ ổn định trên CI và tiếp tục theo dõi mục tiêu 2,5 giây.

### Kiểm chứng cache và điều hướng trước khi ra mắt

- Trang chủ dùng ISR theo từng URL ngôn ngữ. Standalone xác nhận lần đầu MISS và lần tiếp theo HIT, với TTL một giờ. Phản hồi dùng chung không ghi cookie đăng nhập hoặc cookie ngôn ngữ. Trang tài khoản giữ cache riêng tư.
- Cấu hình vi mặc định qua 8 Playwright, gồm kiểm tra cache và chuyển tiêu điểm bằng phím Tab/Enter. Cấu hình ba ngôn ngữ được xác minh riêng trên cùng bản build với cache trống, origin khác và chế độ lập chỉ mục thử. Chọn ngôn ngữ trong footer ghi cookie, truy cập trực tiếp vẫn ưu tiên URL, POST từ origin khác trả 403. Lint, typecheck, 12 unit test, build và check bundle đều qua.
- Gộp các vạch chia SVG giúp trang chủ giảm từ 47.734 xuống 31.983 byte HTML, hoặc từ 8.775 xuống 6.618 byte khi nén gzip, đo trên hai bản standalone local.
- Lighthouse đo trang chủ ở 4,21 giây LCP trung vị trên bản gộp SVG, vượt ngưỡng 4,0 giây. Hai thay đổi giảm lượng HTML và số lần dựng trang ở server. Cần tiếp tục tối ưu thời gian hiển thị trên trình duyệt và xác nhận trên runner.
