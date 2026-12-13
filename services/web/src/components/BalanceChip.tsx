import Link from "next/link";
import { ADMIN_BALANCE } from "@/lib/adminBalance";
import { degradeOrThrow } from "@/lib/degrade";
import { activePass, passLabel, passPays } from "@/lib/pass";
import { getViewer, type Viewer } from "@/lib/session";
import "@/styles/viewer.css";

/**
 * Header balance: an account's credits, or its pass with the questions left while the pass pays (a used-up pass
 * shows the credits that pay now), after its name (display_name, else the username; none for a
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
  const running = activePass({ pass });
  const label = admin ? ADMIN_BALANCE : running && passPays({ pass }) ? passLabel(running) : `Còn ${credits} lượt`;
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
