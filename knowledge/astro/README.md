# Nguồn cho kho chiêm tinh tiếng Việt

Danh mục trong `sources.json` ghi ấn bản nguyên văn dùng để đối chiếu. Mỗi
`source_ref` của một bản ghi luận dùng mã nguồn và trang in, ví dụ
`leo-astrology-for-all-1899#p9`. Dùng số trang trên sách vì số trang của trình
xem PDF gồm cả bìa và trang lót. Giữ tên tác giả và ấn bản khi biên soạn bằng
lời tiếng Việt của dự án.

- *Astrology for All*, bản 1899, có các đoạn cho Mặt Trời và Mặt Trăng trong cung.
  [Bản lưu](https://archive.org/details/astrologyforall00leogoog) ·
  [Bản quét có số trang in](https://iapsop.com/ssoc/1899__leo___astrology_for_all.pdf)
- *How to Judge a Nativity*, bản tiếng Anh lần thứ tư năm 1928, có phần về nhà,
  cung Mọc, Sao Thủy trong cung và các góc chiếu.
  [Bản lưu](https://archive.org/details/howtojudgenativi00leoa)
- *The Book of Stars*, bản 1920, cung cấp mô tả quan sát cho tám pha Trăng.
  [Bản Gutenberg](https://www.gutenberg.org/ebooks/67234) ·
  [Bản lưu Thư viện Quốc hội Hoa Kỳ](https://www.loc.gov/resource/gdcmassbookdig.bookofstars00coll/)

## Phạm vi hiện có

| Nhóm | Số bản ghi tiếng Việt đã kiểm |
|---|---:|
| Hành tinh theo cung | 36, đủ 12 cung cho Mặt Trời, Mặt Trăng và Sao Thủy |
| Hành tinh theo nhà | 17, đủ 12 nhà cho Mặt Trăng và 5 nhà cho Mặt Trời |
| Góc theo cung | 12, đủ 12 cung Mọc |
| Góc chiếu natal | 23 cặp và loại góc |
| Hôm nay | 32, đủ 8 pha Trăng, 12 cung và 12 nhà của Mặt Trăng |
| Khung lời | 7 |

Lời luận trong ngày dùng chủ đề của cung và nhà làm điểm gợi ý để bạn tự
đối chiếu. Các câu giải thích pha Trăng mô tả phần sáng quan sát từ Trái Đất.
Các vị trí MC, góc chiếu transit và những tổ hợp natal còn thiếu chờ biên soạn
theo trang nguồn. Bản quét *The Key to Your Own Nativity* năm 1927 cần đối chiếu
trang in vì lớp OCR có nhiều lỗi.
[Bản lưu 1927](https://archive.org/details/the-key-to-your-own-nativity-1927-alan-leo)

## Kiểm tra kho

Chạy từ thư mục gốc của repo với Docker.

```sh
docker run --rm -v "$PWD:/repo" -w /repo/tools/astro-knowledge node:22-alpine \
  sh -ec 'npm ci --ignore-scripts && npm test && npm run validate'
```

Validator kiểm schema, thứ tự hai điểm trong góc natal, nguồn, số trang và khóa
trùng theo ngôn ngữ. Góc transit giữ thứ tự điểm đang di chuyển rồi đến điểm
natal. Tập bản ghi dùng để luận chỉ gồm các hàng `approved`.
