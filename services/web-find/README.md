# web-find

Ứng dụng web (Next.js, PWA) của sản phẩm **Find Anything**: tìm đồ thất lạc, thú cưng đi lạc, bạn cùng mục đích và người ở ghép.
Chỉ tiếng Việt, đường dẫn không có tiền tố ngôn ngữ (`/dang-nhap`, `/ho-so`, ...).

## Kiến trúc

- Trình duyệt chỉ gọi BFF cùng origin `/api/*` (`src/app/api/[...route]/route.ts` -> `src/lib/bff.ts`).
- BFF gọi `identity-svc` (đăng ký, đăng nhập, liên kết email, `/me`, đăng xuất) và `find-svc` (hồ sơ, tin đăng, ảnh, danh mục)
  với header `X-Site: find`, `X-Internal-Token` và `Authorization: Bearer <phiên>`.
- Phiên nằm trong cookie httpOnly `__Host-find_sid` (`find_sid` khi `COOKIE_SECURE=0`); token không bao giờ tới trình duyệt.
- Mọi yêu cầu ghi phải cùng origin (`WEB_FIND_ORIGIN`) và không phải `sec-fetch-site: cross-site`, nếu không trả 403 `origin`.
- Ảnh tải lên bị chặn ở BFF khi lớn hơn 10 MB (413 `too_large`), trước khi tới find-svc.
- Liên kết trong email của identity-svc có dạng `<FIND_WEB_BASE_URL>/vi/login/verify?token=...`; `/vi/login/*` và
  `/vi/account/*` được chuyển hướng sang `/login/*` và `/account/*`.

## Biến môi trường

| Biến | Mặc định | Ý nghĩa |
|---|---|---|
| `WEB_FIND_ORIGIN` | `http://localhost:3003` | Origin công khai, dùng cho kiểm tra cùng origin |
| `FIND_SVC_URL` | `http://127.0.0.1:8088` | find-svc |
| `IDENTITY_SVC_URL` | `http://127.0.0.1:8084` | identity-svc |
| `INTERNAL_API_TOKEN` | (trống) | Token nội bộ gửi tới các service |
| `COOKIE_SECURE` | `1` | `0` khi chạy http cục bộ |
| `FIND_PUBLIC_INDEX` | `0` | `1` mới cho phép công cụ tìm kiếm lập chỉ mục |
| `NEXT_PUBLIC_APP_NAME` | `Find Anything` | Tên hiển thị và tên PWA (đọc lúc build) |
| `TURNSTILE_SITE_KEY` | (trống) | Khoá Cloudflare Turnstile cho đăng ký/đăng nhập; trống = không hiện widget |

## Lệnh

Máy dev không cài Node: chạy mọi thứ trong Docker.

```sh
docker run --rm -v "$PWD:/src:ro" -v npmcache:/root/.npm node:22-alpine sh -c "mkdir -p /w && cd /src && tar cf - --exclude=node_modules --exclude=.next package.json package-lock.json packages services/web services/web-astro services/web-find | tar xf - -C /w && cd /w && npm ci && cd services/web-find && npm run lint && npm run typecheck && npm test && npm run build && npm run check:bundle"
```

E2E (Playwright, không cần service thật):

```sh
docker run --rm -v "$PWD:/src:ro" mcr.microsoft.com/playwright:v1.65.1-noble sh -c "mkdir -p /w && cd /src && tar cf - --exclude=node_modules --exclude=.next package.json package-lock.json packages services/web services/web-astro services/web-find | tar xf - -C /w && cd /w && npm ci && cd services/web-find && npm run build && npm run e2e"
```

Chạy cục bộ cùng stack: `docker compose -f deploy/local/docker-compose.yml --profile app up -d --build --no-deps postgres identity-svc find-svc web-find`, mở http://localhost:3003.
