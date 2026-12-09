# Runbook: báo cáo Excel hằng ngày (bao-cao-YYYY-MM-DD.xlsx lên Google Drive)

Dành cho: Tuấn. Spec: `docs/superpowers/specs/2026-11-28-logs-payments-telegram-design.md` §3.

## Báo cáo làm gì
- notify-svc tạo `bao-cao-YYYY-MM-DD.xlsx` lúc **23:00 Asia/Ho_Chi_Minh**, cho khoảng **00:00–23:00 của ngày đó**.
  Khung 23:00–24:00 không nằm trong báo cáo nào.
- Các sheet: Tổng quan (đánh giá), Ổn định, Tài nguyên, Doanh thu, LLM, Lưu lượng. Không sheet nào có dữ liệu người dùng.
- File được tải lên thư mục Drive của anh. Chạy lại cùng ngày thì thay file cùng tên. Không gửi gì lên
  Telegram (chỉ tin nạp tiền mới gửi).
- Mỗi ngày một báo cáo: bảng `daily_reports` trong database `notify`. Nếu pod đang sập lúc 23:00, báo cáo được
  tạo khi pod chạy lại. Nếu Prometheus hoặc Grafana sập, báo cáo chờ tới 23:45, rồi ghi với các dòng
  thiếu đánh dấu `không lấy được`. Tải lên lỗi thì thử lại trong 6 giờ, rồi ghi nhận là `upload_failed`.
- Chừng nào chưa có đủ bốn giá trị `GDRIVE_*`, báo cáo vẫn được tạo nhưng không tải lên. Log ghi `GDRIVE_* not
  all set` (WARN lúc khởi động) và `daily report generated; GDRIVE_* not configured, upload skipped`; ngày đó
  được ghi là `skipped_no_drive`.
- Xem trước không cần prod: mỗi lần CI chạy notify-svc đều tải lên artifact **`bao-cao-mau`** (`bao-cao-mau.xlsx`, tạo
  từ dữ liệu fixture). Mở lần chạy trong GitHub Actions, rồi vào Artifacts.

## Cài đặt một lần (khoảng 15 phút, toàn bộ trong tài khoản Google của anh)
Vì sao dùng OAuth mà không dùng service account: service account không có quota lưu trữ trong My Drive cá nhân, nên
không sở hữu được file ở đó. App dùng tài khoản của anh với scope hẹp `drive.file`: nó chỉ thấy các file do chính nó tạo.

1. **Bật Drive API** cho project: https://console.cloud.google.com/apis/library/drive.googleapis.com?project=project-85e5e65e-2862-4292-a94 → Enable (Bật).
2. **OAuth consent screen** (màn hình đồng ý OAuth; Google Auth Platform → Branding / Audience):
   - User type **External**; tên app ví dụ `xemtuvingay-report`; Gmail của anh làm support và developer contact.
   - Data access → Add scope `https://www.googleapis.com/auth/drive.file` (non-sensitive).
   - Audience: khi app còn ở **Testing**, thêm Gmail của anh vào Test users. Sau đó bấm **Publish app → In production**.
     Quan trọng: refresh token của app để ở Testing sẽ hết hạn sau 7 ngày. Đã publish nhưng chưa verify thì vẫn ổn cho
     chính tài khoản của anh với scope này (Google hiện cảnh báo "unverified app" một lần; bấm Advanced → continue).
3. **OAuth client**: Clients → Create client → Application type **Desktop app** → tên `bao-cao`. Chép Client ID
   và Client secret.
4. **Thư mục Drive**: trong drive.google.com tạo một thư mục, ví dụ `Báo cáo xemtuvingay`, mở nó và chép id ở
   cuối URL (`https://drive.google.com/drive/folders/<FOLDER_ID>`).
5. **Điền file env đã gitignore** (trong `C:\Claude_AI`, Git Bash):
   ```
   bash scripts/gdrive-oauth.sh
   ```
   Lần chạy đầu tạo `deploy/k8s/overlays/prod/secrets.local/gdrive-secrets.env` với các key rỗng. Mở file bằng
   editor và dán `GDRIVE_CLIENT_ID=...`, `GDRIVE_CLIENT_SECRET=...` và `GDRIVE_FOLDER_ID=...`. Không bao giờ dán chúng vào
   chat.
6. **Lấy refresh token**: chạy lại `bash scripts/gdrive-oauth.sh`. Script in ra một link Google. Mở link, chọn
   Gmail của anh và bấm Allow. Trình duyệt hiện "Xong". Script ghi `GDRIVE_REFRESH_TOKEN` vào cùng file và
   không in ra secret nào. (Script chạy Python trong Docker và chỉ nghe trên `127.0.0.1:8765`. Muốn port khác: `--port 8899`.)
7. **Seal và deploy**: nói với Claude "gdrive-secrets.env đã điền". Claude seal file
   (`scripts/seal-secrets.sh --only gdrive-secrets`), commit SealedSecret, và lần deploy của PR đó restart
   notify-svc. Sau khi re-seal: `sudo kubectl -n apps rollout restart deployment/notify-svc`.

## Kiểm tra hoạt động
- Sau 23:00: file xuất hiện trong thư mục. Log notify-svc có `daily report done` với `status=uploaded` (hoặc
  `replaced`).
- `sudo kubectl -n apps logs deploy/notify-svc | grep -i "daily report"`
- Tạo lại báo cáo một ngày (ví dụ sau khi sửa cài đặt Drive): xóa dòng của ngày đó, lượt chạy ở phút kế tiếp sẽ tạo lại và
  thay file (cho tới 23:00 của ngày hôm sau):
  `sudo kubectl -n data exec -it postgres-0 -- psql -U postgres -d notify -c "DELETE FROM daily_reports WHERE day = '2026-11-28'"`

## Xử lý sự cố
- `token refresh answered 400`: refresh token đã bị thu hồi hoặc hết hạn (app để ở Testing, hoặc trong tài khoản Google
  → Security → Third-party access đã gỡ quyền). Chạy lại bước 6, rồi bước 7.
- `files.list answered 404` / `files.create answered 404`: sai `GDRIVE_FOLDER_ID`, hoặc thư mục không phải của anh.
- Một dòng trong sheet ghi `không lấy được`: Prometheus hoặc Grafana không trả lời trước 23:45. Xem pod lgtm
  (`docs/runbooks/alerts.md`).
- Sheet Lưu lượng ghi `chưa đủ dữ liệu so sánh`: có ít hơn 3 ngày trước đó có dữ liệu request (bình thường trong những ngày đầu).
