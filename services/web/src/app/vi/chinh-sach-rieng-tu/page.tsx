import type { Metadata } from "next";
import Link from "next/link";
import { cfg } from "@/lib/config";
import { pageMeta } from "@/lib/seo";

export const metadata: Metadata = pageMeta({
  origin: cfg().webOrigin,
  path: "/vi/chinh-sach-rieng-tu",
  title: "Chính sách riêng tư",
  description: "Dữ liệu chúng tôi thu thập, cách mã hóa, thời gian lưu và quyền xóa của bạn.",
});

export default function PrivacyPage() {
  return (
    <main className="legal">
      <h1>Chính sách riêng tư</h1>
      <p className="updated">Cập nhật ngày 20/12/2026</p>

      <h2>Dữ liệu chúng tôi thu thập</h2>
      <ul>
        <li>Ngày giờ sinh, giới tính và nơi sinh bạn nhập để lập lá số (chỉ khi bạn đồng ý lưu).</li>
        <li>
          Người thân bạn lưu ở trang Tài khoản (tối đa 2 người): quan hệ, tên gọi bạn đặt, ngày giờ sinh và giới tính.
          Thông tin này chỉ dùng để lập lá số và luận giải cho chính tài khoản của bạn, chỉ tài khoản đó xem được, không
          hiện ở trang công khai hay đường dẫn chia sẻ. Bạn chỉ nên lưu người thân khi người đó đồng ý.
        </li>
        <li>Địa chỉ email khi bạn đăng nhập bằng Google hoặc Facebook, hoặc khi bạn tự thêm email để lấy lại mật khẩu (email chỉ dùng để đặt lại mật khẩu, không dùng để đăng nhập). Email chỉ được hiển thị ở dạng che bớt.</li>
        <li>
          Tên đăng nhập và mật khẩu khi bạn đăng ký bằng tên đăng nhập. Mật khẩu và mã khôi phục chỉ được lưu ở dạng
          băm một chiều (Argon2id, SHA-256), không ai đọc lại được.
        </li>
        <li>
          Khi bạn đăng nhập bằng Facebook: mã người dùng của ứng dụng, tên hiển thị và email nếu bạn cho phép. Không lưu
          ảnh, bạn bè hay mã truy cập.
        </li>
        <li>Câu hỏi bạn gửi cho Lão Thiên Cơ và câu trả lời.</li>
        <li>Đơn hàng và lượt hỏi đã mua, đã dùng.</li>
      </ul>
      <p>
        Chúng tôi không dùng cookie quảng cáo hay theo dõi. Cookie phiên đăng nhập chỉ để nhận ra bạn và không đọc
        được bằng mã chạy trên trình duyệt.
      </p>
      <p>
        Để biết trang nào được xem nhiều, trang web tự đếm lượt xem, không dùng công cụ thống kê bên ngoài và không đặt
        cookie nào cho việc này. Mỗi lượt chỉ ghi lại trang đã xem (không có mã riêng trong địa chỉ), nguồn đến (ví dụ
        Google, Facebook, Zalo, chỉ tên trang nguồn), loại thiết bị (điện thoại, máy tính bảng, máy tính) và ngày. Để
        đếm số người xem trong một ngày, máy chủ tính một mã băm từ ngày, địa chỉ IP và trình duyệt của bạn; địa chỉ IP
        và thông tin trình duyệt không được lưu, mã băm đổi mỗi ngày nên không nối được các ngày với nhau, và bị xóa sau
        35 ngày.
      </p>
      <p>
        Họ tên bạn nhập ở biểu mẫu lá số chỉ dùng để hiển thị: nó được lưu cùng thông tin đã nhập ngay trên trình duyệt
        của bạn (bộ nhớ của trang web trên máy bạn), không gửi lên máy chủ. Bạn xóa nó bằng nút “Xóa thông tin trên máy
        này” ở biểu mẫu.
      </p>

      <h2>Mã hóa và lưu trữ</h2>
      <p>
        Ngày giờ sinh (của bạn và của người thân bạn lưu), câu hỏi và câu trả lời được mã hóa bằng AES (AES-GCM) trước
        khi lưu vào cơ sở dữ liệu. Ngày
        giờ sinh không bao giờ xuất hiện trong đường dẫn (URL), nhật ký hệ thống hay trang công khai.
      </p>
      <p>
        Các cuộc trò chuyện miễn phí được lưu tối đa 90 ngày rồi tự động xóa. Câu hỏi trả phí được giữ trong lịch sử
        của bạn cho đến khi bạn xóa.
      </p>
      <p>
        Để cải thiện chất lượng câu trả lời, người vận hành trang có thể đọc câu hỏi và câu trả lời của Lão Thiên Cơ,
        không kèm ngày giờ sinh, tên, email hay mã tài khoản của người hỏi, và ghi lại đánh giá của mình. Đánh giá đó
        bị xóa cùng cuộc trò chuyện.
      </p>

      <h2>Chuyển dữ liệu ra nước ngoài để luận giải bằng AI</h2>
      <p>
        Khi bạn hỏi Lão Thiên Cơ, lá số ẩn danh (không kèm tên, email hay mã tài khoản) và nội dung câu
        hỏi được gửi tới nhà cung cấp AI đặt máy chủ ở nước ngoài để soạn câu trả lời. Khi bạn hỏi cho một người thân,
        lá số gửi đi là lá số ẩn danh của người đó, kèm quan hệ và tên gọi bạn đặt. Việc này chỉ diễn ra sau khi
        bạn đánh dấu đồng ý ở câu hỏi đầu tiên.
      </p>

      <h2>Quyền của bạn</h2>
      <ul>
        <li>Xem lại lá số và lịch sử câu hỏi bất cứ lúc nào.</li>
        <li>Xóa lá số đã lưu và xóa toàn bộ lịch sử câu hỏi ngay trên trang Tài khoản.</li>
        <li>Xóa người thân đã lưu bằng nút “Xóa” ở thẻ của người đó trên trang Tài khoản (khi người đó chưa bị khóa).</li>
        <li>Thu hồi đường dẫn chia sẻ lá số; đường dẫn cũ sẽ không mở được nữa.</li>
        <li>
          Gỡ liên kết Facebook hoặc Google, hoặc xóa toàn bộ tài khoản: xem{" "}
          <Link href="/vi/xoa-du-lieu">hướng dẫn xóa dữ liệu</Link>.
        </li>
        <li>Rút lại sự đồng ý gửi câu hỏi tới nhà cung cấp AI bằng cách không hỏi tiếp và xóa lịch sử.</li>
      </ul>
      <p>
        Sau khi bạn đặt câu hỏi trả phí đầu tiên, ngày giờ sinh của lá số được khóa để tránh dùng một lượt cho nhiều
        người; bạn vẫn có quyền xóa lá số. Tương tự, sau câu hỏi đầu tiên về một người thân, ngày giờ sinh và quan hệ
        của người đó được khóa và không xóa riêng được trên trang nữa; “Xóa lá số” cũng không xóa người thân. Người
        thân đã khóa được xóa cùng tài khoản khi bạn yêu cầu xóa cả tài khoản (xem{" "}
        <Link href="/vi/xoa-du-lieu#xoa-tai-khoan">cách xóa cả tài khoản</Link>). Câu hỏi về người thân nằm trong lịch sử câu hỏi và
        bị xóa khi bạn xóa lịch sử.
      </p>
    </main>
  );
}
