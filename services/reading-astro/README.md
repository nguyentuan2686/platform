# reading-astro

Service luận chiêm tinh cơ bản và Hôm nay bằng tiếng Việt. Hợp đồng nằm tại
[`contracts/openapi/reading-astro.yaml`](../../contracts/openapi/reading-astro.yaml).

```sh
mvn -B -pl services/reading-astro -am verify
docker compose -f deploy/local/docker-compose.yml --profile app up -d --build reading-astro
bash scripts/smoke-reading-astro.sh
```

Với volume PostgreSQL local đã tạo trước F2.3, bổ sung role và database một
lần trước khi chạy service. Lệnh giữ dữ liệu của các database đang có.

```sh
docker compose -f deploy/local/docker-compose.yml exec -T postgres psql -U postgres -d postgres <<'SQL'
SELECT 'CREATE ROLE reading_astro LOGIN PASSWORD ''reading_astro'''
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'reading_astro') \gexec
SELECT 'CREATE DATABASE reading_astro OWNER reading_astro'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'reading_astro') \gexec
SQL
```

Image chứa `knowledge/astro` và nhập JSONL lúc khởi động. Khi phát triển ngoài
container, chạy từ gốc repo hoặc đặt `KNOWLEDGE_DIR` trỏ đến thư mục đó.

Ví dụ từ smoke local với hồ sơ chưa có giờ sinh, ngày 2026-03-09 ở
`Asia/Ho_Chi_Minh`. Phản hồi Hôm nay có `moon.houseBasis = "solar"` và mục
`moon-ingress` ghi “Mặt Trăng đi vào cung Nhân Mã lúc 22:36 theo giờ địa phương.”
