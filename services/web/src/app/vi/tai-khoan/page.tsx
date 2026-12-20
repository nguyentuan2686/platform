import type { Metadata } from "next";
import Link from "next/link";
import { DeleteChart } from "@/components/DeleteChart";
import { ProfileCard, type ChartSummary } from "@/components/ProfileCard";
import { ADMIN_BALANCE } from "@/lib/adminBalance";
import { degradeOrThrow } from "@/lib/degrade";
import { getProfile, listRelatives, loginMethods, type LoginMethods, type Profile, type Relation, type Relative } from "@/lib/identity";
import { isRelation } from "@/lib/relatives";
import { RelativesCard } from "@/components/RelativesCard";
import { LoginMethodsSection } from "@/components/LoginMethodsSection";
import { cfg } from "@/lib/config";
import "@/styles/auth.css";
import { hourLabel } from "@/lib/labels";
import { activePass, PASS_NAME, passEnds } from "@/lib/pass";
import { getViewer } from "@/lib/session";
import { getChart } from "@/lib/upstream";
import { changeCalendar, logoutAction } from "./actions";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Tài khoản", robots: { index: false, follow: false } };

/** giờ and năm can chi from chart-svc; chart trouble hides them only (logged by http.ts). */
async function summary(p: Profile): Promise<ChartSummary> {
  try {
    const c = await getChart({ ...p.birth, calendar: p.calendar });
    return { hour: hourLabel(c.hourBranch), year: c.yearCanChi.nameVi };
  } catch (e) {
    degradeOrThrow(e, "account-chart");
    return null;
  }
}

/** The login methods; identity trouble hides the section only (logged by http.ts). */
async function methodsOf(token: string): Promise<LoginMethods | null> {
  try {
    return await loginMethods(token);
  } catch (e) {
    degradeOrThrow(e, "account-login-methods");
    return null;
  }
}

/** The saved relatives; identity trouble hides the list only (logged by http.ts). */
async function relativesOf(token: string): Promise<Relative[] | null> {
  try {
    return await listRelatives(token);
  } catch (e) {
    degradeOrThrow(e, "account-relatives");
    return null;
  }
}

type Search = Promise<Record<string, string | string[] | undefined>>;
const one = (v: string | string[] | undefined) => (typeof v === "string" ? v : undefined);

/** The one-line notice key from the query a link, unlink or reset left. */
function noticeOf(sp: Awaited<Search>): string | undefined {
  const linked = one(sp["lien-ket"]);
  if (linked === "google" || linked === "facebook") return linked;
  const loi = one(sp.loi);
  if (loi === "lien-ket") {
    const why = one(sp["ly-do"]);
    return why === "da-dung" || why === "da-co" ? `lien-ket-${why}` : "lien-ket";
  }
  if (loi === "cach-cuoi") return loi;
  if (one(sp["mat-khau"]) === "moi") return "mat-khau-moi";
  return undefined;
}

/**
 * "Thêm thông tin" of a Q&A choice: /vi/tai-khoan?them=<relation>&next=/vi/hoi opens "Thêm người thân" on
 * that relation (any or none when it is not one) and returns to the ask page once saved. Only /vi/hoi.
 */
function addFromAsk(sp: Awaited<Search>): { relation: Relation | null; next: "/vi/hoi" } | undefined {
  if (one(sp.next) !== "/vi/hoi") return undefined;
  const them = one(sp.them);
  return { relation: isRelation(them) ? them : null, next: "/vi/hoi" };
}

function LoginInvite() {
  return (
    <main className="login">
      <span className="stamp stamp-lg" aria-hidden="true">
        命
      </span>
      <h1 className="h-display">Lưu lá số và nạp lượt</h1>
      <p className="lead">Tạo tài khoản để giữ lá số, lịch sử bài luận và số lượt. Tặng 1 lượt cho lần đầu.</p>
      <Link href="/vi/dang-nhap?next=/vi/tai-khoan" className="btn">
        Đăng nhập
      </Link>
    </main>
  );
}

export default async function AccountPage({ searchParams }: { searchParams: Search }) {
  const viewer = await getViewer();
  if (viewer.kind !== "account") return <LoginInvite />;
  const profile = await getProfile(viewer.token);
  const chart = profile ? await summary(profile) : null;
  const methods = await methodsOf(viewer.token);
  const relatives = await relativesOf(viewer.token);
  const sp = await searchParams;
  const c = cfg();
  const { credits, admin } = viewer.entitlements;
  const pass = admin ? null : activePass(viewer.entitlements);

  return (
    <main className="account">
      <h1 className="h-display">Tài khoản</h1>
      <p className="account-email">{viewer.emailMasked || methods?.username}</p>
      {profile ? (
        <>
          <ProfileCard profile={profile} chart={chart} />
          <div className="account-actions">
            <form action={changeCalendar}>
              <button type="submit" className="tag">
                Đổi lịch ({profile.calendar === "VN" ? "sang lịch Trung Hoa" : "sang lịch Việt"})
              </button>
            </form>
            <DeleteChart />
          </div>
        </>
      ) : (
        <p className="saved-chart">
          <Link href="/vi" className="btn btn-ghost">
            Lập lá số
          </Link>
        </p>
      )}
      <RelativesCard relatives={relatives} notice={one(sp.loi) === "nguoi-than-khoa" ? "locked" : undefined} add={addFromAsk(sp)} />
      <div className="list-item">
        <div>
          <div className="t">Số lượt còn lại</div>
          <div className="s">Lượt không hết hạn</div>
        </div>
        <span className="r">{admin ? ADMIN_BALANCE : `${credits} lượt`}</span>
      </div>
      {pass && (
        <div className="list-item account-pass">
          <div>
            <div className="t">{PASS_NAME[pass.kind]}</div>
            <div className="s">Hiệu lực {passEnds(pass)} · dùng trước lượt lẻ</div>
          </div>
          <span className="r">{pass.questions_left === null ? "Không giới hạn" : `Còn ${pass.questions_left} câu`}</span>
        </div>
      )}
      <nav className="account-links" aria-label="Thanh toán">
        <Link href="/vi/mua" className="tag">
          Nạp lượt
        </Link>
        <Link href="/vi/lich-su" className="tag">
          Bài đã hỏi
        </Link>
        <Link href="/vi/tai-khoan/giao-dich" className="tag">
          Giao dịch
        </Link>
      </nav>
      <LoginMethodsSection
        methods={methods}
        providers={{ google: c.googleLogin, facebook: c.facebookLogin }}
        emailEnabled={c.emailReset}
        notice={noticeOf(sp)}
        displayName={viewer.displayName}
      />
      <form action={logoutAction} className="logout">
        <button type="submit" className="btn btn-ghost">
          Đăng xuất
        </button>
      </form>
    </main>
  );
}
