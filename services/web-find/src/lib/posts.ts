/** Post shapes from find-svc (via the BFF) and the pure display rules shared by server pages and client components. */

export type Domain = "LOST_ITEM" | "PET" | "PURPOSE" | "ROOMMATE";
export type Side = "LOST" | "FOUND" | "SEEK";
export type PostStatus = "OPEN" | "RESOLVED" | "EXPIRED" | "HIDDEN";

export type PostLocation = {
  province_new: string; province_old?: string; ward?: string; landmarks?: string[]; lat?: number; lng?: number;
};

export type PostView = {
  id: string; domain: Domain; side: Side; title: string; description?: string; location: PostLocation;
  event_date?: string; date_from?: string; date_to?: string; status: PostStatus; expires_at: string;
  attributes: Record<string, unknown>; images: { id: string }[]; mine: boolean; created_at: string;
};

export type PostSummary = {
  id: string; domain: Domain; side: Side; title: string; province_new?: string; status: PostStatus;
  created_at: string; thumbnail_image_id?: string;
};

export type PostPage = { items: PostSummary[]; next_cursor?: string };

export type DomainInfo = { domain: Domain; slug: string; label: string; emoji: string; sides: Side[] };

export const domains: DomainInfo[] = [
  { domain: "LOST_ITEM", slug: "do-that-lac", label: "Đồ thất lạc", emoji: "🔑", sides: ["LOST", "FOUND"] },
  { domain: "PET", slug: "vat-nuoi", label: "Vật nuôi", emoji: "🐾", sides: ["LOST", "FOUND"] },
  { domain: "PURPOSE", slug: "cung-muc-dich", label: "Cùng mục đích", emoji: "🎒", sides: ["SEEK"] },
  { domain: "ROOMMATE", slug: "o-ghep", label: "Ở ghép", emoji: "🏠", sides: ["SEEK"] },
];

export const domainBySlug = (slug: string) => domains.find((d) => d.slug === slug);
export const domainInfo = (domain: Domain) => domains.find((d) => d.domain === domain)!;

export function sideLabel(domain: Domain, side: Side) {
  if (side === "LOST") return "Mất";
  if (side === "FOUND") return domain === "PET" ? "Thấy" : "Nhặt được";
  return "Tìm";
}

export const statusLabels: Record<PostStatus, string> = {
  OPEN: "Đang mở", RESOLVED: "Đã tìm thấy", EXPIRED: "Hết hạn", HIDDEN: "Đang bị ẩn",
};

/** A province hit of GET /api/catalog/provinces. */
export type ProvinceHit = { code: string; name: string; new_code?: string; new_name?: string; old: boolean };

/** The catalog search text that finds a province code (codes are the accent-free names joined by "-"). */
export const provinceQuery = (code: string) => code.replace(/-/g, " ");

/** The display name of `code` among search hits, if the catalog returned it. */
export const pickProvince = (code: string, hits: ProvinceHit[]) => hits.find((h) => h.code === code)?.name;

/** Every province code a post or a list needs a name for. */
export function provinceCodes(location?: PostLocation, attributes?: Record<string, unknown>): string[] {
  const codes = [location?.province_new, location?.province_old, attributes?.hometown_province];
  return codes.filter((c): c is string => typeof c === "string" && c.length > 0);
}

const nameOf = (code: string, names: ReadonlyMap<string, string>) => names.get(code) ?? code;

/** "Vĩnh Phúc (nay thuộc Phú Thọ)" for a pre-merger province, else the new name; ward first and landmarks after. */
export function provinceText(location: PostLocation, names: ReadonlyMap<string, string>) {
  const { province_new: current, province_old: old } = location;
  const province = old && old !== current
    ? `${nameOf(old, names)} (nay thuộc ${nameOf(current, names)})`
    : nameOf(current, names);
  const place = location.ward ? `${location.ward}, ${province}` : province;
  return location.landmarks?.length ? `${place} · gần ${location.landmarks.join(", ")}` : place;
}

/** The merged dictionary document of GET /api/catalog/dictionary. */
export type Dictionary = Record<string, unknown>;
type Entry = { code?: unknown; label?: unknown; breeds?: unknown; subtopics?: unknown };

const entries = (value: unknown): Entry[] => (Array.isArray(value) ? value.filter((e) => e && typeof e === "object") : []);

/** The label of `code` in a dictionary list (one level of `breeds`/`subtopics` included), else the code itself. */
function label(list: unknown, code: unknown, nested?: "breeds" | "subtopics"): string {
  const text = String(code);
  for (const entry of entries(list)) {
    if (entry.code === code && typeof entry.label === "string") return entry.label;
    if (nested) {
      const inner = entries(entry[nested]).find((e) => e.code === code);
      if (inner && typeof inner.label === "string") return inner.label;
    }
  }
  return text;
}

export function formatDate(value: string) {
  const day = value.length > 10 ? new Date(Date.parse(value) + 7 * 3600_000).toISOString().slice(0, 10) : value;
  const [y, m, d] = day.split("-");
  return `${d}/${m}/${y}`;
}

const money = (n: number) => String(Math.round(n)).replace(/\B(?=(\d{3})+(?!\d))/g, ".") + " ₫";
const num = (v: unknown) => (typeof v === "number" && Number.isFinite(v) ? v : undefined);

function range(min: unknown, max: unknown, unit: (n: number) => string, zeroIsEmpty = false) {
  const keep = (v: unknown) => { const n = num(v); return n === undefined || (zeroIsEmpty && n === 0) ? undefined : n; };
  const lo = keep(min); const hi = keep(max);
  if (lo !== undefined && hi !== undefined) return `${unit(lo)} – ${unit(hi)}`;
  if (lo !== undefined) return `từ ${unit(lo)}`;
  if (hi !== undefined) return `đến ${unit(hi)}`;
  return undefined;
}

const genders: Record<string, string> = { ANY: "Không yêu cầu", MALE: "Nam", FEMALE: "Nữ" };
const schedules: Record<string, string> = { EARLY: "Ngủ sớm, dậy sớm", LATE: "Ngủ muộn, dậy muộn" };
const smoking: Record<string, string> = { YES: "Có hút", NO: "Không hút", INTOLERANT: "Không chấp nhận khói thuốc" };
const pets: Record<string, string> = { YES: "Có nuôi", NO: "Không nuôi", INTOLERANT: "Không chấp nhận vật nuôi" };
const yesNo = (v: unknown, no = "Không") => (v === true ? "Có" : v === false ? no : undefined);
const text = (v: unknown) => (typeof v === "string" && v.trim() ? v : typeof v === "number" ? String(v) : undefined);
const pick = (map: Record<string, string>, v: unknown) => (typeof v === "string" ? map[v] ?? v : undefined);

export type AttributeRow = { label: string; value: string };

/** The attributes of a post as Vietnamese label/value rows, in a fixed order; unknown keys are skipped. */
export function attributeRows(domain: Domain, a: Record<string, unknown>, dictionary: Dictionary | undefined,
  names: ReadonlyMap<string, string>): AttributeRow[] {
  const d = dictionary ?? {};
  const has = (k: string) => a[k] !== undefined && a[k] !== null && a[k] !== "";
  const rows: [string, string | undefined][] = [];
  const colour = () => (has("color") ? label(d.colors, a.color) : undefined);
  if (domain === "LOST_ITEM") {
    rows.push(["Loại đồ", has("category") ? label(d.item_categories, a.category) : undefined], ["Màu", colour()],
      ["Chất liệu", has("material") ? label(d.materials, a.material) : undefined], ["Hiệu", text(a.brand)]);
  } else if (domain === "PET") {
    rows.push(["Loài", has("species") ? label(d.species, a.species) : undefined],
      ["Giống", has("breed") ? label(d.species, a.breed, "breeds") : undefined], ["Màu", colour()],
      ["Đặc điểm", text(a.marks)], ["Vòng cổ", yesNo(a.collar)], ["Tên", text(a.pet_name)]);
  } else if (domain === "PURPOSE") {
    rows.push(["Chủ đề", has("topic") ? label(d.purpose_topics, a.topic, "subtopics") : undefined],
      ["Chủ đề con", has("subtopic") ? label(d.purpose_topics, a.subtopic, "subtopics") : undefined],
      ["Số người cần", text(a.people_needed)], ["Giới tính mong muốn", pick(genders, a.want_gender)],
      ["Độ tuổi", range(a.age_min, a.age_max, String)?.replace(" – ", "–")], ["Trình độ", text(a.level)],
      ["Ngân sách", range(a.budget_min, a.budget_max, money)], ["Phương tiện", text(a.transport)],
      ["Môn học", text(a.subject)], ["Lớp", text(a.grade)]);
  } else {
    const areas = Array.isArray(a.areas) ? a.areas.filter((x) => typeof x === "string").join(", ") : undefined;
    rows.push(["Khu vực", areas || undefined], ["Bán kính", num(a.radius_km) ? `${a.radius_km} km` : undefined],
      ["Giới tính mong muốn", pick(genders, a.want_gender)], ["Ngân sách", range(a.budget_min, a.budget_max, money, true)],
      ["Ngày dọn vào", typeof a.move_in_date === "string" ? formatDate(a.move_in_date) : undefined],
      ["Đã có phòng", yesNo(a.has_room, "Chưa")], ["Trường", text(a.school)],
      ["Quê quán", typeof a.hometown_province === "string" ? nameOf(a.hometown_province, names) : undefined],
      ["Mức gọn gàng", num(a.cleanliness) ? `${a.cleanliness}/5` : undefined], ["Giờ giấc", pick(schedules, a.schedule)],
      ["Hút thuốc", pick(smoking, a.smoking)], ["Vật nuôi", pick(pets, a.pets)]);
  }
  return rows.filter((r): r is [string, string] => r[1] !== undefined).map(([l, value]) => ({ label: l, value }));
}

/** The date lines of a post: when it happened (or the planned period) and when it was posted. */
export function postDates(post: Pick<PostView, "domain" | "side" | "event_date" | "date_from" | "date_to" | "created_at" | "expires_at">): AttributeRow[] {
  const rows: AttributeRow[] = [];
  if (post.event_date) {
    const what = post.side === "FOUND" ? (post.domain === "PET" ? "Ngày thấy" : "Ngày nhặt được") : (post.domain === "PET" ? "Ngày lạc" : "Ngày mất");
    rows.push({ label: what, value: formatDate(post.event_date) });
  }
  if (post.date_from && post.date_to) rows.push({ label: "Thời gian", value: `${formatDate(post.date_from)} – ${formatDate(post.date_to)}` });
  rows.push({ label: "Ngày đăng", value: formatDate(post.created_at) }, { label: "Hết hạn", value: formatDate(post.expires_at) });
  return rows;
}
