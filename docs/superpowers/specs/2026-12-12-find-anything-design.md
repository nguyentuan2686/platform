# Find Anything — Design (MVP)

- Ngày: 2026-12-12 · Trạng thái: **Đã duyệt** (Tuấn, 2026-12-12) · Owner: Tuấn · Builder: Claude
- Sản phẩm mới, chạy trên nền tảng sẵn có (identity-svc, k8s, CI/CD). Không dính đến sản phẩm tử vi/chiêm tinh ngoài việc dùng chung hạ tầng.
- Tên "Find Anything" là tên tạm. Tên thương hiệu và tên miền do Tuấn chốt sau (§10). Trong repo, tên miền chỉ là giá trị cấu hình.

## 1. Mục đích & lý do

Một cộng đồng **miễn phí** giúp người ta **tìm thấy nhau theo điểm chung**:

1. **Đồ thất lạc**: người mất và người nhặt cùng đăng, hệ thống tự ghép và báo cho cả hai.
2. **Vật nuôi**: như trên, cho chó, mèo và các vật nuôi khác.
3. **Cùng mục đích**: tìm bạn đi du lịch, bạn học, kèo hoạt động (đá bóng, cầu lông, chạy bộ…).
4. **Ở ghép**: tìm người ở cùng hợp nhau (cùng trường, cùng quê, cùng giới tính, sạch sẽ…).

**Điểm khác các nhóm Facebook/Zalo** (lời Tuấn: "fb nó cũng k tự match, ta tự match được"):
- Hệ thống **tự ghép** theo trường bắt buộc và từ khóa, rồi báo cho hai bên. Người dùng không phải tự lướt.
- Mỗi kết quả khớp có **điểm và lý do**.
- Giấy tờ (CCCD…) được **so khớp kín**: không ai thấy ảnh hay số giấy tờ. Hiện nay người nhặt hay đăng ảnh CCCD lên mạng, việc này bị khuyến cáo tránh.

Mảng đồ thất lạc ít khi khiến người dùng quay lại, nên ba mảng còn lại có nhiệm vụ giữ chân họ.

**Kinh phí duy trì:** quảng cáo banner và video, cộng trang **"Cảm ơn"** hiện mã QR của Tuấn để mọi người donate. App không thu phí bất kỳ chức năng nào.

**Thành công nghĩa là:** chi phí chạy thấp (dùng chung host prod). Chỉ số chính là **tỷ lệ bài được ghép trong 7 ngày** và số người quay lại hằng tuần ở mảng cùng mục đích và ở ghép.

## 2. Goals / Non-goals / Anti-goals

**Goals (MVP)**
- G1. Đăng tin cho 4 mảng. Mỗi mảng có **trường bắt buộc** (dùng để ghép) và **trường phụ** (dùng để cộng điểm) (§5).
- G2. Hệ thống tự ghép khi có tin mới hoặc tin được sửa. Kết quả có điểm 0–100 và danh sách lý do (§6).
- G3. Địa điểm gồm 34 tỉnh mới **và** 63 tỉnh cũ, phường/xã, địa danh và ghim bản đồ tùy chọn (§5.1).
- G4. Có sẵn từ điển từ khóa: loại đồ, loại địa danh, loài/giống, màu, chủ đề, môn học, kèm từ đồng nghĩa có dấu và không dấu (§6.1).
- G5. Giấy tờ được so khớp bằng mã băm có khóa bí mật. Số giấy tờ không bao giờ lưu dạng rõ, không ghi log, không hiển thị (§6.4).
- G6. Khi khớp: thông báo trong app, thông báo đẩy (Web Push) và email (người dùng tắt được). Sau đó hai bên **nhắn tin trong app** (chữ và ảnh). Số điện thoại chỉ hiện khi **cả hai** bấm đồng ý chia sẻ.
- G7. Chống lừa đảo:
  - **luôn có** cảnh báo "Không chuyển tiền cọc, phí ship trước hay bất kỳ khoản nào để nhận lại đồ/vật nuôi; không gửi mã OTP" ở trang chi tiết tin, trang khớp và đầu mỗi cuộc chat;
  - nút báo cáo và chặn;
  - trang admin xử lý báo cáo.
- G8. Quảng cáo: banner, video chen giữa (giới hạn tần suất) và video nhận thưởng "đẩy tin lên đầu 24 giờ". Tất cả tắt mặc định và bật bằng cấu hình (§8).
- G9. Trang "Cảm ơn" hiện mã QR donate của Tuấn. Ảnh QR lấy từ cấu hình, không commit vào repo (§8.3).
- G10. Web PWA: cài được vào màn hình chính, hợp điện thoại, link mỗi tin chia sẻ được lên Facebook/Zalo (có ảnh xem trước).
- G11. Giao diện **đơn giản**: trang chủ 4 nút lớn theo 4 mảng, đăng tin theo 2 bước (bắt buộc rồi đến phụ).

**Non-goals (MVP)**
- Tìm người cũ (bạn học lớp 1A…). Để sau: chỉ là một ô tìm theo trường, lớp và vị trí, so từ khóa.
- App native trên các kho ứng dụng. Giai đoạn sau sẽ bọc web thành app Android để dùng AdMob.
- Tìm nhân chứng hoặc camera (Tuấn đã bỏ).
- Ghép xe, mua hộ, hẹn hò.
- Thu phí, thanh toán, thưởng tiền giữa người dùng.
- Đa ngôn ngữ (chỉ tiếng Việt). Danh sách phường/xã đầy đủ (MVP nhập tự do, §5.1).
- Xác thực số điện thoại bằng OTP. Đây là điều kiện **trước khi mở công khai** theo Nghị định 147/2024 (§10), không thuộc bản thử nghiệm kín.

**Anti-goals**
- Lộ số giấy tờ, ảnh giấy tờ, số điện thoại hoặc vị trí chính xác của người dùng cho người khác.
- Ảnh tải lên còn giữ EXIF GPS.
- Chức năng biến thành công cụ **truy tìm một người cụ thể** (tìm theo tên hoặc ảnh khuôn mặt người). Không có tìm người theo ảnh mặt.
- Quảng cáo chen vào lúc người dùng đang gấp: trong form đăng tin, trong chat, hoặc ngay khi vừa bấm đăng tin mất.
- Làm chậm hay hỏng các sản phẩm đang chạy trên cùng host prod.

## 3. Ràng buộc

- Chạy chung host prod (12 GB) với tử vi và chiêm tinh. Phần mới thêm khoảng: find-svc ~512 MB, web-find ~250 MB, image-embed-svc ≤ 512 MB (§7), cộng một database `find` trên Postgres có sẵn.
- Máy dev yếu: các bước kiểm chứng nặng chạy trên CI. Máy dev không chạy kind.
- Dùng đúng quy ước repo (CLAUDE.md): Java 21 hexagonal, Flyway, log JSON, Problem Details, sự kiện qua outbox + Kafka, image `sha-<commit>` đa kiến trúc.
- Postgres 17 có sẵn `pg_trgm` và `unaccent` (contrib). **Không** dùng pgvector: so ảnh chỉ làm trên ≤ 20 ứng viên, tính trong ứng dụng.
- Luật Bảo vệ dữ liệu cá nhân 91/2025 và Nghị định 356/2025:
  - xin đồng ý khi đăng ký;
  - có trang chính sách quyền riêng tư;
  - người dùng xóa được tài khoản cùng toàn bộ tin và ảnh của mình.

## 4. Kiến trúc (Claude's call)

```
web-find (Next.js PWA, :3003)  ── BFF /api/* cùng origin ──┐
   ├─► identity-svc   (thêm Site FIND = "find": tài khoản, phiên riêng)
   └─► find-svc       (Java, :8088, DB `find`)
          ├─ tin đăng, từ điển, địa điểm, so khớp, chat, báo cáo, thông báo
          ├─ outbox → Kafka `find.match-found`, `find.message-sent`
          ├─► image-embed-svc (Rust, :8089, stateless): ảnh → vector
          └─ gửi email (SMTP như identity) + Web Push (VAPID)
```

- **identity-svc:** thêm `Site.FIND("find")`, đi theo đúng cách đã làm cho `astro`. Tài khoản, phiên và email ở site `find` tách khỏi tử vi và chiêm tinh. Đăng nhập bằng email magic link, mật khẩu và Google. Admin dùng cơ chế admin sẵn có, mở rộng theo site.
- **find-svc:** service Java mới, tạo bằng `scripts/new-service.sh --lang java --name find-svc --port 8088` rồi thêm DB, Kafka và secrets theo skill `new-service`. Chứa toàn bộ nghiệp vụ. Phần nghiệp vụ so khớp nằm trong `domain` (không phụ thuộc Spring), kiểm thử bằng bộ ca golden.
- **web-find:** app Next.js mới (`services/web-find`), theo mẫu `web-astro`: BFF cùng origin, cookie riêng theo site, gửi `X-Site: find`. Có PWA manifest và service worker (cài vào màn hình chính, Web Push).
- **image-embed-svc:** service Rust stateless. Nhận ảnh, trả vector đặc trưng (mô hình kiểu CLIP lượng tử hóa, chạy CPU, giấy phép MIT/Apache, qua được `cargo deny`). Tách khỏi find-svc để cô lập bộ nhớ và lỗi. Làm ở mốc cuối (M6). Nếu service này không chạy, so khớp vẫn hoạt động, chỉ thiếu phần ảnh.
- **Ảnh tin đăng:**
  - lưu trong Postgres (bytea) sau khi xử lý: xoay theo EXIF, **xóa toàn bộ EXIF**, thu nhỏ còn cạnh dài ≤ 1280 px, nén JPEG/WebP ≤ 300 KB, mỗi tin tối đa 4 ảnh;
  - đi qua cổng `ImageStore`, để sau chuyển sang object storage (R2/S3) mà không sửa nghiệp vụ;
  - lý do: không thêm hạ tầng, và nằm sẵn trong backup Postgres hiện có.
- **Ảnh giấy tờ:** không cho tải lên ở tin giấy tờ. Chỉ nhập số (và tùy chọn họ tên) để so khớp kín.

## 5. Mô hình dữ liệu tin đăng

Trường chung của mọi tin:
- `id`, `owner_account_id`, `domain` (LOST_ITEM | PET | PURPOSE | ROOMMATE), `side` (xem từng mảng);
- tiêu đề (tùy chọn, sinh tự động nếu bỏ trống), mô tả;
- địa điểm (§5.1);
- `status` (OPEN | RESOLVED | EXPIRED | HIDDEN), `expires_at`, `boosted_until`;
- `created_at` / `updated_at`.

Mỗi mảng có phần thuộc tính riêng: cột riêng cho trường dùng để lọc, `jsonb` cho trường phụ.

| Mảng | `side` | Bắt buộc (lọc cứng) | Phụ (cộng điểm) | Hạn tin |
|---|---|---|---|---|
| Đồ thất lạc | LOST / FOUND | loại đồ (từ điển), tỉnh, ngày mất/nhặt | mô tả, màu, chất liệu, thương hiệu, địa danh, phường/xã, ghim, ảnh (≤4), số giấy tờ + họ tên (chỉ với loại giấy tờ, băm kín) | 30 ngày, gia hạn được |
| Vật nuôi | LOST / FOUND | loài, tỉnh, ngày | giống, màu lông, đặc điểm, vòng cổ/chip, tên gọi, địa danh, phường/xã, ghim, ảnh (≤4) | 30 ngày, gia hạn được |
| Cùng mục đích | SEEK (đối xứng) | chủ đề (du lịch / học / hoạt động + chủ đề con), tỉnh (nơi đến hoặc nơi học/chơi), khoảng ngày | số người cần, giới tính muốn đi cùng, độ tuổi, trình độ, chi phí dự kiến, phương tiện, môn học/lớp, ghi chú | hết hạn sau ngày kết thúc |
| Ở ghép | SEEK (đối xứng) + cờ `has_room` | tỉnh, khu vực muốn ở (nhiều phường/xã hoặc ghim + bán kính), giới tính muốn ở cùng, ngân sách (khoảng), thời điểm vào ở | giới tính của mình, trường, quê (tỉnh, gồm cả tỉnh cũ), mức sạch sẽ 1–5, giờ giấc (sớm/muộn), hút thuốc (có / không / không chịu được khói), thú cưng (có / không / không chịu được) | 30 ngày, gia hạn được |

### 5.1 Địa điểm

- **Tỉnh/thành:** lưu mã tỉnh mới (34) và **mã tỉnh cũ** (63, có thể để trống). Ô chọn tìm được cả tên mới lẫn tên cũ. Gõ "Vĩnh Phúc" sẽ hiện "Vĩnh Phúc (nay thuộc Phú Thọ)", lưu `province_new = Phú Thọ`, `province_old = Vĩnh Phúc`. Lọc cứng theo tỉnh mới. Trùng tỉnh cũ thì được cộng điểm. Dữ liệu ánh xạ 63 → 34 là tệp dữ liệu trong repo (§6.1), dựa trên Nghị quyết 202/2025/QH15. Builder phải đối chiếu với văn bản gốc.
- **Phường/xã:** MVP nhập tự do, chuẩn hóa để so khớp (không bắt chọn từ danh sách 3.321 đơn vị mới). Danh mục phường/xã chuẩn để sau.
- **Địa danh:** tách tự động từ mô tả và cho nhập riêng, theo **loại địa danh** trong từ điển (trường, đại học, công viên, hồ, chợ, siêu thị, trung tâm thương mại, bến xe, ga, sân bay, bệnh viện, đường, phố, cầu, ngã tư, chung cư, ký túc xá, nhà thờ, chùa, quán cà phê…) cộng với tên riêng. Ví dụ "công viên Thống Nhất", "đường Láng", "ĐH Bách khoa".
- **Ghim bản đồ (tùy chọn):** vĩ độ và kinh độ. Bản đồ dùng MapLibre với nguồn tile miễn phí không cần khóa API. Builder chọn nguồn và ghi rõ điều khoản sử dụng. Có nút "dùng vị trí hiện tại". **Vị trí công khai được làm tròn khoảng 500 m.** Vị trí chính xác chỉ dùng để tính khoảng cách.

## 6. So khớp

### 6.1 Từ điển và chuẩn hóa

- Từ điển là các tệp dữ liệu có phiên bản trong repo (`services/find-svc/src/main/resources/dictionary/*.json` hoặc tương đương). find-svc nạp khi khởi động, web-find dùng cho ô gợi ý. Gồm:
  - loại đồ, nhóm theo nhóm lớn: giấy tờ (CCCD/CMND, bằng lái, thẻ sinh viên, hộ chiếu, thẻ ngân hàng, cà vẹt xe…), ví/túi, chìa khóa, điện thoại, laptop/máy tính bảng, tai nghe, đồng hồ, trang sức, kính, xe máy/xe đạp, ô/mũ, đồ trẻ em, khác;
  - loại địa danh (§5.1); loài và giống vật nuôi; màu; chất liệu; chủ đề du lịch / học (môn, lớp, kỳ thi) / hoạt động; tỉnh mới, tỉnh cũ và ánh xạ.
- Mỗi mục có **mã chuẩn** và danh sách **từ đồng nghĩa** (có dấu, không dấu, viết tắt). Ví dụ `doc.national_id` ← "cccd", "căn cước", "căn cước công dân", "cmnd", "chứng minh"; `wallet` ← "ví", "bóp".
- Chuẩn hóa văn bản: chữ thường, Unicode NFC, bỏ dấu, `đ → d`, bỏ ký tự thừa. Tách từ (đơn và ghép 2–3 âm tiết) rồi đổi sang mã chuẩn nếu có trong từ điển. Từ dừng tiếng Việt bị loại.

### 6.2 Quy trình

1. Khi tin được tạo hoặc sửa phần ảnh hưởng đến so khớp, find-svc chạy **lọc cứng bằng SQL** có chỉ mục, giới hạn 200 ứng viên.
2. Chấm điểm từng ứng viên trong `domain`. Tính hai chiều: điểm của cặp là một, nhưng lý do được hiển thị theo góc nhìn từng bên.
3. Nếu cả hai tin có ảnh và có vector: lấy tối đa 20 ứng viên có điểm cao nhất, cộng hoặc trừ điểm theo độ giống ảnh (§6.5).
4. Lưu cặp vào bảng `match` (duy nhất theo cặp tin), kèm điểm, lý do và trạng thái (NEW | SEEN | DISMISSED | CONFIRMED).
   - ≥ 60 điểm: **khớp cao**, gửi thông báo cho cả hai bên qua outbox và Kafka;
   - 40–59 điểm: **có thể khớp**, chỉ hiện trong danh sách, không gửi thông báo;
   - < 40 điểm: bỏ.
5. Vì so khớp đối xứng, tin đến sau sẽ tìm ra tin đến trước, nên không cần quét định kỳ. Khi tin bị sửa, các cặp chưa xác nhận được tính lại.
6. Tin hết hạn, đã giải quyết hoặc bị ẩn thì không tham gia so khớp.

### 6.3 Công thức (điểm khởi đầu; trọng số nằm trong cấu hình, tinh chỉnh bằng bộ golden)

**Đồ thất lạc / vật nuôi** (LOST ↔ FOUND):
- Lọc cứng:
  - cùng loại đồ (hoặc nằm trong danh sách "loại gần nhau" của từ điển), hoặc cùng loài;
  - cùng tỉnh mới;
  - ngày FOUND nằm trong [ngày LOST − 2 ngày, ngày LOST + 30 ngày];
  - nếu cả hai có ghim thì cách nhau ≤ 20 km.
- Loại đồ / loài: 20 (khớp đúng mã) hoặc 12 (loại gần nhau).
- Địa điểm, tối đa 25:
  - trùng địa danh: 25;
  - không trùng địa danh, tính theo khoảng cách: ≤ 1 km được 20, ≤ 3 km được 15, ≤ 10 km được 8;
  - trùng phường/xã (đã chuẩn hóa): 12;
  - chỉ cùng tỉnh: 3;
  - trùng tỉnh cũ: +2.
- Thời gian, tối đa 10: lệch ≤ 1 ngày được 10, ≤ 3 ngày được 7, ≤ 7 ngày được 4, còn lại 1.
- Đặc điểm, tối đa 20:
  - mỗi đặc điểm trùng (màu, chất liệu, thương hiệu, giống, vòng cổ…) được cộng điểm;
  - **mâu thuẫn rõ** (hai màu khác hẳn nhau, hai giống khác nhau) bị trừ 10.
- Từ khóa, tối đa 25: hệ số Jaccard có trọng số trên tập mã chuẩn và từ còn lại của mô tả, nhân 25.

**Cùng mục đích** (SEEK ↔ SEEK):
- Lọc cứng:
  - cùng chủ đề chính;
  - cùng tỉnh;
  - khoảng ngày giao nhau ≥ 1 ngày (hoạt động: cùng ngày ± 1);
  - ràng buộc hai chiều thỏa (giới tính muốn đi cùng, độ tuổi nếu có).
- Điểm:
  - tỷ lệ trùng ngày: 30;
  - chủ đề con hoặc từ khóa trùng: 30;
  - trình độ / chi phí / phương tiện gần nhau: 25;
  - số người phù hợp: 15.

**Ở ghép** (SEEK ↔ SEEK):
- Lọc cứng:
  - cùng tỉnh;
  - khu vực giao nhau (trùng phường/xã, hoặc ghim nằm trong bán kính của nhau);
  - giới tính tương thích hai chiều;
  - khoảng ngân sách giao nhau;
  - thời điểm vào ở lệch ≤ 30 ngày;
  - không vi phạm "không chịu được khói" hay "không chịu được thú cưng";
  - nếu cả hai đều `has_room = true` thì không ghép.
- Điểm:
  - khu vực: 25;
  - ngân sách: 15;
  - thời điểm: 10;
  - cùng trường: 15;
  - cùng quê (theo tỉnh cũ, nếu không có thì theo tỉnh mới): 10;
  - mức sạch sẽ lệch ≤ 1: 10;
  - giờ giấc giống nhau: 10;
  - hút thuốc / thú cưng hợp nhau: 5.

Lý do hiển thị là các câu ngắn sinh từ những thành phần được cộng điểm. Ví dụ: "Cùng công viên Thống Nhất · lệch 1 ngày · cùng màu đen · ảnh giống 72%".

### 6.4 Giấy tờ: so khớp kín

- Khi đăng tin giấy tờ (mất hoặc nhặt), người dùng nhập loại giấy tờ và số, có thể thêm họ tên.
- find-svc lưu `HMAC-SHA256(FIND_DOC_PEPPER, loại + ":" + số đã chuẩn hóa)`, và tương tự cho họ tên đã chuẩn hóa (bỏ dấu, chữ thường). `FIND_DOC_PEPPER` là secret, niêm phong bằng Sealed Secrets.
- Số và tên dạng rõ không được lưu, không ghi log, không gửi trong sự kiện.
- Trùng mã băm số giấy tờ (cùng loại) thì điểm = 100, gửi thông báo ngay. Bỏ qua lọc tỉnh và thời gian, vì giấy tờ có thể bị mất ở nơi xa.
- Chỉ trùng mã băm họ tên (cùng loại giấy tờ, cùng tỉnh) thì được +20 vào công thức đồ thất lạc, không tự đạt 100 điểm.
- Trang công khai của tin giấy tờ chỉ hiện: loại giấy tờ, khu vực và ngày. Không có số, không có tên, không có ảnh.

### 6.5 Ảnh

- Ảnh đã xử lý được gửi bất đồng bộ đến image-embed-svc. Vector được lưu kèm ảnh.
- Độ giống của cặp tin là cosine lớn nhất giữa các cặp ảnh.
- Điều chỉnh: `điểm cuối = điểm + round(20 × (độ giống − ngưỡng) / (1 − ngưỡng))`, giới hạn trong [−10, +20]. Ngưỡng ban đầu 0,75, nằm trong cấu hình. Lý do hiển thị có thêm "ảnh giống x%".
- Chỉ áp dụng cho đồ thất lạc và vật nuôi. Không bao giờ so ảnh khuôn mặt người (anti-goal).

## 7. Thông báo, chat, an toàn

- **Thông báo:** bảng `notification` trong find-svc (khớp mới, tin nhắn mới, tin sắp hết hạn).
  - **Web Push** (VAPID, secret) gửi đến các thiết bị đã đăng ký.
  - **Email** cho khớp cao, tối đa 1 email mỗi tin mỗi ngày, tắt được trong cài đặt. Email người nhận lấy từ identity-svc qua API nội bộ.
- **Chat:** mở được khi có một cặp khớp, hoặc khi bấm "Liên hệ" trên tin của người khác.
  - Chỉ có chữ và ảnh (ảnh xử lý như §4).
  - Web lấy tin nhắn mới bằng polling khoảng 5–10 giây khi đang mở chat. Không làm WebSocket ở MVP.
  - Đầu mỗi cuộc chat luôn có cảnh báo lừa đảo.
  - Nút "Chia sẻ số điện thoại": chỉ hiện số khi **cả hai** đã bấm.
- **Báo cáo / chặn:**
  - Báo cáo tin hoặc người dùng, chọn lý do.
  - Tin bị ≥ 3 tài khoản khác nhau báo cáo sẽ tự ẩn, chờ admin xử lý.
  - Đã chặn thì không ghép, không nhắn được với nhau.
  - Trang admin: danh sách báo cáo, ẩn hoặc khôi phục tin, khóa tài khoản ở site `find`.
- **Giới hạn tần suất:** mỗi tài khoản tối đa 5 tin/ngày, 100 tin nhắn/giờ, 30 báo cáo/ngày. Vượt thì trả 429 kèm Problem Details.
- **Kiểm tra tự động** nội dung tin và tin nhắn có dấu hiệu lừa đảo (yêu cầu chuyển khoản, "phí", "cọc", số tài khoản): chỉ hiện cảnh báo nổi bật cho người nhận, không chặn.

## 8. Quảng cáo và donate

### 8.1 Vị trí quảng cáo
- **Banner:** cuối danh sách tin, cuối trang chi tiết tin, trang chủ (dưới 4 nút).
- **Không bao giờ có quảng cáo** trong form đăng tin, trong chat, ở màn hình xác nhận vừa đăng tin mất, và ở trang Cảm ơn.
- **Video chen giữa:** chỉ khi chuyển trang trong danh sách tin. Tối đa 1 lần mỗi 5 phút mỗi thiết bị, không hiện trong 2 phút đầu phiên.
- **Video nhận thưởng "Đẩy tin 24 giờ":** người đăng xem hết video thì tin được ưu tiên đầu danh sách và mở rộng bán kính gợi ý trong 24 giờ. Mỗi tin 1 lần/ngày. Thứ tự danh sách: tin đang được đẩy, rồi mới nhất. Đẩy tin không thay đổi điểm khớp.

### 8.2 Nhà cung cấp
- Một component `AdSlot` / `RewardedAd` với các bộ chuyển đổi. Cấu hình: `ADS_PROVIDER=none|adsense|gam`, mã client và mã slot qua env.
- Mặc định `none`: không tải script quảng cáo nào và ẩn nút đẩy tin.
- Banner dùng AdSense. Video chen giữa và video nhận thưởng trên web dùng Google Ad Manager (GPT rewarded / interstitial), chỉ bật khi Tuấn đã có tài khoản và mã slot.
- Phục vụ `ads.txt` từ cấu hình.
- Xác minh lượt xem nhận thưởng: web gọi BFF sau sự kiện "granted" của SDK. find-svc ghi nhận theo tin và ngày.
- Thu nhập từ video trên web thấp hơn app. Bọc app Android với AdMob là việc của giai đoạn sau.

### 8.3 Trang "Cảm ơn"
- Trang `/cam-on`: lời cảm ơn, ảnh QR donate và tên người nhận do Tuấn cấu hình (`DONATE_QR_URL` hoặc tệp gắn qua ConfigMap, `DONATE_NOTE`).
- Không commit ảnh QR hay số tài khoản vào repo.
- Link "Cảm ơn" có ở chân trang và ở màn hình "Đã tìm thấy", khi người dùng đánh dấu tin là đã giải quyết.

## 9. Giao diện (đơn giản, hợp điện thoại trước)

```
┌───────────────────────────┐
│ Find Anything      [🔔][👤]│
│ ┌──────────┐ ┌──────────┐ │
│ │ 🔑 Đồ     │ │ 🐾 Vật   │ │
│ │ thất lạc │ │ nuôi     │ │
│ └──────────┘ └──────────┘ │
│ ┌──────────┐ ┌──────────┐ │
│ │ 🎒 Cùng   │ │ 🏠 Ở ghép │ │
│ │ mục đích │ │          │ │
│ └──────────┘ └──────────┘ │
│ Tin gần bạn (tỉnh đã chọn)│
│ ...                       │
│ [ banner ]                │
└───────────────────────────┘
```

- **Trang chủ:** 4 nút mảng, chọn tỉnh, danh sách tin gần đây.
- **Mỗi mảng:** danh sách và bộ lọc (tỉnh, loại, ngày), nút "Đăng tin".
- **Đăng tin:** bước 1 là trường bắt buộc (có gợi ý từ từ điển), bước 2 là trường phụ và ảnh (có thể bỏ qua). Xong thì hiện ngay các khớp đã tìm thấy.
- **Chi tiết tin:** công khai, có ảnh xem trước khi chia sẻ (Open Graph), cảnh báo lừa đảo, nút Liên hệ / Báo cáo / Chia sẻ.
- **Của tôi:** tin của tôi (sửa, gia hạn, đánh dấu đã tìm thấy, xóa, đẩy tin), khớp (điểm và lý do; xác nhận / bỏ qua), tin nhắn, thông báo, cài đặt (email, đẩy), xóa tài khoản.
- **Cảm ơn**, Chính sách quyền riêng tư, Điều khoản (bản ngắn), trang admin.
- SEO: trang tin công khai được lập chỉ mục, trừ tin giấy tờ. Bản xem trước mặc định tắt lập chỉ mục (như web-astro).

## 10. Việc của Tuấn (không chặn việc build)

1. Tên thương hiệu và tên miền. Trong repo chỉ là cấu hình `FIND_DOMAIN`.
2. Ảnh QR donate và dòng tên người nhận.
3. Tài khoản AdSense / Google Ad Manager và mã slot. Cần tên miền đã chạy và có nội dung để Google duyệt.
4. **Trước khi mở công khai:**
   - nhà cung cấp OTP (SMS hoặc Zalo ZNS) để xác thực số điện thoại theo Nghị định 147/2024;
   - đăng ký kinh doanh và thủ tục mạng xã hội (hỏi luật sư);
   - Claude sẽ làm phần OTP thành một mốc riêng khi có nhà cung cấp.
5. Khi có tên miền: Claude chạy bước `new-service.sh --prod` và thêm vào CD.

## 11. Các mốc (mỗi mốc là một hoặc vài PR, CI xanh thì merge)

- **M1 – Nền:**
  - `Site.FIND` trong identity-svc;
  - scaffold find-svc (DB, Flyway, từ điển, dữ liệu tỉnh 63/34);
  - đăng, sửa, xem, xóa tin cho 4 mảng, kèm ảnh;
  - web-find: đăng nhập, trang chủ, danh sách, đăng tin, chi tiết tin;
  - compose profile `find`, k8s base và overlay e2e.
- **M2 – So khớp:** chuẩn hóa, lọc cứng, chấm điểm 3 công thức, giấy tờ băm kín, bảng match, trang "Khớp", bộ ca golden.
- **M3 – Liên hệ và an toàn:** chat, chia sẻ số điện thoại khi hai bên đồng ý, báo cáo, chặn, admin, giới hạn tần suất, cảnh báo lừa đảo.
- **M4 – Thông báo:** trong app, Web Push (PWA), email.
- **M5 – Kinh phí:** quảng cáo (tắt mặc định), đẩy tin bằng video nhận thưởng, trang Cảm ơn.
- **M6 – Ảnh:** image-embed-svc, điều chỉnh điểm theo ảnh.
- **M7 – Prod:** khi có tên miền (§10.5). OTP khi có nhà cung cấp (§10.4).

## 12. Approaches đã cân nhắc

| Cách | Được | Mất | Chọn |
|---|---|---|---|
| **Web PWA Next.js** trên stack sẵn có | Nhanh nhất; link tin chia sẻ được vào nhóm Facebook/Zalo (nguồn người dùng chính); có SEO; không mất phí kho ứng dụng; dùng lại identity, k8s, CI | Video quảng cáo web ít nguồn và giá thấp hơn AdMob; iOS chỉ nhận đẩy khi đã cài PWA | ✅ Claude's call, Tuấn giao phần "làm thế nào" |
| App native (Flutter/React Native) | AdMob video giá cao, đẩy ổn định | Stack mới, làm 2 bản cho 2 kho ứng dụng, không SEO, link yếu, chậm hơn 2–3 lần | Giai đoạn sau, khi đã có người dùng |
| Bọc web bằng Capacitor ngay | Một codebase | Apple hay từ chối app bọc web (4.2); Next SSR khó đóng gói | Không |

So khớp:
- **Lọc cứng bằng SQL, rồi chấm điểm theo luật, ảnh chỉ để xếp hạng lại** (đã chọn, đúng ý Tuấn: "so keyword trước, ảnh chỉ là phụ").
- **Đã loại:** tìm kiếm vector toàn kho (tốn tài nguyên, khó giải thích lý do) và gọi LLM cho từng cặp (tốn tiền, chậm).

## 13. Quyết định sau vòng review builder (Claude's call, Tuấn sửa được khi duyệt)

1. **Số điện thoại để chia sẻ:**
   - Người dùng tự nhập trong Cài đặt của find-svc, chưa cần xác thực ở MVP.
   - find-svc lưu số đã mã hóa (AES-GCM, khóa là secret riêng), không ghi log, không gửi trong sự kiện.
   - Số chỉ được giải mã để hiện cho người kia khi cả hai đã bấm chia sẻ.
   - Mốc OTP sau này sẽ xác thực chính trường này.
   - identity-svc không đổi.
2. **Xóa tài khoản:**
   - Xóa **cả** dữ liệu ở find-svc (tin, ảnh, chat, mã băm, số điện thoại, thông báo) **và** tài khoản site `find` ở identity-svc.
   - identity-svc thêm API xóa tài khoản theo site.
   - web-find gọi find-svc xóa dữ liệu trước, rồi mới xóa ở identity.
   - Tài khoản tử vi/chiêm tinh cùng email không bị ảnh hưởng.
3. **Khóa tài khoản (admin):**
   - Cờ trong find-svc: tài khoản bị khóa không đăng tin, nhắn tin hay báo cáo được, và tin của họ bị ẩn.
   - Không thu hồi phiên ở identity (MVP).
4. **Hồ sơ find:**
   - Mỗi tài khoản có hồ sơ gồm giới tính và năm sinh, **bắt buộc khi đăng tin cùng mục đích và ở ghép**, xin đồng ý khi khai.
   - Lọc cứng: nếu tin A đặt điều kiện (giới tính, độ tuổi) thì B phải có thông tin đó và thỏa. Thiếu thông tin thì không ghép.
   - Hồ sơ không hiện công khai. Lý do khớp chỉ nói "hợp điều kiện của bạn".
5. **Khách chưa đăng nhập:** xem tin công khai được. Đăng tin, nhắn tin, báo cáo và nhận khớp đều phải đăng nhập. Site `find` không dùng luồng gộp khách (`mergeGuest`).
6. **Admin:** danh sách riêng `FIND_ADMIN_EMAILS` / `FIND_ADMIN_USERNAMES`, không dùng chung danh sách admin tử vi.

### Quyết định của Tuấn (2026-12-12)

7. **Độ tuổi:**
   - Cả app chỉ dành cho người **từ 16 tuổi**. Năm sinh khai khi tạo hồ sơ find, trước khi đăng tin hay nhắn tin.
   - **Ở ghép** và **cùng mục đích / du lịch** chỉ dành cho người **từ 18 tuổi**.
   - Người 16–17 tuổi chỉ dùng được mảng học và hoạt động, và chỉ được ghép với người 16–17 tuổi.
   - Học sinh dưới 16 tuổi (ví dụ lớp 9) chưa dùng được app. Luồng cha mẹ đồng ý để sau.
8. **Triển khai:** M1–M6 chỉ chạy local và CI (kind e2e), chưa lên prod. Lên prod để thử kín khi Tuấn đã có tên miền (M7). Không làm cơ chế mời.

### Claude's call khi Tuấn vắng mặt (2026-12-12, Tuấn sửa được sau)

9. **Người 16–17 tuổi:**
   - Chỉ được đăng tin, được ghép và **nhắn tin với người 16–17 tuổi**, trong mảng học và hoạt động.
   - Được xem mọi tin công khai.
   - Đồ thất lạc / vật nuôi: được xem, **không** được đăng hay nhắn tin. Có thể nới ra sau khi có kiểm duyệt.
10. **Email thông báo của find-svc:**
    - Gửi qua SMTP cấu hình riêng (`FIND_MAIL_FROM`, `SMTP_*`); local dùng Mailpit.
    - Lấy địa chỉ người nhận qua API nội bộ mới của identity-svc: `GET /internal/accounts/{id}/contact` (site `find`), chỉ trả email đã xác minh.
11. **Web Push:**
    - Khóa VAPID là secret. Bản e2e/local dùng khóa thử, khóa prod tạo ở M7.
    - Thiếu khóa thì tắt đẩy, chỉ còn thông báo trong app và email.
12. **Thứ tự danh sách tin:** tin đang được đẩy, rồi mới nhất. Phân trang bằng con trỏ (cursor).
13. **Mỗi mốc là một PR riêng** vào `main`, tự merge khi CI xanh. Thay đổi identity-svc được CD đưa lên prod như thường lệ; tử vi và chiêm tinh không đổi hành vi.

## 14. Để builder quyết

- Cách tách từ ghép 2–3 âm tiết và danh sách từ dừng.
- Chi tiết bảng, chỉ mục (`pg_trgm` trên địa danh / phường-xã đã chuẩn hóa), tên API và tên sự kiện.
- Nguồn tile bản đồ miễn phí, thư viện xử lý ảnh, mô hình ảnh cụ thể (trong ràng buộc giấy phép và bộ nhớ ở §3–§4).
- Màu sắc và kiểu chữ giao diện, miễn là đơn giản và dễ dùng trên điện thoại.
- Nội dung ban đầu của từ điển: Claude soạn, đủ rộng cho các ví dụ trong spec, mở rộng dần.
