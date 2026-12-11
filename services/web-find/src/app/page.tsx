import Link from "next/link";
import { appName } from "@/lib/site";

export default function Home() {
  return <section className="panel">
    <h1>{appName()}</h1>
    <p>Tìm lại đồ thất lạc, thú cưng đi lạc, bạn cùng mục đích và người ở ghép quanh bạn.</p>
    <div className="action-row">
      <Link className="button" href="/dang-ky">Tạo tài khoản</Link>
      <Link className="button secondary" href="/dang-nhap">Đăng nhập</Link>
    </div>
  </section>;
}
