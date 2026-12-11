import type { Metadata } from "next";
import Link from "next/link";

export const metadata: Metadata = { title: "Chính sách quyền riêng tư" };

export default function PrivacyPage() {
  return <article className="panel prose">
    <h1>Chính sách quyền riêng tư</h1>
    <h2>Dữ liệu chúng tôi thu thập</h2>
    <ul>
      <li>Tài khoản: tên đăng nhập, mật khẩu (chỉ lưu dạng băm), email nếu bạn cung cấp.</li>
      <li>Hồ sơ: giới tính, năm sinh và thời điểm bạn đồng ý với chính sách này.</li>
      <li>Tin đăng: nội dung, khu vực, ngày, thuộc tính (màu, loài, chủ đề…) và ảnh bạn tải lên.</li>
      <li>Nhật ký kỹ thuật cần cho vận hành và chống lạm dụng (không gồm nội dung giấy tờ).</li>
    </ul>
    <h2>Mục đích sử dụng</h2>
    <p>Chúng tôi chỉ dùng dữ liệu để hiển thị tin đăng, gợi ý tin phù hợp, áp dụng giới hạn độ tuổi, giữ an toàn cho cộng đồng
      và liên hệ với bạn về tài khoản. Chúng tôi không bán dữ liệu của bạn.</p>
    <h2>Số giấy tờ</h2>
    <p>Khi bạn đăng tin mất hoặc nhặt được giấy tờ, số giấy tờ và tên trên giấy tờ <strong>không bao giờ được hiển thị</strong>.
      Chúng tôi chỉ lưu một <strong>mã băm không thể đảo ngược</strong> để so khớp hai tin cùng một giấy tờ; từ mã băm không thể khôi phục số gốc.</p>
    <h2>Ảnh</h2>
    <p>Ảnh được nén lại và xoá toàn bộ thông tin EXIF (gồm vị trí GPS) trước khi lưu. Vị trí trên bản đồ được làm tròn khi hiển thị cho người khác.</p>
    <h2>Xoá dữ liệu</h2>
    <p>Bạn có thể xoá bất kỳ tin đăng nào của mình; tin, ảnh và mã băm giấy tờ của tin đó bị xoá theo. Tin hết hạn sẽ không còn hiển thị công khai.
      Để xoá toàn bộ tài khoản, hãy liên hệ với chúng tôi qua kênh hỗ trợ trong ứng dụng.</p>
    <h2>Độ tuổi</h2>
    <p>Ứng dụng dành cho người từ 16 tuổi. Tìm người ở ghép và du lịch chỉ dành cho người từ 18 tuổi; người 16–17 tuổi chỉ dùng mục
      học nhóm và hoạt động, và chỉ kết nối với người cùng độ tuổi 16–17.</p>
    <h2>Cảnh giác lừa đảo</h2>
    <p>Không chuyển tiền, không gửi mã OTP, mật khẩu hay ảnh giấy tờ cho người lạ để &ldquo;nhận lại đồ&rdquo;. Hãy gặp nhau ở nơi công cộng
      và báo cho chúng tôi nếu thấy tin đáng ngờ.</p>
    <p>Xem thêm <Link href="/dieu-khoan">Điều khoản sử dụng</Link>.</p>
  </article>;
}
