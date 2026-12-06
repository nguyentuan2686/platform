# Dữ liệu nơi sinh

Bản tra cứu đóng gói từ [GeoNames](https://www.geonames.org/export/), CC BY 4.0.
Ứng dụng chỉ giữ các cột tra cứu từ `cities15000`, tên vùng và lát tên thay thế
`vi`, `en`, `zh-Hant` của các thành phố trong tập này. Tên và mã quốc gia hiển
thị qua Intl DisplayNames. API tra cứu cục bộ.

Tải `cities15000.zip`, `alternateNamesV2.zip` và `admin1CodesASCII.txt` từ
[GeoNames download](https://download.geonames.org/export/dump/). Giải nén rồi
chạy `node scripts/prepare-places.mjs cities15000.txt alternateNamesV2.txt admin1CodesASCII.txt`
từ thư mục app.
