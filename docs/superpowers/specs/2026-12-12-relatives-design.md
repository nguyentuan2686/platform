# Tử vi: lá số người thân và gói Gia đình (thiết kế)

Ngày: 2026-12-12. Các quyết định của Tuấn trong chat:
- Tối đa 2 người thân (tổng 3 lá số), mỗi người có quan hệ. Hỏi về người thân mà chưa có thông tin thì yêu cầu nhập; có rồi thì luận.
- Người thân đã khóa thì giữ vĩnh viễn.
- Xem lá số người thân miễn phí, hỏi thì thu phí, có gói trả phí riêng để hỏi cho người thân.
- Gói Gia đình theo tháng/năm, giá theo gợi ý của Claude.

## Ý định và lý do
Người dùng tử vi thường hỏi cho con, cháu, vợ/chồng, cha mẹ. Hiện mỗi tài khoản chỉ có một lá số. Câu "con trai tôi bao giờ lấy vợ" đang được luận qua cung Tử Tức của chính người hỏi.

Các app tử vi Việt cho lập và xem lá số người thân miễn phí. Co–Star thu phí khi thêm người tự nhập tay. Bên mình làm như sau:
- Lưu và xem lá số người thân miễn phí, để không thua các app Việt.
- Hỏi thầy theo lá số riêng của người thân là phần thu phí, qua gói Gia đình. Đây là điểm khác biệt mà các app Việt chưa có.

## Mục tiêu
- Mỗi tài khoản (site tử vi, đã đăng nhập) lưu được tối đa 2 người thân, mỗi người có quan hệ và tên gọi. Tổng là 3 lá số tính cả "Tôi".
- Xem lá số và bài luận cơ bản của người thân miễn phí, giống "Tôi".
- Hỏi thầy cho người thân cần gói Gia đình còn hạn. Gói Gia đình cũng dùng được để hỏi cho chính mình.
- Khi hỏi, người dùng chọn hỏi cho ai. Nếu câu hỏi nhắc đến người thân ("con trai tôi…") thì hệ thống tự chọn hồ sơ có quan hệ đó.
  - Chưa có hồ sơ: yêu cầu nhập thông tin.
  - Có hồ sơ nhưng chưa có gói Gia đình: mời mua gói.
  - Cả hai trường hợp trên đều không luận và không trừ lượt.
- Lời luận dựa trên lá số của người được hỏi, nhưng vẫn nói với người hỏi. Lịch sử ghi rõ câu hỏi được hỏi cho ai.

## Không làm
- Site chiêm tinh (astro).
- Khách chưa đăng nhập.
- Xem số SIM/biển số theo lá số người thân.
- Vận ngày, vận năm riêng cho người thân.
- Luận đồng thời hai lá số (hợp tuổi, so đôi).
- Chia sẻ hồ sơ người thân giữa các tài khoản.
- Lượt hỏi miễn phí cho người thân.

## Điều không được xảy ra (anti-goals)
- Hỏi được cho người thân mà không có gói Gia đình còn hạn (bằng credit lẻ, thẻ tháng/năm thường hay lượt miễn phí).
- Câu hỏi về người thân bị luận nhầm theo lá số người hỏi mà không nói rõ.
- Ngày giờ sinh người thân lộ ra log, URL hoặc trang quản trị.
- Người mua gói thường (thẻ tháng/năm, credit) bị mất quyền lợi hiện có.

## Các hướng đã cân nhắc
1. **Bảng `relative_profile` riêng trong identity-svc (đã chọn).** Hồ sơ chính (`chart_profile`, unique theo account) và quy tắc khóa giữ nguyên, nên rủi ro thấp.
2. **Bỏ unique của `chart_profile`.** Phải sửa mọi chỗ đang ngầm hiểu "một hồ sơ" (merge khách, xem số, astro, chia sẻ, admin), nên rủi ro hồi quy cao.
3. **Lưu người thân trong reading-tuvi.** Dữ liệu ngày sinh sẽ nằm ở hai nơi, trái nguyên tắc identity giữ hồ sơ.

Về hình thức thu phí, các phương án là:
- gói Gia đình theo tháng/năm (Tuấn chọn);
- trả một lần để mở khóa, sau đó trừ lượt;
- dùng chung mọi lượt và gói hiện có.

## Thiết kế

### Sản phẩm (payment-svc + identity-svc)
- Mã sản phẩm mới (thuộc contract của sự kiện `PaymentSucceeded`):
  - `FAMILY_MONTH`: 89.000 VND / 3,49 USD, 30 ngày, 6 câu hỏi dùng chung cho cả 3 lá số. Thẻ tháng thường là 2 câu cho 1 người, nên gói này tính gấp 3.
  - `FAMILY_YEAR`: 699.000 VND / 27,99 USD, 365 ngày, hỏi không giới hạn cho cả 3 lá số.
  - Hai gói cũng cho các quyền lợi `features` như thẻ tháng/năm thường (`daily_detail`, `yearly_reading`).
- Số câu (6) và giá USD do Claude chọn; Tuấn có thể đổi.
- payment-svc: migration thêm hai giá. identity-svc: `PassKind` thêm `FAMILY_MONTH`, `FAMILY_YEAR`, và grant theo `product_code` như thẻ hiện có.
- Web: trang mua gói thêm hai thẻ "Gia đình tháng" và "Gia đình năm" (`lib/products.ts`, `PRODUCT_ORDER`).
- `GET /me/entitlements` thêm `family: true` trong `features[]` khi có gói Gia đình còn hạn (với gói tháng thì còn câu hỏi).
- Thứ tự trừ khi hỏi cho chính mình không đổi: pass trước (mọi loại, gồm cả Gia đình), sau đó đến credit.
  - Trong pass, ưu tiên pass sắp hết hạn trước. Nếu `Entitlements.decide` hiện có thứ tự khác thì giữ thứ tự cũ cho thẻ thường, chỉ cần thẻ Gia đình nằm cùng nhóm pass.
- Hỏi cho người thân chỉ trừ vào gói Gia đình.

### Dữ liệu người thân (identity-svc)
- **Migration mới:** dùng số tiếp theo sau migration của PR Find Anything (#142 đã chiếm V12; dùng V13 hoặc số kế tiếp khi rebase).
  - Bảng `relative_profile`:
    - `id uuid pk`
    - `account_id uuid not null references account(id) on delete cascade`
    - `relation text not null check in (...)`
    - `label text not null`, dài 1–40 ký tự
    - `birth_enc bytea not null`, `key_id smallint not null`
    - `calendar text not null check in ('VN','CN')`
    - `birth_locked_at timestamptz null`
    - `created_at`, `updated_at`
  - Index `(account_id)`. Mã hóa giống `chart_profile`.
- **Quan hệ:** `con_trai, con_gai, vo, chong, bo, me, anh, chi, em_trai, em_gai, chau, khac`. Nhãn tiếng Việt nằm ở web.
- **Giới tính:** nằm trong dữ liệu sinh, như hồ sơ chính. Form tự điền theo quan hệ:
  - nam: `con_trai, chong, bo, anh, em_trai`;
  - nữ: `con_gai, vo, me, chi, em_gai`;
  - người dùng tự chọn: `chau`, `khac`.
  - Mâu thuẫn giữa quan hệ và giới tính thì trả 400 `relation_gender_mismatch`.
- **Tối đa 2 người thân mỗi tài khoản:** kiểm tra trong use case, cùng transaction với `select … for update` trên account. Vượt quá thì trả 409 `relatives_full`.
- **Ai được thêm:** mọi tài khoản site tử vi, miễn phí. Khách thì không.
- **Khóa:** `birth_locked_at` được đặt ở lần trừ lượt đầu tiên cho người đó. Sau khi khóa:
  - Không đổi được ngày giờ sinh (409 `profile_locked`) và không đổi được quan hệ.
  - Vẫn đổi được tên gọi.
  - Không xóa được (409 `relative_locked`). Web ẩn nút xóa và ghi "Đã khóa sau câu hỏi đầu tiên".
  - Như vậy "tối đa 2 người" là 2 người mãi mãi, tính từ khi đã hỏi.
  - Nhập nhầm thì admin xử lý thủ công (ngoài phạm vi, chưa có công cụ).
- **Chưa khóa:** sửa và xóa tự do. Xem lá số không khóa.
- Xóa tài khoản thì xóa luôn người thân. Hồ sơ người thân không vào trang share, không vào admin (trừ số lượng tổng).

### API identity-svc (`contracts/openapi/identity-svc.yaml`)
Các endpoint dưới đây chỉ dùng được với bearer tài khoản trên site tuvi. Site astro và khách nhận 404.
- `GET /me/relatives`: trả `[{id, relation, label, birth, calendar, locked}]`.
- `POST /me/relatives`: thêm người thân (409 `relatives_full`).
- `GET /me/relatives/{id}`: xem một người. Id không thuộc tài khoản thì trả 404.
- `PUT /me/relatives/{id}`: sửa thông tin.
- `DELETE /me/relatives/{id}`: xóa.
- `POST /internal/credits/consume` thêm trường tùy chọn `relative_id`. Khi có trường này, identity làm như sau:
  - kiểm tra người thân thuộc tài khoản;
  - chỉ trừ vào gói Gia đình còn hạn, không có thì trả lỗi `family_pass_required` (cùng HTTP status với `no_credits` hiện có);
  - khóa ngày sinh của người thân.
### Xem lá số người thân (web)
- Không cần sửa reading-tuvi: trang `/vi/la-so` đã gửi ngày sinh trong body tới `POST /tuvi/readings/basic` và chart-svc. Web lấy ngày sinh người thân qua `GET /me/relatives/{id}` rồi gọi như hiện có. Miễn phí, không khóa.
  - Cache bài luận theo chart hash như hiện có.
- Web `/vi/la-so` có ô chọn "Lá số của: Tôi / <tên> (<quan hệ>)". Chọn người thân thì hiện lá số và bài luận của người đó.

### Hỏi thầy (reading-core + reading-tuvi)
- **Request:** `POST /qa/readings` thêm các trường tùy chọn:
  - `relative_id`;
  - `as_self` (mặc định false);
  - `relative_mode` (`"auto"` hoặc không có).
- Cập nhật `contracts/openapi/reading-tuvi.yaml`.
- **Chọn lá số** (trong `TuviQaPlugin.prepare`), theo thứ tự:
  1. **Có `relative_id`:** lấy hồ sơ người thân. Không có gói Gia đình còn hạn thì trả kết quả `need_family_pass`.
  2. **Có `relative_mode="auto"`, không có `as_self`:** `RelativeMention` tìm quan hệ trong câu hỏi.
     - Một người thân có quan hệ đó và có gói Gia đình: luận theo lá số người ấy.
     - Một người thân có quan hệ đó nhưng không có gói: kết quả `need_family_pass`.
     - Nhiều người cùng quan hệ: kết quả `choose_relative` kèm `{id,label}`.
     - Không có người thân nào có quan hệ đó: kết quả `need_relative` kèm `relation`.
  3. **Còn lại** (không có `relative_mode`, hoặc có `as_self`, hoặc không tìm thấy quan hệ): luận như hiện nay, theo lá số người hỏi.
- `need_relative`, `choose_relative` và `need_family_pass` đều không luận, không trừ lượt và không lưu thành reading tính lượt. Chúng có cùng dạng với các kết quả Busy/từ chối hiện có.
- **Lượt hỏi:** đọc cho người thân luôn ở chế độ trả phí. Chọn miễn phí kèm `relative_id` thì trả 409 `free_self_only`.
- **Prompt:**
  - Khối "LÁ SỐ" là lá số của người được hỏi.
  - Thêm khối "NGƯỜI ĐƯỢC HỎI: <quan hệ> của người hỏi, tên gọi <label>, <nam/nữ>, <tuổi âm>".
  - Luật xưng hô: vẫn gọi người hỏi là "con"; nói về người được hỏi bằng tên gọi hoặc quan hệ ("con trai Minh của con").
  - `PROMPT_VERSION` = 14. Khóa cache lời đáp thêm `relative_id`.
- **Lịch sử:** migration reading-tuvi `V12__qa_relative.sql` thêm vào `qa_reading` các cột `relative_id uuid null`, `relative_label text null`, `relation text null` (lưu lại tại thời điểm hỏi).
  - Follow-up giữ đúng người của câu hỏi gốc và không chạy nhận diện.
  - Đếm lượt miễn phí chỉ tính reading có `relative_id is null`.
  - API lịch sử trả `relative {label, relation}`.
- Các luật hiện có (scope, refuse, trần 30 câu bị từ chối mỗi ngày, repeat) giữ nguyên.

### Nhận diện quan hệ (`RelativeMention`)
- Quan hệ phải đi kèm từ sở hữu sau nó: "tôi, mình, em, con, tớ, của tôi/em/con, nhà tôi/em". Ví dụ "con trai em", "chồng tôi", "mẹ con".
- "vợ/chồng" không tính khi đứng sau "lấy, có, cưới, tìm, kiếm", hoặc khi có "tương lai". Đó là câu hỏi hôn nhân của chính người hỏi.
- Một từ đứng một mình ("chồng", "con") không bao giờ đủ.
- Các bộ test phải có:
  - câu "bao giờ con lấy chồng" (về người hỏi);
  - câu "con trai em bao giờ lấy vợ" (về con trai);
  - câu "mẹ con năm nay sức khỏe thế nào" (về mẹ).

### Web (services/web)
- **Trang tài khoản**, mục "Người thân":
  - Tối đa 2 thẻ, mỗi thẻ có quan hệ, tên gọi, ngày giờ sinh, nút sửa/xóa và nút "Xem lá số".
  - Nút "Thêm người thân". Form dùng lại form ngày sinh, thêm ô quan hệ và ô tên gọi.
  - Người thân đã khóa thì ẩn phần sửa ngày giờ sinh, quan hệ và nút xóa.
- **Trang hỏi:**
  - Ô chọn "Hỏi cho: Tôi / <tên> (<quan hệ>)" hiện khi tài khoản có người thân. Chọn người thân mà chưa có gói Gia đình thì hiện lời mời mua gói ngay tại ô chọn.
  - Gửi `relative_mode:"auto"` khi đang hỏi cho "Tôi".
  - `need_relative`: hiện "Câu này hỏi về <quan hệ> của anh/chị. Nhập thông tin người ấy để luận theo lá số riêng". Có nút "Thêm thông tin" (giữ câu hỏi) và nút "Hỏi theo lá số của tôi" (gửi lại với `as_self`).
  - `choose_relative`: nút chọn từng người và nút "Hỏi theo lá số của tôi".
  - `need_family_pass`: "Hỏi theo lá số riêng của <tên> cần gói Gia đình". Có nút "Mua gói Gia đình" và nút "Hỏi theo lá số của tôi".
  - Lời đáp cho người thân có dòng đầu "Luận theo lá số của <tên> (<quan hệ>)".
- **Trang mua gói:** thêm hai gói Gia đình.
- **Lịch sử:** hiện nhãn người được hỏi.
- **Kỹ thuật:** mọi lời gọi API mới đi qua server action/route và web-core như hiện có. Tuân thủ catch policy và quy tắc e2e trong CLAUDE.md.

### Tài liệu và kiểm tra
- `docs/system/index.html`: luồng người thân, gói Gia đình, bảng mới, dòng Lịch sử. FAQ trang chủ và trang giá cập nhật gói mới.
- Kiểm tra:
  - unit: `RelativeMention`, chọn lá số, luật quota, `Entitlements` với gói Gia đình;
  - IT identity: relatives API, giới hạn 2, khóa/xóa, consume với `relative_id` (có và không có gói Gia đình), grant `FAMILY_*`;
  - IT reading-tuvi: cột mới;
  - snapshot prompt;
  - e2e web: thêm người thân, xem lá số người thân, hỏi "con trai tôi…" khi chưa có hồ sơ, khi có hồ sơ mà không có gói, và khi có gói;
  - `scripts/smoke-qa.sh` và `scripts/smoke-identity-payment.sh`: mua `FAMILY_MONTH` giả lập rồi hỏi cho người thân.
- Trước khi đổi phạm vi Q&A, grep IT, smoke và e2e theo quy tắc trong CLAUDE.md.

### Chia PR (phát hành theo thứ tự, mỗi PR tương thích ngược)
1. payment-svc + identity-svc: gói Gia đình, bảng và API người thân, consume với `relative_id`, contract.
2. reading-core + reading-tuvi: xem lá số người thân, `relative_id`/`relative_mode`, `RelativeMention`, prompt, lịch sử, quota, contract.
3. web: trang mua gói, tài khoản, lá số, hỏi, lịch sử, e2e.

Docs hệ thống đi cùng từng PR theo luật `system-docs`.

## Để người làm quyết
- Tên class và package.
- Cấu trúc regex của `RelativeMention`.
- Câu chữ chính xác của các frame mới (tiếng Việt, giọng "thầy").
- Bố cục chi tiết của thẻ người thân và ô chọn người.
