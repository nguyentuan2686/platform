import "server-only";
import "@/lib/site";
import type { AdminSection } from "@platform/web-core/ui/AdminShell";

/** 404 for everyone but an admin account, and when ADMIN_API_TOKEN is unset (the core's guard). */
export { requireAdmin } from "@platform/web-core/admin";

/** The tử vi admin sections plugged into the core's AdminShell: the payments queue and the Hỏi đáp review. */
export const ADMIN_SECTIONS: readonly AdminSection[] = [
  { key: "payments", label: "Thanh toán", href: "/vi/quan-tri" },
  { key: "qa", label: "Hỏi đáp", href: "/vi/quan-tri/hoi-dap" },
];

/** Accessible name of the admin tab list. */
export const ADMIN_NAV_LABEL = "Mục quản trị";
