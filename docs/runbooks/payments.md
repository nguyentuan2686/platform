# Runbook: thanh toán (payment-svc + identity-svc)

Giá trị test cho local nằm trong `deploy/local/.env.example`; giá trị thật chỉ qua Sealed Secrets. Endpoint dành cho người vận hành (`/admin/**`) cần header `X-Admin-Token` (`ADMIN_API_TOKEN`) và không mở ra public. Chỉ ghi log id (mã đơn, provider tx id), không bao giờ ghi nội dung chuyển khoản hay số tài khoản.

## 1. Giao dịch hiện "chua khop" (chưa khớp)
Một giao dịch SePay không khớp đơn nào (mã sai hoặc thiếu, chuyển thiếu tiền, mã không tồn tại) được lưu là giao dịch chưa khớp và không cộng credit. Các lần chuyển một phần không bao giờ được cộng dồn.
1. Liệt kê: `GET /admin/unmatched-transactions` kèm `X-Admin-Token`.
2. Đúng đơn và đủ tiền (gán theo mã đơn mà khách đưa ra): `POST /admin/unmatched-transactions/{id}/assign` với `{"order_code": ...}`. Bị từ chối với 409 `order_not_pending` hoặc `amount_low`. Nếu không, đơn chuyển sang PAID và PaymentSucceeded được publish (identity-svc cộng credit/pass).
3. Chuyển thiếu: nhờ khách chuyển phần chênh lệch bằng một **đơn mới** cho sản phẩm, hoặc hoàn tiền thủ công trong app ngân hàng rồi `POST /admin/unmatched-transactions/{id}/resolve` với `resolution` (`REFUNDED_MANUALLY` hoặc `IGNORED`) và `note` tùy chọn.
4. Không phải của mình (tiền vào ngẫu nhiên): `resolve` với `resolution` (`REFUNDED_MANUALLY` hoặc `IGNORED`) và `note` tùy chọn.
Chuyển dư không phải "chua khop": đơn thành PAID và phần dư được ghi chú trên đơn (hoàn phần dư thủ công nếu khách yêu cầu).

## 2. Hoàn tiền thủ công (SePay)
Chỉ hoàn tiền cho **gói credit chưa dùng** (`CREDIT_1`, `CREDIT_5` chưa tiêu gì). Pass thì hoàn thủ công, ngoài hệ thống.
1. Khách yêu cầu qua `POST /orders/{id}/refund-requests`. identity-svc thu hồi credit trước (nếu không được thì trả 409 `credits_used` hoặc `not_refundable`); sau đó đơn chuyển sang REFUND_REQUESTED.
2. `GET /admin/refund-requests` liệt kê hàng đợi.
3. Chuyển tiền lại trong app ngân hàng (SePay không có API hoàn tiền), rồi `POST /admin/refund-requests/{id}/complete` (body tùy chọn). Yêu cầu chuyển sang DONE và đơn sang REFUNDED. Hoàn tiền PayPal diễn ra ngay và không cần người vận hành làm gì.
4. Credit đã tiêu: yêu cầu bị từ chối với 409 `credits_used`; báo khách là không hoàn được.

## 3. Đổi chế độ xác thực webhook SePay
`SEPAY_WEBHOOK_AUTH` là `apikey` (header `Authorization: Apikey <secret>`) hoặc `hmac-sha256` (header `X-SePay-Signature`). Dùng loại mà dashboard SePay của anh hỗ trợ.
1. Trong SePay đặt kiểu xác thực và secret tương ứng; cập nhật Sealed Secret `SEPAY_WEBHOOK_SECRET` và env `SEPAY_WEBHOOK_AUTH`.
2. Roll payment-svc. Cho tới khi hai bên khớp nhau, webhook trả 401 và SePay thử lại; không mất gì, và đối soát (bên dưới) sẽ nhặt lại những giao dịch bị lỡ.
3. Kiểm tra bằng `scripts/sepay-simulate.sh` ở local (chế độ apikey) và một lần chuyển test thật 1 000 VND trên production.

## 4. Bật đối soát (lưới an toàn khi mất webhook)
Mặc định tắt (`SEPAY_RECONCILE_ENABLED=false`). Nó liệt kê giao dịch SePay của 24 h gần nhất mỗi `SEPAY_RECONCILE_INTERVAL` và đưa chúng qua luồng webhook (idempotent theo provider tx id).
1. **Trước tiên** đối chiếu dạng response thật của `transactions/list` trong tài khoản SePay của anh với adapter (tên field, kiểu số tiền, phân trang); adapter mới chỉ được viết theo tài liệu công khai.
2. Đặt `SEPAY_API_BASE_URL` (mặc định `https://my.sepay.vn`) và `SEPAY_API_TOKEN` (Sealed Secret).
3. Đặt `SEPAY_RECONCILE_ENABLED=true`, roll payment-svc, theo dõi log trong một chu kỳ: có số matched/duplicate, không có lỗi.
4. Quay lại bằng cách đặt về `false`.

## 5. Kafka topic
`payments.payment-succeeded.v1` và `payments.payment-succeeded.v1.DLT` được `KafkaAdmin` tạo lúc khởi động: payment-svc khai báo topic chính, identity-svc khai báo topic chính và `.DLT` (`KafkaTopicsConfiguration` ở mỗi service). Message trên `.DLT` là lỗi contract (sản phẩm hoặc tài khoản không tồn tại, envelope sai): xem bằng `rpk topic consume payments.payment-succeeded.v1.DLT`, sửa nguyên nhân, và publish lại bằng tay nếu cần.
