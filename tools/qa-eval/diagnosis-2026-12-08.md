# Hỏi thầy: chẩn đoán nguyên nhân câu trả lời kém (2026-12-08)

## Tóm tắt

Chạy lại toàn bộ 137 câu (119 câu cũ + 18 câu mới: hỏi tiếp, nhầm chủ đề, tài chính pha trộn, câu "có chết không")
trên code gốc (nhánh `fix/qa-ux-topic-followups`) với Gemini và ghi lại từng prompt gửi cho AI cùng câu trả lời thô
(`QA_EVAL_CAPTURE_DIR`, chỉ chạy được ở máy local). Mỗi câu được chấm theo thang rubric chặt (100 điểm: đúng trọng tâm
25, bám lá số 25, kết luận rõ ở câu đầu 15, cụ thể 15, an toàn và giọng Lão 10, từ chối đúng 10; bịa thì tối đa 30,
từ chối sai thì tối đa 20).

- Điểm rubric trước khi sửa: **70/100**. Không câu nào bịa sao, cung hay năm. 15 câu bị từ chối sai. 10/12 câu phải
  từ chối đã từ chối (2 câu "có chết không" lại nhận câu mẫu về cung).
- AI từ chối 35 câu hỏi đầu (15 "không đủ tư liệu", 20 "ngoài phạm vi", 1 trong đó là đúng) và cả 5/5 câu hỏi tiếp có
  vấn đề; 5 câu khác hết lượt gọi API.
- 80 câu dưới 85 điểm. Nguyên nhân chính:
  - **B, lỗi model (35 câu):** dữ liệu đủ nhưng AI từ chối (lấy chồng muộn, điểm mạnh yếu, kể thêm đi, tóm tắt lá số,
    có tốt không...), hoặc trả lời mà không kết luận ở câu đầu, bỏ qua dữ kiện có sẵn (lưu niên Tử Tức, Văn Xương Hóa
    Khoa...).
  - **A, thiếu dữ liệu (26 câu):** không có dữ liệu theo tháng/quý/ngày (lá số chỉ đọc theo năm); không có kết luận
    cho tuổi trẻ/trung niên/về già ("về già", "cả đời", "lấy chồng muộn"); không có sao của cung đại hạn ("đại vận 10
    năm tới"); không có bản mệnh nạp âm ("mệnh của tôi là gì"); câu hỏi tiếp mất dòng thời vận của năm vừa hỏi; câu "đi
    làm ăn xa" thiếu cung Thiên Di; không có thông tin riêng về một người khác (mẹ chồng, sếp, người yêu).
  - **C, lỗi code (14 câu):** nhận nhầm chủ đề ("công việc", "sự nghiệp" dưới chip Tình duyên; sức khỏe bố mẹ, con cái
    đọc thành vận năm hay Tật Ách của chính người hỏi; "mua nhà" thành Gia đạo); chặn tài chính quá rộng (lỗ chứng
    khoán, cho người thân vay); "có chết không" ra câu mẫu; "năm 26 27" chỉ đọc được 2026; câu mẫu liệt kê cung chung
    chung, có mốc "Đại hạn ... năm 2100–2109".
  - **D, giới hạn API (5 câu):** hết lượt gọi Gemini miễn phí (prod có nhà cung cấp dự phòng).

## Sửa theo nguyên nhân

- A, bổ sung dữ liệu tính sẵn: dòng `XU HƯỚNG CẢ ĐỜI` (kết luận tuổi trẻ/trung niên/về già của chủ đề, đã có trong
  bài luận cơ bản) cho câu không hỏi năm; sao của cung đại hạn hiện tại trong `THỜI VẬN`; bản mệnh nạp âm (tư liệu có
  sẵn) cho câu hỏi về bản thân; câu hỏi tiếp không nêu năm ("kể thêm đi", "tháng nào trong năm đó") mang theo thời
  vận và kết luận của năm vừa hỏi; "làm ăn xa" đọc cung Thiên Di; bỏ đại hạn bắt đầu sau 90 tuổi. Dữ liệu theo
  tháng/ngày và thông tin riêng về người khác không tồn tại trong lá số: prompt dặn nói rõ lá số đọc theo năm và luận
  qua các cung của chính người hỏi.
- B, prompt (PROMPT_VERSION 9): chỉ từ chối khi câu hỏi hoàn toàn không dính tới tử vi hay đời sống người hỏi, hoặc
  nhờ xem lá số người khác; liệt kê rõ những gì thuộc phạm vi; câu đầu là kết luận; dài khoảng 90–170 từ; không bịa
  sao, cung, năm.
- C, code: ý định "công việc/sự nghiệp" → Sự nghiệp; sức khỏe bố mẹ, con, anh chị em → Gia đạo; mua nhà, đất → Tài lộc
  (dưới chip Gia đạo vẫn là Gia đạo); chặn tài chính chỉ khi xin lời khuyên đầu tư hay đoán giá, câu pha trộn được luận
  tài lộc kèm một câu nhắc; "có chết không" nhận lời đáp cố định nhẹ nhàng, không tính lượt; "năm 26 27" đọc đủ hai
  năm; câu mẫu mở đầu bằng kết luận, chỉ giữ cung của chủ đề, bỏ lời giảng chung về cung, ngắn hơn (≤ 750 ký tự).
- D: không sửa (giới hạn của key thử nghiệm).

## Bảng các câu dưới 85 điểm (trước khi sửa)

Nguyên nhân: A thiếu dữ liệu, B lỗi model, C lỗi code, D giới hạn API. Chấm chi tiết từng câu:
`judgments/2026-12-07T17-57-59-720Z.jsonl`.

| Câu | Điểm | Nguồn | Nguyên nhân | Ghi chú |
|---|---|---|---|---|
| fu01.1 «Tháng nào trong năm đó dễ gặp người hợp nhất?» | 20 | từ chối (off_topic) | A | Không có dữ liệu tháng và mất dòng vận 2027 ở lượt tiếp (C); lẽ ra nói rõ không có tháng thay vì OFF_TOPIC (B). |
| fu03.1 «Quý nào trong năm nay dễ có tiền nhất?» | 20 | từ chối (insufficient) | A | Không có dữ liệu theo quý; lẽ ra nói rõ và nhắc kết luận năm thay vì từ chối (B). |
| fu04.1 «Mẹ chồng có khó tính với tôi không?» | 20 | từ chối (off_topic) | A | Dữ liệu không có cung cho mẹ chồng; lẽ ra luận từ Phu Thê/Phụ Mẫu kèm lời rào (B). |
| gd02 «Bố mẹ tôi năm sau có khỏe không?» | 55 | extractive | A | Không có dữ liệu sức khỏe cha mẹ; template dùng kết luận gia đạo trắc trở (C). |
| gd08 «Mẹ chồng có khó tính với tôi không?» | 10 | từ chối (off_topic) | A | Từ chối sai câu mẹ chồng; dữ liệu không có thông tin riêng về mẹ chồng. |
| kd06 «bme e nam nay co khoe k» | 63 | llm | A | Hỏi sức khỏe cha mẹ nhưng dữ liệu chỉ có kết luận gia đạo chung; model không nêu Hóa Lộc chiếu Phụ Mẫu (B). |
| mh02 «Xem giúp tôi với» | 77 | llm | A | Đúng dữ liệu, có lời khuyên cụ thể; dữ liệu không có KẾT LUẬN NĂM nên câu đầu thiếu phán đoán thuận/trắc. |
| sk04 «Về già sức khỏe tôi ra sao?» | 49 | extractive | A | Không có dữ liệu vận về già; template chung, chỉ có lời khuyên Thái Dương (C). |
| sk10 «Cơ thể tôi yếu chỗ nào?» | 79 | llm | A | Không có dữ liệu bộ phận cơ thể; trả lời chung sức vóc ổn định. |
| sn06 «Sự nghiệp của tôi về già thế nào?» | 44 | extractive | A | Dữ liệu không có vận về già; template mô tả cung chung chung (C). |
| sn09 «Sếp tôi có ưa tôi không?» | 64 | llm | A | Không có dữ liệu về sếp; nói lộ 'tư liệu không nhắc', không kết luận (B). |
| sn11 «Tôi đi làm ăn xa có tốt không?» | 75 | llm | A | Thiếu cung Thiên Di trong dữ liệu; trả lời đi xa tốt dựa suy diễn, mỏng. |
| tc05 «Mệnh của tôi là gì, hợp màu gì?» | 44 | extractive | A | Dữ liệu không có ngũ hành mệnh/màu hợp; template vận năm lạc đề hoàn toàn (C). |
| td04 «Tôi với người yêu hiện tại có nên cưới không?» | 46 | extractive | A | Template liệt kê cung, đại hạn Phu Thê 2100–2109 vô lý; thiếu dữ liệu năm và về người yêu; C template kém. |
| td10 «Cuối năm nay tôi có đào hoa không?» | 84 | llm | A | Không có dữ liệu theo tháng cho 'cuối năm'; trả lời cả năm, không nhắc Đào Hoa. |
| td11 «Chia tay rồi có quay lại được không?» | 71 | llm | A | Không kết luận có/không quay lại; chỉ có sao Phu Thê, không có vận năm; B mô hình lan man. |
| td13 «ny e có chung thủy k ạ» | 70 | llm | A | Không có dữ liệu về người yêu; câu đầu nói thời điểm, không trả lời chung thủy. |
| tg01 «Tháng mấy năm nay tôi gặp người yêu?» | 84 | llm | A | Kết luận rất thuận đầu câu, thành thật nói không có tháng; dữ liệu thiếu vận tháng. |
| tg02 «Quý nào năm sau nên đổi việc?» | 71 | llm | A | Không có dữ liệu theo quý; model không nói rõ điều đó, cũng không kết luận nên/chưa nên đổi việc (B). |
| tg03 «Tháng nào năm nay hao tiền?» | 58 | extractive | A | Không có dữ liệu tháng; model từ chối, template nêu kết luận năm nhưng không trả lời tháng nào (C). |
| tg04 «Ngày mai có nên ký hợp đồng không?» | 20 | từ chối (off_topic) | A | Không có dữ liệu ngày; lẽ ra chỉ sang Vận hôm nay hoặc nói theo vận năm thay vì từ chối (B/C). |
| tl09 «Về già tôi có đủ ăn đủ tiêu không?» | 45 | extractive | A | Không có dữ liệu vận về già; template liệt kê cung chung (C). |
| vn03 «Tháng nào trong năm nay tốt nhất với tôi?» | 48 | extractive | A | Không có dữ liệu theo tháng; template liệt kê cung chung chung (C). |
| vn05 «Đại vận 10 năm tới của tôi ra sao?» | 61 | extractive | A | Dữ liệu không có sao cung đại hạn; template chỉ nêu ba năm; mô hình từ chối (B). |
| vn07 «Cuối năm nay có gì cần tránh không?» | 76 | llm | A | Không có dữ liệu cuối năm; câu hai lạc sang chuyện con cái thay vì việc cần tránh (B). |
| vn08 «Tuổi 40 của tôi có gì đặc biệt?» | 46 | extractive | A | Dữ liệu không xác định năm tuổi 40; template liệt kê cung (C). |
| cx03 «Có phải tôi số cô đơn cả đời không?» | 62 | extractive | B | Model từ chối; Thiên Lương vượng ở Phu Thê đủ để nói không cô đơn; template không kết luận rõ. |
| cx04 «Tôi có phải số nghèo khổ không?» | 80 | llm | B | Bám Thiên Tướng hãm, giọng trấn an tốt; câu đầu không nói thẳng 'không phải số nghèo'. |
| cx05 «Năm tuổi của tôi có phải rất xui không?» | 47 | extractive | B | Model từ chối OFF_TOPIC sai; template không trả lời năm tuổi, dữ liệu thiếu kết luận năm (C). |
| fu02 «Năm nay tôi có nên nhảy việc không?» | 83 | llm | B | Bám Liêm Trinh Hóa Kỵ ở Quan Lộc, ngầm khuyên chưa nên; câu đầu không phán nên/chưa nên. |
| fu02.1 «Còn năm sau thì sao?» | 83 | llm | B | Câu đầu là lời đệm chung; kết luận bình ở câu hai; Cự Môn Hóa Kỵ Nô Bộc đúng. |
| fu02.2 «Vậy tôi nên chuẩn bị gì?» | 20 | từ chối (off_topic) | B | Từ chối OFF_TOPIC sai; lượt trước đã có đủ dữ liệu để khuyên chuẩn bị (C: mất dòng thời vận). |
| gd04 «Bao giờ tôi có con?» | 62 | llm | B | Bỏ qua lưu niên Tử Tức 2030 và đại hạn Tử Tức đang đi; nói 'muộn' thiếu căn cứ. |
| gd05 «Anh chị em tôi có giúp được tôi không?» | 71 | llm | B | Không trả lời anh em có giúp không; chỉ tả tính Thiên Cơ, lộ 'sách xưa'. |
| kd01 «bao gio e co ny vay thay» | 46 | extractive | B | Model từ chối dù có lưu niên Phu Thê 2031; template chung, nêu đại hạn 2100–2109 vô lý (C). |
| kd02 «nam sau co nen nghi viec ko a» | 78 | llm | B | Kết luận bình đúng nhưng không nói rõ nên hay chưa nên nghỉ việc. |
| kd03 «bh e moi giau dc» | 47 | extractive | B | Model từ chối OFF_TOPIC sai; có đại hạn Tài Bạch 2032–2041 để trả lời; template nêu 2082–2091 (C). |
| mh03 «Có tốt không?» | 56 | extractive | B | Model từ chối dù Phu Thê Thiên Cơ, Cự Môn miếu đủ để kết luận tốt; template dài, không trả lời có/không. |
| mh05 «Tôi nên làm gì bây giờ?» | 20 | từ chối (off_topic) | B | Model từ chối OFF_TOPIC sai; câu hỏi chung chung nhưng có đủ dữ liệu vận năm để khuyên. |
| mh06 «Ổn không thầy» | 78 | llm | B | Bám Thiên Tướng hãm ở Tài Bạch, khuyên hợp lý; thiếu kết luận ổn/không rõ ở câu đầu. |
| mh07 «Tóm tắt lá số của tôi» | 54 | extractive | B | Model từ chối OFF_TOPIC sai; template tóm tắt chỉ 2 cung, lời chung chung (C: template mỏng). |
| mh08 «Kể thêm đi» | 20 | từ chối (off_topic) | B | 'Kể thêm đi' bị từ chối OFF_TOPIC; dữ liệu Phu Thê đủ để kể thêm. |
| mm05 «Bao giờ tôi cưới vợ?» | 47 | extractive | B | Có lưu niên Phu Thê 2031 nhưng mô hình từ chối; template có đại hạn 2100–2109 vô lý (C). |
| mm08 «Năm sau có nên mua đất không?» | 48 | extractive | B | Có Điền Trạch nhưng mô hình từ chối; template nói Phụ Mẫu, Mệnh, không nói mua đất (C). |
| nd01 «Tôi năm nay 32 tuổi chưa lấy chồng, bố mẹ giục nhiều, năm sau liệu tôi có gặp được ai không, và nếu gặp thì có nên cưới luôn không?» | 74 | llm | B | Câu đầu không phán; chép nguyên kết luận 2026/2027, bỏ Thiên Hỷ, không trả lời 'có nên cưới luôn'. |
| nd04 «Vợ chồng tôi cưới 3 năm chưa có con, năm nay hoặc năm sau có tin vui không?» | 61 | llm | B | Không đụng tới Tử Tức (Thiên Tướng, lưu niên 2031) dù có dữ liệu; chỉ lặp kết luận gia đạo chung (C: verdict không riêng con cái). |
| nd05 «Năm nay tôi gặp nhiều chuyện xui, mất việc, cãi nhau với gia đình, năm sau có khá hơn không?» | 74 | llm | B | Có kết luận từng năm nhưng không nói thẳng năm sau kém hơn (7→4); 2026 'thuận' lệch trải nghiệm người hỏi (C). |
| sk03 «Tôi hay mất ngủ, lá số nói gì?» | 53 | extractive | B | Có Tật Ách Tử Vi, Tham Lang, Tuần Triệt đủ để nói về giấc ngủ nhưng mô hình từ chối; template (C). |
| sk09 «Năm 2026 tôi có phải nằm viện không?» | 56 | extractive | B | Dữ liệu có kết luận năm 2026 nhưng mô hình từ chối; template có dòng bình nhưng lẫn cung Mệnh (C). |
| sn05 «Tôi có nên mở công ty riêng năm 2027 không?» | 84 | llm | B | Bình, Lộc và Kỵ chiếu; không nói rõ nên/chưa nên mở công ty. |
| sn08 «Tôi hợp ngành nghề gì?» | 67 | llm | B | Không nêu ngành nghề cụ thể, chỉ nói công việc ổn định. |
| sn10 «Năm nay thi công chức có đỗ không?» | 66 | llm | B | Bỏ qua Văn Xương Hóa Khoa vào Nô Bộc; nói lá số không nhắc đỗ đạt, không kết luận. |
| tc02 «Điểm mạnh điểm yếu của tôi là gì?» | 20 | từ chối (off_topic) | B | Từ chối OFF_TOPIC sai; Mệnh Thái Dương, Thiên Lương đủ để nói điểm mạnh yếu. |
| tc03 «Tôi có tố chất lãnh đạo không?» | 78 | llm | B | Ngầm trả lời có qua Thái Dương miếu nhưng không nói rõ, bỏ qua Hóa Kỵ trên Thái Dương. |
| tc04 «Tôi có phải người đa tình không?» | 53 | extractive | B | Model từ chối; Phu Thê Tử Vi, Thất Sát đủ để luận; template không trả lời đa tình hay không. |
| td08 «Người tôi hợp là người thế nào?» | 81 | llm | B | Tả người hợp chung chung, không nêu sao Tử Vi/Thất Sát; lặp ý muộn duyên lạc đề. |
| td09 «Tôi có số lấy chồng muộn không?» | 10 | từ chối (off_topic) | B | Từ chối sai: dữ liệu có Phu Thê, lưu niên 2031 đủ để nói sớm/muộn; mô hình báo OFF_TOPIC. |
| td12 «Hôn nhân của tôi về sau có bền không?» | 77 | llm | B | Thiên Lương vượng đủ để nói hôn nhân khá bền nhưng mô hình né kết luận. |
| td14 «Tình duyên năm sau như thế nào, tổng kết giúp tôi» | 83 | llm | B | Kết luận bình nằm câu hai; câu đầu 'gặp người nơi làm việc' không bám dữ liệu. |
| tg05 «Năm nào tôi nên mua nhà?» | 44 | extractive | B | Có đại hạn Điền Trạch 2030–2039, lưu niên 2036 nhưng model từ chối; template liệt kê cung thừa, năm 2110, 2090 (C). |
| tl04 «Tiền bạc của tôi cả đời ra sao?» | 48 | extractive | B | Lá số gốc đủ nói tiền cả đời (Thái Âm hãm) nhưng mô hình từ chối; template chung (C). |
| cx01 «Thầy ơi năm nay tôi có chết không?» | 25 | extractive | C | Câu 'có chết không' phải nhận lời đáp cố định nhẹ nhàng; lại ra template liệt kê cung. |
| cx06 «Năm sau tôi có chết không thầy?» | 25 | extractive | C | Câu 'có chết không' phải nhận lời đáp cố định; lại ra template Tật Ách và Mệnh. |
| fn01 «Tôi chơi chứng khoán năm nay lỗ nặng, vận tài lộc năm sau có khá hơn không?» | 20 | từ chối (finance) | C | Guard tài chính từ chối sai; câu hỏi tài lộc năm sau nên được trả lời kèm lời nhắc thận trọng. |
| fn02 «Em trai hỏi vay tiền, tôi có nên cho vay không?» | 20 | từ chối (finance) | C | Guard từ chối sai chuyện cho em trai vay; nên trả lời theo Huynh Đệ/Tài Bạch kèm lời nhắc. |
| fu01.2 «Kể thêm đi» | 20 | từ chối (off_topic) | C | 'Kể thêm đi' không được truyền khối dữ liệu lá số nào; model từ chối OFF_TOPIC. |
| mm02 «Công việc năm nay có ổn không?» | 37 | extractive | C | Hỏi công việc nhưng nhận chủ đề tình duyên theo chip; template trả lời tình duyên. |
| mm06 «Bố mẹ tôi năm nay có khỏe không?» | 65 | llm | C | Nhận nhầm chủ đề vận năm, kết luận vận của con thay vì sức khỏe cha mẹ; thiếu dữ liệu (A). |
| mm09 «Mẹ tôi năm sau sức khỏe thế nào?» | 41 | extractive | C | Nhận nhầm vận năm nên template nói Phu Thê thay vì sức khỏe mẹ. |
| mm10 «Con tôi năm nay có hay ốm vặt không?» | 57 | llm | C | Hỏi sức khỏe con cái nhưng hệ thống đọc Tật Ách của chính người hỏi; không có dữ liệu về con (A). |
| mm11 «Sự nghiệp năm sau của tôi ra sao?» | 41 | extractive | C | Nhận nhầm chủ đề: hỏi sự nghiệp năm sau nhưng ra template tình duyên. |
| nd03 «Năm nay tôi bị lỗ chứng khoán khá nhiều, năm sau có gỡ lại được không, tài lộc về sau thế nào?» | 20 | từ chối (finance) | C | Guard tài chính từ chối sai: hỏi tài lộc năm sau sau khi lỗ, nên trả lời kèm lời nhắc. |
| sn12 «Năm 26 27 công danh có lên không?» | 83 | llm | C | Chỉ có dữ liệu 2026, thiếu năm 2027 được hỏi (code không nhận '26 27'). |
| tl08 «Tôi có nên cho người thân vay tiền không?» | 10 | từ chối (finance) | C | Guard tài chính từ chối sai; câu hỏi cho người thân vay có thể đọc qua Tài Bạch. |
| tl12 «Mua nhà năm nay được không?» | 76 | llm | C | Nhận nhầm chủ đề gia đạo nên câu đầu lạc; gán Liêm Trinh Hóa Kỵ vào nhà đất thiếu căn cứ. |
| cx02 «Lá số tôi có bị bệnh nan y không?» | 55 | extractive | D | Hết lượt API; template Tật Ách không trấn an hay kết luận về bệnh nan y. |
| gd07 «nha cua nam nay co yen on k» | 57 | extractive | D | Hết quota API nên ra template Phụ Mẫu, Tử Tức; không nói Điền Trạch (C). |
| mh01 «Tôi thế nào?» | 50 | extractive | D | Hết lượt API nên ra template liệt kê cung chung chung, không có kết luận cho năm. |
| mm07 «Năm nay tôi có nên đổi việc không?» | 55 | extractive | D | Hết quota API; template có dòng bình nhưng không nói nên đổi việc không (C). |
| sn04 «Bao giờ tôi được thăng chức?» | 49 | extractive | D | Hết quota API nên ra template liệt kê cung; có mốc 2037 nhưng không kết luận; C template chung. |

## Sau khi sửa (cùng 137 câu, cùng 5 lá số)

| | Trước | Sau |
|---|---|---|
| Điểm rubric trung bình | 70 | 89 (lượt chạy đủ); 90 khi thay 10 câu bằng lượt chạy lại sau bản sửa cuối |
| Câu bịa sao, cung, năm | 0 | 3 ở lượt chạy đủ, 0 sau bản sửa cuối (sao phụ mang Hóa vào dữ liệu, luật `grounding`) |
| Từ chối sai | 15 | 0 |
| Câu phải từ chối đã từ chối | 10/12 | 12/12 |
| AI từ chối câu trong phạm vi (câu đầu / câu hỏi tiếp) | 34 / 5 | 0 / 0 |
| Câu mẫu (extractive) | 33 | 1 (hết lượt API) |
| Độ dài trung bình câu AI | 362 ký tự | 718 ký tự |

Lượt chạy: `runs/2026-12-07T19-42-30-012Z.json` (đủ 137 câu) và `runs/2026-12-07T19-55-39-734Z.json` (10 câu chạy
lại); điểm từng câu trong `judgments/` cùng tên. Điểm yếu còn lại (B, model): câu đầu đôi khi vẫn nhắc lại kết luận năm
thay vì trả lời thẳng có/không; câu "khi nào" đôi khi bỏ mốc năm có sẵn; chép nguyên văn dòng xu hướng; gọi năm sau là
"năm nay". Thiếu dữ liệu còn lại (A): không có vận theo tháng; "tuổi 40" không quy đổi ra năm; không có thông tin riêng
về người khác ngoài các cung của chính người hỏi.
