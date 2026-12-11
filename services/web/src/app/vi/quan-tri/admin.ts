import "server-only";
import "@/lib/site";
import type { AdminSection } from "@platform/web-core/ui/AdminShell";

/** 404 for everyone but an admin account, and when ADMIN_API_TOKEN is unset (the core's guard). */
export { requireAdmin } from "@platform/web-core/admin";

export const ADMIN_HOME = "/vi/quan-tri";

/** The tử vi admin console's sections, plugged into the core's AdminShell (sidebar). */
export const ADMIN_SECTIONS: readonly AdminSection[] = [
  { key: "home", label: "Tổng quan", href: ADMIN_HOME, icon: "dashboard" },
  { key: "traffic", label: "Truy cập", href: "/vi/quan-tri/truy-cap", icon: "traffic" },
  { key: "users", label: "Người dùng", href: "/vi/quan-tri/nguoi-dung", icon: "users" },
  { key: "payments", label: "Thanh toán", href: "/vi/quan-tri/thanh-toan", icon: "payments" },
  { key: "qa", label: "Hỏi đáp", href: "/vi/quan-tri/hoi-dap", icon: "qa" },
];

/** Accessible name of the admin section links. */
export const ADMIN_NAV_LABEL = "Mục quản trị";
