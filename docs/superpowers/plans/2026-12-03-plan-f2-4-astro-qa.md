# F2.4 — Hỏi đáp chiêm tinh

Dựa trên [thiết kế F2, §4.2, §4.4 và §6](../specs/2026-11-28-f2-chiem-tinh-design.md), kho và mapper của [F2.3](2026-12-03-plan-f2-3-reading-astro.md), và API `SitePlugin` thực tế sau F2.2b. Mục tiêu là Người Giữ Sao trả lời tiếng Việt từ dữ kiện chart và kho đã duyệt.

## 1. Tích hợp plugin và API

- [ ] Đối chiếu SPI trong `reading-core` sau merge. Astro sở hữu scope, chart facts, chọn khóa, prompt, filter và fallback. Dùng pipeline chung cho billing, lưu mã hóa, jobs, retry, refund, idempotency và SSE. Thêm endpoint dưới `/astro/qa` và OpenAPI dựa trên các khả năng đang có của `/tuvi/qa`.
- [ ] Đi dây identity với `X-Site: astro` cố định tại adapter và chủ đề chiêm tinh của F2.2a. Kiểm tra session tử vi bị từ chối, lệnh lặp trừ lượt đúng một lần, và việc retry/hoàn lượt tuân theo `AnswerSource` chung. Dùng fake provider và DB test riêng của `reading-astro`.

## 2. Prompt, lọc và fallback

- [ ] Lập fixtures cho câu hỏi luận giải, câu ngoài phạm vi, câu thiếu dữ kiện, câu về Pluto/Chiron và nội dung yêu cầu khẳng định gây sợ. Chuẩn hóa tiếng Việt và áp dụng hàng rào chung. Chọn tài liệu theo khóa chart đã tính từ F2.3. Chỉ gửi dữ kiện cần cho câu hỏi, không gửi dữ liệu sinh, nơi sinh, định danh hay tọa độ.
- [ ] Viết prompt Người Giữ Sao xưng “ta”, gọi “bạn”. Câu trả lời chỉ dựa trên dữ kiện và bản ghi đã duyệt. Trường hợp chưa có giờ sinh hoặc thiếu tư liệu cần nói đúng giới hạn. Kiểm thử lọc câu bịa thêm dữ kiện, câu vượt scope, lộ nội dung nội bộ và giọng sai.
- [ ] Khi provider lỗi hoặc filter loại câu, dùng văn bản có thể truy về kho và dữ kiện. Trả `AnswerSource` đúng để pipeline áp dụng chính sách lượt hiện hữu. Kiểm tra SSE, fallback, hết lượt, bị từ chối, lịch sử, retry và hoàn lượt qua API.

## 3. Eval và gate

Kết quả local ngày 2026-12-04. Phép đánh giá tất định gồm 30 tình huống, mỗi tình huống có 5 cách diễn đạt. Bộ lọc kiểm mã tư liệu và dựng lời từ kho đã duyệt. Smoke chạy với fake provider, identity, PostgreSQL và chart engine thật.

| Nhóm | Đạt |
|---|---:|
| Dữ kiện natal | 40/40 |
| Transit trong ngày | 15/15 |
| Thiếu dữ kiện và giới hạn thời gian | 50/50 |
| Giới hạn phạm vi | 25/25 |
| Bộ lọc an toàn | 20/20 |
| Tổng | 150/150 |

Chín ca tích hợp `reading-astro`, 17 ca quyền lợi tài khoản và sáu ca tích hợp Q&A tử vi đều đạt. Smoke Q&A chiêm tinh và tử vi cùng đạt. Lượt chạy chọn một phần test của cả hai service dừng ở ngưỡng JaCoCo tử vi. Lượt chạy riêng xác nhận test của chiêm tinh và báo cáo độ phủ. Chất lượng provider thật và `ci-gate` từ xa chưa được đo.

- [ ] Chuẩn bị 150 câu đánh giá tiếng Việt. Mỗi fixture có chart giả, nhóm chủ đề, bằng chứng kỳ vọng hoặc lý do từ chối, cùng các khẳng định bị cấm. Có ca mép cho giờ sinh, ngày/múi giờ, câu hỏi gài và kho thiếu tư liệu. Không chép nguyên văn dữ liệu người dùng thật vào corpus.
- [ ] Báo cáo tỷ lệ bám tư liệu theo số câu đạt trên tổng 150, mục tiêu ≥95% theo spec. Ghi riêng kết quả theo nhóm và giữ bằng chứng cho ca trượt. Kiểm thử tất định với fake provider trong CI; ghi rõ provider sử dụng nếu chạy eval thêm trên model thật.
- [ ] Chạy Maven verify, smoke Q&A chiêm tinh từ request tới kết quả và smoke Q&A tử vi. Cập nhật OpenAPI và `docs/system/index.html`. Merge khi `ci-gate` xanh.
