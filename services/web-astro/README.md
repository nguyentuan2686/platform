# Người Giữ Sao

Web chiêm tinh dùng Next.js. Bản xem trước mặc định /vi và tắt lập chỉ mục. Bản đồ sao, luận giải, Hỏi đáp và tài khoản gọi API cùng origin. Web tách cookie theo trang và máy chủ gắn trang astro khi gọi dịch vụ.

## Chạy local

Từ gốc repo:

    docker compose -f deploy/local/docker-compose.yml --profile app --profile astro-web up --build

Mở http://localhost:3002/vi. Khi chạy riêng bằng npm, trỏ WEB_ASTRO_ORIGIN, IDENTITY_SVC_URL, ASTRO_CHART_SVC_URL, READING_ASTRO_URL và PAYMENT_SVC_URL đến stack local. INTERNAL_API_TOKEN phải trùng với token local của dịch vụ. Dùng COOKIE_SECURE=0 cho HTTP loopback và ASTRO_PUBLIC_INDEX=0 cho preview.

## Kiểm tra

Web là một npm workspace: chạy npm ci ở gốc repo, phần dùng chung (phiên, đăng nhập, gọi dịch vụ, log) nằm ở packages/web-core và được cấu hình trong src/lib/site.ts. Từ thư mục dịch vụ, chạy npm run lint, npm run typecheck, npm test, npm run build và npm run check:bundle. Chạy npm run e2e để kiểm tra điều hướng và các fixture. Thêm ASTRO_STACK=1 cùng PLAYWRIGHT_BASE_URL nếu stack local đã sẵn sàng.

## Nguồn tra nơi sinh

[Dữ liệu GeoNames](https://www.geonames.org/export/) được cung cấp theo [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Lấy cities15000.zip, alternateNamesV2.zip và admin1CodesASCII.txt từ dump GeoNames. Từ thư mục dịch vụ, chạy:

    node scripts/prepare-places.mjs /path/to/cities15000.txt /path/to/alternateNamesV2.txt /path/to/admin1CodesASCII.txt

Máy chủ đọc tệp kết quả data/cities.json.gz. Tên vùng và múi giờ theo dữ liệu nguồn. Chạy node scripts/prepare-public-editorial.mjs để cập nhật văn bản tiếng Việt đã duyệt dùng cho các trang công khai.

Dùng TURNSTILE_SITE_KEY nếu Identity bật Turnstile. Với stack thử nghiệm, smoke-web-astro-payment.sh kiểm tra QR, webhook giả và cộng lượt qua API cùng origin.

CI chạy Lighthouse giả lập di động ba lần mỗi trang và dùng trung vị. Ngân sách hồi quy ban đầu giới hạn LCP ở 4,0 giây, CLS ở 0,1 và JavaScript truyền tải ở 200.000 byte. Mục tiêu tối ưu LCP trước khi ra mắt là 2,5 giây.

Đăng nhập Google và Facebook trên chiêm tinh dùng chung Identity với web tử vi. Hai nút mặc định tắt. Khi đã đăng ký callback riêng cho site astro, bật ASTRO_GOOGLE_LOGIN=1 hoặc ASTRO_FACEBOOK_LOGIN=1 và cấu hình URI tương ứng trên Identity cùng nhà cung cấp. Callback của chiêm tinh là /api/auth/google/callback và /api/auth/facebook/callback.

Trang chủ lưu đệm theo URL ngôn ngữ trong một giờ. Đổi ngôn ngữ qua nút ở chân trang ghi lựa chọn vào cookie. Khi đổi WEB_ASTRO_ORIGIN, ENABLED_LOCALES hoặc ASTRO_PUBLIC_INDEX, khởi động từ image mới để các trang lưu đệm dùng cấu hình mới.
