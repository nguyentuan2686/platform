import type { ReactNode } from "react";
import "@/styles/admin.css";

/** The admin console's styles (sidebar, KPI cards, charts, tables), loaded only under /vi/quan-tri. Each page checks requireAdmin itself. */
export default function AdminLayout({ children }: { children: ReactNode }) {
  return children;
}
