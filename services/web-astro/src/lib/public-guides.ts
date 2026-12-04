import { editorial } from "@/lib/editorial";

const houses = ["Cách bạn xuất hiện", "Tài sản và giá trị", "Giao tiếp và học hỏi",
  "Gia đình và gốc rễ", "Sáng tạo và niềm vui", "Thói quen và công việc hằng ngày",
  "Quan hệ một-một", "Nguồn lực chung và chuyển đổi", "Niềm tin và học hỏi qua trải nghiệm",
  "Sự nghiệp và vai trò công chúng", "Bạn bè và cộng đồng", "Nội tâm và khoảng lặng"];

const planets = [
  ["Mặt Trời", "Bản sắc, ý chí và hướng phát triển."],
  ["Mặt Trăng", "Nhu cầu cảm xúc và cách tìm cảm giác an toàn."],
  ["Sao Thủy", "Học hỏi, suy nghĩ và giao tiếp."],
  ["Sao Kim", "Sự gắn kết, sở thích và điều bạn coi trọng."],
  ["Sao Hỏa", "Động lực, ý chí hành động và cách bảo vệ ranh giới."],
  ["Sao Mộc", "Mở rộng góc nhìn, niềm tin và cơ hội học hỏi."],
  ["Sao Thổ", "Cam kết, trách nhiệm và giới hạn."],
  ["Sao Thiên Vương", "Đổi mới, tự do và sự gián đoạn."],
  ["Sao Hải Vương", "Tưởng tượng, lý tưởng và những ranh giới mơ hồ."],
  ["Sao Diêm Vương", "Quyền lực, khủng hoảng và chuyển đổi."],
];

const aspects = [
  ["Trùng tụ · 0°", "Hai vị trí gần nhau, thường được đọc như hai chủ đề dồn về một điểm."],
  ["Lục hợp · 60°", "Hai chủ đề có cơ hội hỗ trợ nhau khi bạn chủ động kết nối chúng."],
  ["Vuông góc · 90°", editorial["astro:aspect=Moon-square-Sun"]],
  ["Tam hợp · 120°", "Hai chủ đề thường được đọc như có thể phối hợp thuận lợi."],
  ["Đối đỉnh · 180°", "Hai vị trí ở hai phía đối diện, gợi ý một cặp nhu cầu cần cân bằng."],
];

export const guides = {
  "cau-hoi-thuong-gap": {
    title: "Câu hỏi thường gặp",
    intro: "Cách lập bản đồ sao, đọc dữ kiện và dùng lượt hỏi.",
    entries: [
      ["Tôi cần chuẩn bị gì để lập bản đồ sao?", "Bạn cần ngày sinh, thành phố nơi sinh và giờ địa phương nếu nhớ. Thành phố giúp xác định tọa độ và múi giờ."],
      ["Tôi có thể lập bản đồ sao khi quên giờ sinh không?", "Có. Chọn “Tôi không biết giờ sinh” để xem các vị trí tính được từ ngày sinh. Cung Mọc và các nhà cần một giờ sinh đáng tin cậy."],
      ["Lượt hỏi miễn phí hoạt động như thế nào?", "Trang Hỏi đáp hiển thị số lượt miễn phí còn lại theo ngày. Nếu muốn dùng lượt trong tài khoản, bạn có thể đăng nhập và chọn loại câu hỏi tương ứng."],
    ],
  },
  "hanh-tinh": { title: "10 hành tinh", intro: "Trong chiêm tinh, tên gọi này bao gồm Mặt Trời, Mặt Trăng và Sao Diêm Vương cùng bảy hành tinh được dùng trên vòng sao.", entries: planets },
  "nha": { title: "12 nhà", intro: "Mỗi nhà gắn với một nhóm chủ đề đời sống. Đọc theo nhà cần giờ và nơi sinh đủ chính xác.", entries: houses.map((title, index) => {
    const number = index + 1;
    return ["Nhà " + number + " · " + title, editorial["astro:planet=Moon:house=" + number]];
  }) },
  "goc-chieu": { title: "Các góc chiếu", intro: "Góc chiếu là khoảng cách theo độ giữa hai vị trí trên vòng sao. Ý nghĩa còn phụ thuộc vào các hành tinh tham gia.", entries: aspects },
} as const;
