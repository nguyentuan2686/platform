// The admin sidebar's icons: inline SVG strokes (no icon font, no network), drawn in currentColor.

export type AdminIconName = "dashboard" | "traffic" | "users" | "payments" | "qa" | "system" | "menu" | "close";

const PATHS: Record<AdminIconName, string> = {
  dashboard: "M4 4h7v7H4zM13 4h7v4h-7zM13 10h7v10h-7zM4 13h7v7H4z",
  traffic: "M3 17l5-6 4 4 8-9M15 6h5v5",
  users: "M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM2 21c0-3.9 3.1-7 7-7s7 3.1 7 7M16 3.5a4 4 0 0 1 0 7.5M18 14.5c2.3.8 4 3.2 4 6.5",
  payments: "M3 6h18v12H3zM3 10h18M7 15h4",
  qa: "M4 5h16v11H9l-5 4zM9 9h6M9 12h4",
  system: "M3 12h4l3-7 4 14 3-7h4",
  menu: "M4 7h16M4 12h16M4 17h16",
  close: "M6 6l12 12M18 6L6 18",
};

/** A 20px line icon; decorative (aria-hidden): the link or button next to it carries the name. */
export function AdminIcon({ name }: { name: AdminIconName }) {
  return (
    <svg className="adm-icon" viewBox="0 0 24 24" width="20" height="20" aria-hidden="true" focusable="false">
      <path d={PATHS[name]} fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  );
}
