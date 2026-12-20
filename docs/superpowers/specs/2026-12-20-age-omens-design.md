# Thái Tuế theo năm và hạn theo tuổi dân gian: thiết kế ngắn

Ngày: 2026-12-20. Người duyệt: Tuấn. Trạng thái: chờ duyệt.

## Vì sao

Người dùng hay hỏi kiểu "tuổi Tuất năm nào vào Tam Tai", "năm nay sao gì chiếu", "năm nay cưới có phạm Kim Lâu không".

Hiện hệ thống:
- coi "tam tai" chỉ là từ khóa để xếp câu hỏi vào chủ đề Vận năm, không tính gì;
- an sao Thái Tuế trên lá số nhưng không dùng Thái Tuế chạy theo năm khi luận.

Vì thế AI không có căn cứ, dễ nói chung chung hoặc bịa.

Có hai nhóm, phải tách rõ:
1. **Theo sách** (Tử Vi Đẩu Số Toàn Thư, kho tri thức đang dùng): Thái Tuế và vòng của nó chạy theo năm (lưu Thái Tuế, lưu Tang Môn, lưu Bạch Hổ, lưu Điếu Khách). Toàn Thư có nói về các sao này: 太歲 xuất hiện khoảng 88 lần, 喪門 11, 白虎 17.
2. **Xem tuổi dân gian** (lịch vạn sự, sách tử vi phổ thông tiếng Việt in kèm, không có trong Toàn Thư): Tam Tai, Thái Tuế theo tuổi (năm tuổi, xung, hình, hại, phá), sao chiếu mệnh (Cửu Diệu), bát hạn, Kim Lâu, Hoang Ốc. Không làm "Sát Nghiệp" vì không có quy tắc thống nhất.

## Mục tiêu

- **Tính đúng và cố định:** mọi hạn ở trên được tính bằng quy tắc, có test đối chiếu bảng tra. Ví dụ tuổi Giáp Tuất 1994 vào Tam Tai các năm 2028 (Mậu Thân), 2029 (Kỷ Dậu), 2030 (Canh Tuất), và 2030 là năm tuổi.
- **Hỏi thầy:** ở chủ đề Vận năm và mọi câu hỏi có năm, dữ liệu gửi AI có thêm:
  - dòng `THÁI TUẾ NĂM <y>:` theo sách: cung nào có lưu Thái Tuế, Tang Môn, Bạch Hổ, Điếu Khách, kèm đoạn luận của sao đó nếu kho có;
  - dòng `HẠN THEO TUỔI (DÂN GIAN) NĂM <y>:`.
- **Câu hỏi cưới hỏi hoặc làm nhà:** thêm Kim Lâu, Hoang Ốc. Câu hỏi nêu thẳng "tam tai / sao hạn / sao chiếu / kim lâu / hoang ốc / năm tuổi / phạm thái tuế" cũng có các dòng này.
- **Luật cho AI:**
  - Chỉ được nói về Tam Tai, sao hạn, Kim Lâu… khi prompt có dòng tương ứng.
  - Khi nói phải gọi đúng là "theo cách xem tuổi dân gian", không gán cho sách tử vi.
  - Lời nhẹ nhàng: nêu việc nên cẩn trọng, không hù dọa, không khuyên cúng giải hạn hay tốn tiền.
- **Web:**
  - Trang "Tử vi 2027" của riêng người xem và trang luận năm có khối "Hạn theo tuổi năm nay". Khối này ghi các hạn dân gian kèm câu giải thích ngắn, và có dòng chú thích "Theo cách xem tuổi dân gian, không thuộc Tử Vi Đẩu Số".
  - Có khối "Thái Tuế năm nay" theo sách.

## Không làm

- Không làm Sát Nghiệp.
- Không làm lịch cúng sao hay văn khấn.
- Không làm Kim Lâu, Hoang Ốc cho người thân. Đó là việc của tính năng người thân, có thể thêm sau.
- Không thu thêm tiền: phần này nằm trong lời luận sẵn có.

## Quy ước tính (người làm phải ghi rõ trong code và test)

Tuổi dùng tuổi mụ, tức tuổi âm: năm xem âm lịch − năm sinh âm lịch + 1. Năm sinh âm lịch và chi năm sinh lấy từ lá số (chart-svc đã có).

- **Tam Tai:** chi năm sinh thuộc nhóm tam hợp nào thì gặp Tam Tai ở 3 năm có chi sau:
  - Thân, Tý, Thìn: Dần, Mão, Thìn.
  - Dần, Ngọ, Tuất: Thân, Dậu, Tuất.
  - Hợi, Mão, Mùi: Tỵ, Ngọ, Mùi.
  - Tỵ, Dậu, Sửu: Hợi, Tý, Sửu.

  Ghi rõ đó là năm đầu, giữa hay cuối.
- **Thái Tuế theo tuổi:** so chi năm sinh với chi năm xem.
  - Trùng chi: năm tuổi, trực Thái Tuế.
  - Lục xung: xung Thái Tuế.
  - Tam hình, lục hại, lục phá: theo bảng chuẩn, ghi trong code.
- **Sao chiếu mệnh (Cửu Diệu):** theo tuổi mụ và giới tính, chu kỳ 9 sao, theo bảng phổ biến trong lịch vạn niên Việt Nam.
- **Bát hạn:** theo tuổi mụ và giới tính, theo bảng phổ biến tương ứng.
- **Kim Lâu:** tuổi mụ chia 9 dư 1, 3, 6 hoặc 8, gồm Kim Lâu Thân, Thê, Tử, Lục Súc.
- **Hoang Ốc:** chu kỳ 6 cung (Nhất Cát, Nhì Nghi, Tam Địa Sát, Tứ Tấn Tài, Ngũ Thọ Tử, Lục Hoang Ốc), cách đếm phổ biến.

Cửu Diệu, Bát hạn và Hoang Ốc có biến thể theo vùng. Người làm chọn bảng phổ biến nhất, ghi rõ trong code và README của kho, và test đủ 9 hoặc 8 vị trí cho cả nam lẫn nữ.

Lời giải thích từng hạn và từng sao hạn là lời của dự án, giọng như kho hiện có. Lời này nằm trong `knowledge/tuvi/folk.vi.jsonl` với `source_ref` trỏ tới quy ước dân gian, không trích sách có bản quyền. Tuấn đọc duyệt trước khi bật.

**Thái Tuế theo sách:**
- Lưu Thái Tuế ở cung có chi trùng chi năm xem.
- Tang Môn ở chi +2, Bạch Hổ ở chi +8, Điếu Khách ở chi +10, tức −2.

Cách làm theo đúng mẫu sao lưu sẵn có: chart-svc trả sao lưu năm trong `FlowLayer.stars` (đã có lưu Hồng Loan, lưu Thiên Hỷ, lưu Đào Hoa). Lời luận lấy từ đoạn Toàn Thư nói về Thái Tuế, Tang Môn, Bạch Hổ, Điếu Khách, biên soạn như các đoạn kho hiện có, có `source_ref`.

## Cách làm (chọn: mở rộng chỗ đang có, không thêm service)

- **chart-svc (Rust):** thêm 4 sao lưu vòng Thái Tuế vào lớp năm. Hợp đồng chỉ thêm trường. reading-tuvi tự nhận khi `FlowStar` có `star` mới.
- **reading-tuvi:**
  - domain `FolkAgeOmens`: hàm thuần nhận chi năm sinh, năm sinh âm lịch, giới tính và năm xem, trả các hạn;
  - thêm dòng prompt và luật mới, `PROMPT_VERSION` tăng một bậc so với main lúc làm;
  - thêm `folk` vào dữ liệu trả về của trang năm (`GET /tuvi/year/{year}`), chỉ thêm trường.
- **web:** thêm khối hiển thị ở trang năm và trang "Tử vi 2027" của riêng người xem.
- Tài liệu hệ thống và hợp đồng OpenAPI cập nhật trong cùng PR.

Các cách khác đã cân nhắc và loại:
- Tính hết ở web: không dùng lại được cho Hỏi thầy.
- Để AI tự suy: chính là nguồn gốc nói bừa.

## Thứ tự và phát hành

PR làm sau PR2 người thân nếu cùng đụng `PromptBuilder`. Người làm rebase và lấy `PROMPT_VERSION` kế tiếp. Có thể tách thành:
1. chart-svc: sao lưu vòng Thái Tuế;
2. reading-tuvi: tính hạn, prompt và API;
3. web: các khối hiển thị.

## Để người làm tự quyết

Cách đặt tên cụ thể, bố cục khối trên web theo phong cách trang hiện có, và chọn đoạn nào trong Toàn Thư cho mỗi sao.
