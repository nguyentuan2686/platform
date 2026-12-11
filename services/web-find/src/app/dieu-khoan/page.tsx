import type { Metadata } from "next";
import Link from "next/link";

export const metadata: Metadata = { title: "Điều khoản sử dụng" };

export default function TermsPage() {
  return <article className="panel prose">
    <h1>Điều khoản sử dụng</h1>
    <h2>Ai được dùng</h2>
    <p>Bạn cần từ 16 tuổi trở lên. Tìm người ở ghép và du lịch chỉ dành cho người từ 18 tuổi. Người 16–17 tuổi chỉ dùng mục học nhóm
      và hoạt động, và chỉ với người 16–17 tuổi. Khai sai năm sinh có thể khiến tài khoản bị khoá.</p>
    <h2>Nội dung bạn đăng</h2>
    <ul>
      <li>Chỉ đăng thông tin đúng sự thật, của chính bạn hoặc bạn có quyền chia sẻ.</li>
      <li>Không đăng số điện thoại, số giấy tờ, địa chỉ nhà cụ thể hay ảnh giấy tờ của người khác vào nội dung tin.</li>
      <li>Không đăng nội dung quảng cáo, lừa đảo, phân biệt đối xử hoặc trái pháp luật.</li>
    </ul>
    <p>Chúng tôi có thể ẩn tin vi phạm hoặc bị nhiều người báo cáo.</p>
    <h2>Số giấy tờ</h2>
    <p>Số giấy tờ bạn nhập chỉ dùng để so khớp và chỉ được lưu dưới dạng mã băm không thể đảo ngược; không ai, kể cả chúng tôi, xem lại được số gốc.</p>
    <h2>Xoá tin và tài khoản</h2>
    <p>Bạn có thể xoá tin của mình bất cứ lúc nào. Tin tự hết hạn sau một thời gian và có thể gia hạn.</p>
    <h2>Cảnh giác lừa đảo</h2>
    <p>Chúng tôi không đứng giữa các giao dịch. Không đặt cọc, không chuyển tiền trước và không chia sẻ mã OTP với người lạ.
      Hãy gặp nhau ở nơi công cộng và báo cáo tin đáng ngờ.</p>
    <h2>Giới hạn trách nhiệm</h2>
    <p>Ứng dụng giúp mọi người tìm thấy nhau; chúng tôi không bảo đảm kết quả tìm kiếm và không chịu trách nhiệm về các thoả thuận giữa người dùng.</p>
    <p>Xem thêm <Link href="/chinh-sach">Chính sách quyền riêng tư</Link>.</p>
  </article>;
}
