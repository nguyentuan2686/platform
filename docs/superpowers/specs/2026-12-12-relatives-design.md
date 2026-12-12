# Tử vi: hỏi cho người thân (thiết kế)

Ngày: 2026-12-12. Tuấn chọn hướng trong chat ("bỏ tiền mua gói thì hỏi được cho người khác, tối đa 2 người, tổng 3, có quan hệ, chưa có thông tin thì yêu cầu nhập, có thì luận") và đã duyệt đề xuất chi tiết.

## Ý định và lý do
Người dùng tử vi thường hỏi cho con, cháu, vợ/chồng, cha mẹ. Hôm nay mỗi tài khoản chỉ có một lá số và câu "con trai tôi bao giờ lấy vợ" được luận qua cung Tử Tức của chính người hỏi. Tuấn muốn người đã trả tiền được lưu thêm lá số người thân và hỏi theo lá số thật của người đó. Đây cũng là lý do để mua gói.

## Mục tiêu
- Tài khoản đã mua gói có thêm tối đa 2 hồ sơ người thân, mỗi hồ sơ có quan hệ và tên gọi. Tổng là 3 lá số, tính cả "Tôi".
- Khi hỏi, người dùng chọn hỏi cho ai. Nếu câu hỏi nhắc đến một người thân ("con trai tôi…") thì hệ thống tự chọn hồ sơ có quan hệ đó.
- Câu hỏi nhắc đến người thân mà chưa có hồ sơ thì hệ thống không luận, mà yêu cầu nhập thông tin (không bị trừ lượt).
- Lời luận dựa trên lá số của người được hỏi, nhưng vẫn nói với người hỏi.
- Lịch sử ghi rõ mỗi câu hỏi được hỏi cho ai.

## Không làm
- Site chiêm tinh (astro), khách chưa đăng nhập, và mục xem số SIM/biển số theo lá số người thân.
- Luận đồng thời hai lá số (hợp tuổi, so đôi).
- Chia sẻ hồ sơ người thân giữa các tài khoản.
- Lượt miễn phí cho người thân.

## Điều không được xảy ra (anti-goals)
- Người chưa mua gói lách được để hỏi miễn phí cho người khác.
- Câu hỏi về người thân bị luận nhầm theo lá số của người hỏi mà không nói rõ.
- Ngày giờ sinh người thân lộ ra log, URL hoặc trang quản trị.

## Các hướng đã cân nhắc
1. **Bảng `relative_profile` riêng trong identity-svc (đã chọn).** Hồ sơ chính (`chart_profile`, unique theo account) và quy tắc khóa giữ nguyên, nên rủi ro thấp. Chỉ thêm API `/me/relatives`.
2. **Bỏ unique của `chart_profile` để một bảng chứa nhiều hồ sơ.** Gọn hơn về dữ liệu, nhưng phải sửa mọi chỗ đang ngầm hiểu "một hồ sơ": merge khách, xem số, astro, chia sẻ, admin. Rủi ro hồi quy cao.
3. **Lưu người thân ngay trong reading-tuvi.** Tránh sửa identity-svc, nhưng đặt dữ liệu ngày sinh (đã mã hóa) ở hai nơi, trái với nguyên tắc identity giữ hồ sơ.

## Thiết kế

### Dữ liệu (identity-svc)
- **Migration mới** (số tiếp theo sau migration của PR Find Anything; #142 đã chiếm V12, nên dùng V13 hoặc số kế tiếp khi rebase).
  - Bảng `relative_profile(id uuid pk, account_id uuid not null references account(id) on delete cascade, relation text not null check in (...), label text not null check 1..40 ký tự, birth_enc bytea not null, key_id smallint not null, calendar text not null check in ('VN','CN'), birth_locked_at timestamptz null, created_at, updated_at)`.
  - Index `(account_id)`.
  - Mã hóa ngày sinh giống `chart_profile`.
- **Quan hệ (enum):** `con_trai, con_gai, vo, chong, bo, me, anh, chi, em_trai, em_gai, chau, khac`. Nhãn tiếng Việt nằm ở web.
- **Tối đa 2 người thân mỗi tài khoản:** kiểm tra trong use case, trong cùng transaction với `select … for update` trên account. Vượt quá thì trả 409 `relatives_full`.
- **Điều kiện mở (feature `relatives`):** tài khoản có ít nhất một dòng `credit_ledger` với `reason='purchase'` hoặc có bất kỳ dòng `pass` nào, kể cả gói đã hết hạn. Mở rồi thì mở mãi.
  - `GET /me/entitlements` thêm `relatives` vào `features[]` khi đủ điều kiện.
  - Admin luôn có feature này.
  - Khách (guest) không bao giờ có.
- **Khóa ngày giờ sinh:** `birth_locked_at` của người thân được đặt ở lần trừ lượt đầu tiên cho người đó. Sau đó sửa ngày giờ sinh thì trả 409 `profile_locked`; sửa tên gọi và quan hệ vẫn được.
- **Xóa người thân (Tuấn chọn ngày 2026-12-12):**
  - Người thân chưa khóa thì sửa và xóa tự do.
  - Người thân đã khóa (đã có câu hỏi trả phí) thì giữ vĩnh viễn: `DELETE` trả 409 `relative_locked`, web ẩn nút xóa và ghi "Đã khóa sau câu hỏi đầu tiên". Vì vậy "tối đa 2 người" nghĩa là 2 người trong suốt đời tài khoản, tính từ khi đã hỏi.
  - Sau khi khóa vẫn sửa được tên gọi, nhưng không đổi được quan hệ.
  - Nhập nhầm người thì admin xử lý thủ công. Việc này ngoài phạm vi, hiện chưa có công cụ.
- Xóa tài khoản thì xóa luôn người thân (cascade). Hồ sơ người thân không vào trang share và không vào admin, trừ số lượng tổng.

### API identity-svc (cập nhật `contracts/openapi/identity-svc.yaml`)
- `GET /me/relatives`: trả `[{id, relation, label, birth, calendar, locked}]` (chỉ bearer của tài khoản, site tuvi).
- `POST /me/relatives`: tạo người thân. Trả 403 `relatives_locked` khi chưa có feature, 409 `relatives_full` khi đã đủ 2.
- `PUT /me/relatives/{id}`: sửa. Trả 409 `profile_locked` nếu đổi ngày giờ sinh sau khi đã khóa.
- `DELETE /me/relatives/{id}`: xóa.
- `GET /me/relatives/{id}`: dùng cho reading-tuvi. Trả 404 nếu id không thuộc tài khoản của bearer.
- `POST /internal/credits/consume` thêm trường tùy chọn `relative_id`. Khi có, identity kiểm tra người thân thuộc tài khoản và khóa ngày sinh của người thân thay vì của tài khoản.

### Q&A (reading-core + reading-tuvi)
- **Request:** `POST /qa/readings` thêm `relative_id` (tùy chọn) và `as_self` (tùy chọn, mặc định false). Cập nhật `contracts/openapi/reading-tuvi.yaml`.
- **Chọn lá số** (trong `TuviQaPlugin.prepare`):
  1. Có `relative_id`: lấy hồ sơ qua `GET /me/relatives/{id}`. Nếu không có feature `relatives` thì trả 403.
  2. Không có `relative_id` và `as_self=false`: chạy `RelativeMention` trên câu hỏi để tìm quan hệ người hỏi nhắc tới (con trai, con gái, vợ, chồng, bố/ba/cha, mẹ/má, anh trai, chị gái, em trai, em gái, cháu), kèm sở hữu như "tôi/mình/em/con/nhà tôi" hoặc đứng đầu câu.
     - Đúng một người thân có quan hệ đó: dùng hồ sơ ấy.
     - Nhiều người thân cùng quan hệ: kết quả `choose_relative` kèm danh sách `{id,label}`. Không luận, không trừ lượt.
     - Không có người thân nào nhưng tài khoản đã có feature: kết quả `need_relative` kèm `relation`. Không luận, không trừ lượt.
     - Chưa có feature: luận như hôm nay (qua cung của người hỏi). Lời đáp kèm một dòng frame mới `qa_relative_upsell` ("Muốn luận theo lá số riêng của <quan hệ>, con mua gói rồi thêm thông tin người ấy").
  3. `as_self=true`: luận như hôm nay, không phát hiện người thân. Dùng khi người dùng bấm "Hỏi theo lá số của tôi".
- `choose_relative` và `need_relative` là kết quả không trừ lượt, cùng dạng với các kết quả Busy/từ chối hiện có. Chúng không lưu thành reading tính lượt.
- **Lượt hỏi:** đọc cho người thân luôn ở chế độ trả phí (credit hoặc pass). Chọn miễn phí kèm `relative_id` thì trả 409 `free_self_only`.
- **Prompt:** lá số trong khối "LÁ SỐ" là của người được hỏi. Thêm khối "NGƯỜI ĐƯỢC HỎI: <quan hệ> của người hỏi, tên gọi <label>, <nam/nữ>, <tuổi âm>" và luật xưng hô: vẫn gọi người hỏi là "con", nói về người được hỏi bằng tên gọi hoặc quan hệ ("con trai Minh của con"). Tăng `PROMPT_VERSION` lên 14. Khóa cache lời đáp đã gồm chart hash và thêm quan hệ.
- **Lịch sử:** migration reading-tuvi `V12__qa_relative.sql` thêm vào `qa_reading` hai cột `relative_id uuid null` và `relative_label text null`, cùng `relation text null` (lưu lại tại thời điểm hỏi).
  - Follow-up giữ đúng người của reading gốc.
  - Đếm lượt miễn phí chỉ tính reading có `relative_id is null`.
  - API lịch sử trả về `relative {label, relation}`.
- Các luật hiện có (scope, refuse, trần 30 câu bị từ chối mỗi ngày, repeat) áp dụng như cũ.

### Web (services/web)
- **Trang tài khoản**, mục "Người thân":
  - Chưa có feature: một thẻ giới thiệu kèm nút sang trang mua gói.
  - Có feature: tối đa 2 thẻ (quan hệ, tên gọi, ngày giờ sinh, nút sửa/xóa) và nút "Thêm người thân". Form dùng lại form ngày sinh hiện có, thêm ô chọn quan hệ và ô tên gọi.
  - Thông tin đã khóa thì ẩn phần sửa ngày giờ sinh.
- **Trang hỏi:**
  - Có feature: có ô chọn "Hỏi cho: Tôi / <tên> (<quan hệ>) / …".
  - Nhận `need_relative`: hiện "Câu này hỏi về <quan hệ> của anh/chị. Nhập thông tin người ấy để luận theo lá số riêng" với nút "Thêm thông tin" (sang form, giữ câu hỏi) và nút "Hỏi theo lá số của tôi" (gửi lại với `as_self`).
  - Nhận `choose_relative`: hiện nút chọn từng người.
  - Lời đáp cho người thân có dòng đầu "Luận theo lá số của <tên> (<quan hệ>)".
- Lịch sử hỏi hiện nhãn người được hỏi.
- Mọi gọi API mới đi qua server action/route và web-core như hiện có. Tuân thủ catch policy và quy tắc e2e trong CLAUDE.md.

### Tài liệu và kiểm tra
- `docs/system/index.html`: luồng hỏi cho người thân, bảng mới, và dòng Lịch sử.
- Kiểm tra trên các tầng:
  - unit: `RelativeMention`, chọn lá số, luật quota;
  - IT: identity relatives API và giới hạn 2, consume với `relative_id`, `qa_reading` cột mới;
  - snapshot prompt;
  - e2e web: thêm người thân, hỏi "con trai tôi…" khi chưa có và khi đã có;
  - `scripts/smoke-qa.sh`: thêm một bước hỏi cho người thân sau khi mua gói giả lập.
- Trước khi đổi phạm vi Q&A, grep IT, smoke và e2e theo quy tắc trong CLAUDE.md.

### Chia PR
1. identity-svc: bảng, API, feature, consume với `relative_id`, contract.
2. reading-core + reading-tuvi: tham số, `RelativeMention`, prompt, lịch sử, quota, contract.
3. web: trang tài khoản, trang hỏi, lịch sử, e2e.
4. Docs hệ thống đi cùng từng PR theo luật `system-docs`.

## Để người làm quyết
Tên class và package, cấu trúc regex của `RelativeMention`, câu chữ chính xác của các frame mới (tiếng Việt, giọng "thầy"), bố cục chi tiết của thẻ người thân.

## Quyết định sau vòng đọc của người làm (Claude quyết, Tuấn xem lại khi đọc)
- **Giới tính:** người thân có giới tính như hồ sơ chính (nằm trong dữ liệu sinh đã mã hóa). Form tự điền theo quan hệ: con_trai, chong, bo, anh, em_trai là nam; con_gai, vo, me, chi, em_gai là nữ. Hai quan hệ chau và khac thì người dùng tự chọn. Quan hệ và giới tính mâu thuẫn thì trả 400 `relation_gender_mismatch`.
- **Nhận diện quan hệ:** bắt buộc có từ sở hữu sau quan hệ: "tôi, mình, em, con, tớ, của tôi/em/con, nhà tôi/em". Ví dụ "con trai em", "chồng tôi", "mẹ con". Riêng "vợ/chồng" không tính khi đứng sau "lấy, có, cưới, tìm, kiếm", hoặc khi có "tương lai" (đó là câu hỏi hôn nhân của chính người hỏi). Một từ đứng một mình ("chồng", "con") không bao giờ đủ.
- **Nút thoát:** `choose_relative` và `need_relative` đều có nút "Hỏi theo lá số của tôi" (gửi `as_self`).
- **Follow-up:** không chạy nhận diện, luôn ở lại với người của câu hỏi gốc, không bao giờ trả `choose_relative` hay `need_relative`.
- **Điều kiện mở:** tính từ dữ liệu: có dòng `purchase` hoặc dòng `pass`, kể cả khi đã hoàn tiền hay reversal. Như vậy không bao giờ mất. `GET /me/relatives/{id}` không kiểm tra feature (đã có hồ sơ thì luôn đọc được). Chỉ `POST` kiểm tra.
- **Thanh toán:** đi đường consume hiện có (pass trước, rồi credit). Hết lượt thì hiện giống hôm nay.
- **Cache lời đáp:** khóa cache thêm `relative_id` (nhãn khác nhau thì lời đáp khác nhau).
- **Thứ tự phát hành:** PR1 rồi PR2 rồi PR3, mỗi PR tương thích ngược. reading-tuvi chỉ nhận diện quan hệ khi request có `relative_mode: "auto"`, trường này chỉ web mới (PR3) gửi. Vì vậy web cũ không bao giờ nhận kết quả lạ. Ngoài ra, không có feature thì kết quả giữ nguyên như hôm nay.
- **Site:** `/me/relatives*` trên site astro trả 404, và `relatives` chỉ có trong `features[]` của site tuvi.
