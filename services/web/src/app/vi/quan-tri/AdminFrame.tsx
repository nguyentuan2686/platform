import type { ReactNode } from "react";
import { AdminIcon } from "@platform/web-core/ui/AdminIcon";
import { AdminShell } from "@platform/web-core/ui/AdminShell";
import { cfg } from "@/lib/config";
import { ADMIN_HOME, ADMIN_NAV_LABEL, ADMIN_SECTIONS } from "./admin";
import { grafanaUrl } from "./consoleLabels";

/**
 * Every admin page's frame: the sidebar with the console's sections (with open-item counts where the page knows them)
 * and the Grafana link of prod. Pages call requireAdmin() first.
 */
export function AdminFrame({
  current,
  title,
  badges = {},
  extra,
  children,
}: {
  current?: string;
  title?: string;
  /** Open items per section key, e.g. { qa: 3 }. */
  badges?: Partial<Record<string, number>>;
  extra?: readonly { label: string; href: string }[];
  children?: ReactNode;
}) {
  const grafana = grafanaUrl(cfg().webOrigin);
  return (
    <AdminShell
      sections={ADMIN_SECTIONS.map((s) => ({ ...s, badge: badges[s.key] }))}
      current={current}
      title={title}
      extra={extra}
      label={ADMIN_NAV_LABEL}
      menuLabel="Mở menu quản trị"
      brand={{ label: "Lão Thiên Cơ", href: ADMIN_HOME, mark: "印" }}
      footer={
        <>
          <p>Hệ thống</p>
          {grafana ? (
            <a href={grafana} target="_blank" rel="noopener noreferrer">
              <AdminIcon name="system" />
              Giám sát (Grafana)
            </a>
          ) : (
            <p>Grafana chỉ có trên bản chạy thật.</p>
          )}
        </>
      }
    >
      {children}
    </AdminShell>
  );
}
