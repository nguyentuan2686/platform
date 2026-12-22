import type { Metadata } from "next";
import Link from "next/link";
import { cfg } from "@/lib/config";
import { pageMeta } from "@/lib/seo";

export const metadata: Metadata = pageMeta({
  origin: cfg().webOrigin,
  path: "/vi/xoa-du-lieu",
  title: "Hướng dẫn xóa dữ liệu",
  description: "Cách xóa lá số, người thân đã lưu, lịch sử câu hỏi và tài khoản, kể cả khi bạn đăng nhập bằng Facebook hoặc Google.",
});

/** Data-deletion instructions (required by Meta for Facebook Login; linked from the privacy page). */
export default function DataDeletionPage() {
  return (
    <main className="legal">
      <h1>Hướng dẫn xóa dữ liệu</h1>
      <p className="updated">Cập nhật ngày 20/12/2026</p>

      <h2>Xóa ngay trên trang</h2>
      <ol>
        <li>
          Đăng nhập, mở <Link href="/vi/tai-khoan">Tài khoản</Link>.
        </li>
        <li>Bấm &quot;Xóa lá số&quot; để xóa ngày giờ sinh đã lưu và đường dẫn chia sẻ.</li>
        <li>
          Ở mục Người thân, bấm &quot;Xóa&quot; ở thẻ từng người để xóa ngày giờ sinh của họ (&quot;Xóa lá số&quot; không xóa
          người thân). Người thân đã khóa sau câu hỏi đầu tiên về họ không xóa riêng được: họ được xóa cùng tài khoản
          (mục bên dưới).
        </li>
        <li>
          Mở <Link href="/vi/lich-su">Bài đã hỏi</Link> và bấm xóa lịch sử để xóa mọi câu hỏi và câu trả lời.
        </li>
        <li>Bấm &quot;Gỡ liên kết&quot; ở Facebook hoặc Google để chúng tôi không còn giữ mã tài khoản của dịch vụ đó.</li>
      </ol>

      <h2 id="xoa-tai-khoan">Xóa cả tài khoản</h2>
      <p>
        Gửi yêu cầu qua kênh liên hệ ghi ở <Link href="/vi/chinh-sach-rieng-tu">Chính sách riêng tư</Link>, kèm tên
        đăng nhập (hoặc email che bớt hiển thị ở trang Tài khoản). Chúng tôi xóa tài khoản, tên đăng nhập, email, mã
        Facebook/Google đã liên kết, lá số, người thân đã lưu (kể cả người đã khóa) và lịch sử câu hỏi trong vòng 30
        ngày. Sổ giao dịch thanh toán được giữ
        theo thời hạn kế toán bắt buộc, không kèm ngày giờ sinh.
      </p>

      <h2>Gỡ ứng dụng khỏi Facebook</h2>
      <p>
        Trên Facebook: Cài đặt và quyền riêng tư → Cài đặt → Ứng dụng và trang web → chọn ứng dụng của chúng tôi → Gỡ.
        Facebook sẽ ngừng chia sẻ thông tin với chúng tôi. Để xóa dữ liệu đã lưu ở đây, làm theo các bước bên trên.
      </p>

      <h2>Chúng tôi lưu gì từ Facebook</h2>
      <p>
        Chỉ mã người dùng của ứng dụng (không phải trang cá nhân), tên hiển thị và email nếu bạn cho phép. Không lưu
        ảnh, bạn bè, bài viết hay mã truy cập.
      </p>
    </main>
  );
}
