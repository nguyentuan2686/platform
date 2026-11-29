/** The site's sections: the desktop top menu shows all of them, the phone tab bar the first four plus "Thêm". */
export type NavItem = { key: string; label: string; glyph: string; href: string; also?: string[]; exact?: boolean };

export const NAV: NavItem[] = [
  { key: "home", label: "Trang chủ", glyph: "宅", href: "/vi", exact: true },
  { key: "today", label: "Hôm nay", glyph: "今", href: "/vi/hom-nay" },
  { key: "chart", label: "Lá số", glyph: "命", href: "/vi/la-so" },
  { key: "ask", label: "Hỏi thầy", glyph: "問", href: "/vi/hoi", also: ["/vi/lich-su"] },
  { key: "numbers", label: "Xem số", glyph: "數", href: "/vi/xem-so" },
  { key: "year", label: "Tử vi 2027", glyph: "年", href: "/vi/tu-vi-2027" },
  { key: "learn", label: "Kiến thức", glyph: "書", href: "/vi/kien-thuc" },
  { key: "buy", label: "Nạp lượt", glyph: "錢", href: "/vi/mua", also: ["/vi/thanh-toan"] },
  { key: "account", label: "Tài khoản", glyph: "我", href: "/vi/tai-khoan" },
];

/** On phones: these four get a tab, the rest go under "Thêm". */
export const TAB_KEYS = ["home", "today", "chart", "ask"];

/** A section owns its page and the pages below it (a reading under /vi/hoi); Trang chủ only /vi itself. */
export function isActive(item: NavItem, pathname: string): boolean {
  const own = (p: string) => pathname === p || (!item.exact && pathname.startsWith(`${p}/`));
  return own(item.href) || (item.also?.some(own) ?? false);
}
