/**
 * What Lão Thiên Cơ says in the guide bubble (components/Guide). One pool per context; one line is
 * picked at random, never the same line twice in a row. Add lines freely: cultural guidance in his
 * voice, never a prediction or a promise. Field contexts match the `data-guide` attribute of a form
 * field; page contexts are the greeting on arrival.
 */
export const GUIDE_PAGES = ["home", "today", "ask"] as const;
export type GuidePage = (typeof GUIDE_PAGES)[number];

export const GUIDE_FIELDS = ["name", "cal", "date", "time", "gender", "abroad", "consent", "topic", "question"] as const;
export type GuideField = (typeof GUIDE_FIELDS)[number];

export type GuideContext = `greet.${GuidePage}` | `field.${GuideField}`;

export const GUIDE_LINES: Record<GuideContext, string[]> = {
  "greet.home": [
    "Chào người có duyên… Ngồi xuống đây, cho ta biết ngày giờ sinh, ta mở lá số cho con xem.",
    "Ngày đẹp trời, đã đến đây rồi thì xem một quẻ cho vui con nhé.",
    "Lá số chỉ là tấm bản đồ để con soi lại mình. Điền vài dòng, ta cùng xem.",
    "Ta là Lão Thiên Cơ. Con điền từ trên xuống, chỗ nào chưa rõ cứ bấm vào, ta giảng cho.",
  ],
  "greet.today": [
    "Hôm nay con ghé thăm ta à. Xem qua bốn việc trong ngày, rồi cứ việc mình mà làm.",
    "Mỗi ngày một sắc trời. Đọc cho biết, còn việc hay hay dở vẫn ở tay con.",
    "Vận hôm nay ta xem theo can chi của ngày, đọc như lời nhắc nhẹ thôi con nhé.",
  ],
  "greet.ask": [
    "Con có điều gì băn khoăn? Chọn một chủ đề, hỏi gọn một câu, ta luận theo lá số của con.",
    "Hỏi càng cụ thể, ta càng dễ nói cho trúng chỗ. Ví dụ: năm nay việc làm của con nên giữ hay đổi?",
    "Lời ta là kinh nghiệm sách xưa để con tham khảo. Việc lớn, con vẫn nên hỏi người có chuyên môn.",
  ],
  "field.name": [
    "Họ tên không bắt buộc, chỉ để ta gọi cho thân. Con không muốn ghi thì cứ bỏ qua.",
    "Tên con chỉ nằm trên máy này để hiển thị, ta không gửi đi đâu cả. Bỏ trống cũng được.",
  ],
  "field.cal": [
    "Con nhớ ngày sinh theo lịch nào thì chọn lịch đó. Âm hay dương, ta đổi qua lại được.",
    "Nhiều nhà ghi ngày sinh theo âm lịch. Chọn Âm lịch rồi nhập đúng như sổ nhà ghi là được.",
  ],
  "field.date": [
    "Ngày sinh có thể nhập âm lịch hoặc dương lịch, dạng ngày/tháng/năm. Ta dùng nó để định năm, tháng, cục của lá số.",
    "Ngày sinh là gốc của lá số: từ đó ta biết năm can chi và cách an các sao. Nhập đúng dạng 15/01/1990 nhé.",
    "Nếu là âm lịch rơi vào tháng nhuận, con nhớ đánh dấu ô Tháng nhuận bên dưới.",
  ],
  "field.time": [
    "Giờ sinh quyết định cung Mệnh nằm ở đâu, nên càng đúng càng tốt.",
    "Không nhớ giờ thì hỏi lại cha mẹ, hoặc lấy giờ gần đúng nhất. Lệch một canh giờ là lá số khác đấy con.",
    "Mỗi canh giờ dài hai tiếng, ví dụ 7 giờ đến 8 giờ 59 là giờ Thìn. Ta ghi tên canh giờ ngay dưới ô.",
  ],
  "field.gender": [
    "Nam hay nữ, kết hợp với năm âm dương, cho biết vận hạn đi thuận hay đi nghịch quanh lá số.",
    "Sách xưa dùng giới tính để định chiều đại vận: thuận chiều hay ngược chiều kim đồng hồ.",
  ],
  "field.abroad": [
    "Sinh ở Việt Nam thì không cần chọn gì. Sinh ở nước ngoài thì chọn nơi sinh để ta đổi giờ cho đúng.",
    "Nơi sinh chỉ ảnh hưởng tới giờ sinh khi con sinh ở nước ngoài, vì mỗi nơi một múi giờ. Không cần thì bỏ qua.",
  ],
  "field.consent": [
    "Ta cần con đồng ý thì mới được lưu ngày giờ sinh. Dữ liệu được mã hóa và không dùng vào việc khác.",
    "Đánh dấu ô này để ta giữ lá số, lần sau con quay lại khỏi phải nhập lại.",
  ],
  "field.topic": [
    "Chọn chủ đề gần nhất với điều con muốn hỏi, ta sẽ xem đúng cung liên quan.",
    "Tình duyên thì ta xem cung Phu Thê, công việc thì cung Quan Lộc. Chọn đúng chủ đề cho ta dễ luận.",
  ],
  "field.question": [
    "Hỏi gọn một điều thôi con, ví dụ: năm sau đường tình duyên của con thế nào?",
    "Câu hỏi càng rõ, lời ta càng sát. Ta luận theo sách xưa để con tham khảo, không phải lời phán chắc chắn.",
    "Việc sức khỏe, pháp lý hay tiền bạc lớn, con hỏi thêm người có chuyên môn nhé.",
  ],
};

/** A random line of `lines`, never `last` again when there is another one to choose. */
export function pickLine(lines: readonly string[], last: string | null, rand: () => number = Math.random): string {
  if (lines.length === 0) return "";
  const pool = lines.length > 1 && last !== null ? lines.filter((l) => l !== last) : lines;
  const choice = pool.length > 0 ? pool : lines;
  return choice[Math.min(choice.length - 1, Math.floor(rand() * choice.length))];
}
