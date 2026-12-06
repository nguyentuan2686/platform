# F2.3 — Kho tiếng Việt và luận giải chiêm tinh

Thiết kế đã duyệt nằm ở [F2, §4.2–4.4 và §6](../specs/2026-11-28-f2-chiem-tinh-design.md). Hai đầu ra của mốc này là luận cơ bản theo bản đồ sao và luận “Hôm nay” theo transit. Cả hai chạy bằng dữ kiện tính sẵn và kho đã duyệt. Có thể biên soạn kho trước khi F2.2b merge. Tích hợp service theo API thực tế của `reading-core` sau khi F2.2b merge.

## 1. Schema và nguồn kho

- [ ] Tạo `contracts/knowledge/astro-record.schema.json` và danh mục nguồn dưới `knowledge/astro/`. Mỗi nguồn ghi chính xác tác giả, ấn bản, locator, bản lưu và `license_basis` đã kiểm tra. Dùng hệ chủ tinh Alan Leo theo spec §4.4. Kiểm cả ấn bản và bản dịch trước khi biên soạn.
- [ ] Viết validator cho JSONL. Khóa `astro:*`, `school=tropical-v1`, `lang=vi|en|zh-Hant`, nguồn và locator hợp lệ, khóa chuẩn hóa theo thứ tự cặp cố định. Từ chối trùng khóa/ngôn ngữ và bản ghi luận về Pluto hoặc Chiron. Luồng dữ liệu chỉ dùng bản ghi đã duyệt. Viết test fixtures hợp lệ và fixtures đỏ cho từng quy tắc.
- [ ] Soạn kho tiếng Việt theo các nhóm hành tinh trong cung, hành tinh trong nhà, Asc/MC trong cung, góc chiếu, transit và khung lời Người Giữ Sao. Ưu tiên phủ các khóa đường chạy mặc định sẽ gọi trước khi thêm biến thể. Kiểm kê coverage thực tế theo nhóm, nêu rõ khóa bỏ trống có chủ đích. Quy mô thiết kế khoảng 450 bản ghi luận cộng khung lời thoại và nhóm ngày. Giữ locator trong kho để đối chiếu nội bộ.

## 2. Dựng service và đưa dữ kiện vào kho

- [ ] Scaffold `reading-astro` theo conventions của repo. Thêm database riêng, Flyway cho importer idempotent, OpenAPI, readiness, Compose và Kustomize e2e. Dùng cơ chế đọc bản ghi và logging chung của `reading-core` khi phù hợp. Kiểm thử import lại cùng bộ JSONL và từ chối dữ liệu lỗi mà không nhập dở.
- [ ] Adapter gọi `/astro/chart` và `/astro/transits` theo `contracts/openapi/astro-chart-svc.yaml`. Dùng hợp đồng lỗi hiện có của platform. Ghi trace và loại lỗi upstream mà không ghi thông tin sinh, tọa độ hoặc payload. Stub upstream để kiểm tra cả request, timeout và lỗi dữ liệu.
- [ ] Chốt hợp đồng `POST /astro/readings/basic` và `POST /astro/readings/today` trong OpenAPI trước khi code controller. Dữ liệu sinh lấy qua ranh giới BFF và identity đã duyệt. Service tính lại chart và transit qua engine. Không đưa bản đồ từ client vào bộ luận giải.

## 3. Luận cơ bản và “Hôm nay”

- [ ] Luận cơ bản ánh xạ dữ kiện natal sang khóa đã chuẩn hóa, chọn bản ghi theo thứ tự ổn định và ghép khung “ta/bạn”. Trường hợp giờ sinh chưa biết bỏ phần nhà và ASC/MC, giữ đúng cờ Mặt Trăng bất định. Với Whole Sign dự phòng, dùng các khóa nhà chung và giữ nhãn hệ nhà thực tế trong dữ kiện hiển thị.
- [ ] “Hôm nay” dùng `date` và `viewerZone`, pha Trăng, cung, nhà, giờ đổi cung và các góc transit mà engine trả về. Phân biệt nhà natal với nhà tính theo cung Mặt Trời khi thiếu giờ sinh. Chốt cách chọn dữ kiện và thứ tự phần luận trong fixtures trước khi viết template. Khi thiếu bản ghi, trả lời giới hạn theo dữ kiện có sẵn.
- [ ] Kiểm thử một chart đủ giờ, một chart thiếu giờ có Mặt Trăng bất định, Placidus dự phòng ở vĩ độ cao, ngày có ingress, trường hợp kho thiếu khóa và upstream gián đoạn. So sánh câu đầu ra với các bản ghi nguồn. Test cùng input cho kết quả ổn định và không có lời luận Pluto/Chiron.

## 4. Gate

- [ ] Chạy validator kho, Maven verify của service, smoke qua chart engine thật và smoke tử vi. Ghi ví dụ theo đầu ra thực tế, cập nhật `docs/system/index.html` và lịch sử khi thêm contract/deploy. Merge sau khi `ci-gate` xanh. Đăng ký production cùng F2.5.
