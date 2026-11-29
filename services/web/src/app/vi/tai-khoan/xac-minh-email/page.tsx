import type { Metadata } from "next";
import Link from "next/link";
import { verifyEmailAction } from "../actions";
import "@/styles/auth.css";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Xác minh email", robots: { index: false, follow: false } };

type Search = Promise<{ token?: string | string[]; "ket-qua"?: string | string[] }>;
const TOKEN = /^[A-Za-z0-9_-]{43}$/;

const RESULT: Record<string, string> = {
  ok: "Email đã được xác minh. Từ giờ con có thể lấy lại mật khẩu qua email.",
  "da-dung": "Email này đã thuộc một tài khoản khác nên chưa gắn được.",
  "het-han": "Link đã hết hạn hoặc đã dùng. Con đặt lại email trong Tài khoản để nhận link mới.",
  loi: "Lão Thiên Cơ cần một lát. Con thử lại sau ít phút nhé.",
};

/** The verification link lands here; a GET does nothing, the button POSTs the token. */
export default async function VerifyEmailPage({ searchParams }: { searchParams: Search }) {
  const sp = await searchParams;
  const result = typeof sp["ket-qua"] === "string" ? RESULT[sp["ket-qua"]] : undefined;
  const token = typeof sp.token === "string" && TOKEN.test(sp.token) ? sp.token : null;
  return (
    <main className="login">
      <h1 className="h-display">Xác minh email</h1>
      {result ? (
        <>
          <p className="auth-note" role="status">
            {result}
          </p>
          <Link href="/vi/tai-khoan" className="btn btn-ghost">
            Về Tài khoản
          </Link>
        </>
      ) : token ? (
        <form action={verifyEmailAction} className="slip">
          <input type="hidden" name="token" value={token} />
          <button type="submit" className="btn">
            Xác minh email này
          </button>
        </form>
      ) : (
        <p className="lead">Link không đúng.</p>
      )}
    </main>
  );
}
