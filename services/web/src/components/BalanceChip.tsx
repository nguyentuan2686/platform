import Link from "next/link";
import { ADMIN_BALANCE } from "@/lib/adminBalance";
import { degradeOrThrow } from "@/lib/degrade";
import { getViewer, type Viewer } from "@/lib/session";
import "@/styles/viewer.css";

const PASS_LABEL = { MONTH: "Thẻ tháng", YEAR: "Thẻ năm" } as const;

/**
 * Header balance: an account's credits or active pass, after its name (display_name, else the username; none for a
 * guest); guests and anonymous viewers get the login link.
 */
export async function BalanceChip() {
  let viewer: Viewer;
  try {
    viewer = await getViewer();
  } catch (e) {
    degradeOrThrow(e, "balance-chip"); // a bug rethrows; identity trouble is logged and hides the chip
    return null;
  }
  if (viewer.kind !== "account") {
    return (
      <Link href="/vi/dang-nhap" className="balance-chip">
        Đăng nhập
      </Link>
    );
  }
  const { credits, pass, admin } = viewer.entitlements;
  const activePass = pass && Date.parse(pass.ends_at) > Date.now() ? pass : null;
  const label = admin ? ADMIN_BALANCE : activePass ? PASS_LABEL[activePass.kind] : `Còn ${credits} lượt`;
  const chip = <span className="balance-chip">{label}</span>;
  const name = viewer.displayName?.trim() || viewer.username?.trim() || "";
  if (!name) return chip;
  return (
    <span className="viewer-badge">
      <Link href="/vi/tai-khoan" className="header-name" title={name}>
        {name}
      </Link>
      {chip}
    </span>
  );
}
