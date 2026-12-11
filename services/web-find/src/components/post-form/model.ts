/**
 * Pure rules of the posting forms: the form values, the client-side checks that mirror find-svc's
 * PostValidator (required fields and limits), the request body of POST/PUT /find/posts, and the
 * mapping of server field errors to Vietnamese messages next to the fields.
 */
import type { Dictionary, Domain, PostView } from "@/lib/posts";

export type Collar = "" | "yes" | "no";

export type FormValues = {
  side: string; title: string; description: string;
  provinceNew: string; provinceOld: string; provinceName: string;
  ward: string; landmarks: string[]; lat: string; lng: string;
  eventDate: string; dateFrom: string; dateTo: string;
  category: string; color: string; material: string; brand: string;
  species: string; breed: string; marks: string; collar: Collar; petName: string;
  topic: string; subtopic: string; peopleNeeded: string; wantGender: string; ageMin: string; ageMax: string; level: string;
  budgetMin: string; budgetMax: string; transport: string; subject: string; grade: string;
  areas: string; radiusKm: string; moveInDate: string; hasRoom: boolean; school: string; hometown: string; hometownName: string;
  cleanliness: string; schedule: string; smoking: string; pets: string;
  docNumber: string; docHolder: string;
};

/** Field key (a FormValues key, "province", "location" or "form") -> message. */
export type Errors = Record<string, string>;

export const LIMITS = { text: 80, title: 120, description: 2000, landmarks: 5, areas: 10, doc: 64, holder: 120, imageBytes: 10 * 1024 * 1024, images: 4 };
export const IMAGE_TYPES = ["image/jpeg", "image/png", "image/webp"];

export function emptyValues(domain: Domain): FormValues {
  return {
    side: domain === "PURPOSE" || domain === "ROOMMATE" ? "SEEK" : "", title: "", description: "",
    provinceNew: "", provinceOld: "", provinceName: "", ward: "", landmarks: [""], lat: "", lng: "",
    eventDate: "", dateFrom: "", dateTo: "", category: "", color: "", material: "", brand: "",
    species: "", breed: "", marks: "", collar: "", petName: "",
    topic: "", subtopic: "", peopleNeeded: "", wantGender: "", ageMin: "", ageMax: "", level: "",
    budgetMin: "", budgetMax: "", transport: "", subject: "", grade: "",
    areas: "", radiusKm: "", moveInDate: "", hasRoom: false, school: "", hometown: "", hometownName: "",
    cleanliness: "", schedule: "", smoking: "", pets: "", docNumber: "", docHolder: "",
  };
}

// ---- dates (find-svc counts days in Asia/Ho_Chi_Minh, UTC+7 without DST) ----

export const todayVN = (now = Date.now()) => new Date(now + 7 * 3600_000).toISOString().slice(0, 10);
export function addDays(day: string, days: number) {
  const d = new Date(day + "T00:00:00Z");
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}
const daysBetween = (from: string, to: string) => Math.round((Date.parse(to) - Date.parse(from)) / 86_400_000);
const addYears = (day: string, years: number) => `${Number(day.slice(0, 4)) + years}${day.slice(4)}`;

// ---- dictionary ----

export type DictItem = { code: string; label: string; group?: string; kind?: string; synonyms?: string[]; breeds?: DictItem[]; subtopics?: DictItem[] };

export function dictList(dictionary: Dictionary | undefined, key: string): DictItem[] {
  const value = dictionary?.[key];
  return Array.isArray(value)
    ? value.filter((e): e is DictItem => !!e && typeof e === "object" && typeof e.code === "string" && typeof e.label === "string")
    : [];
}

const fold = (s: string) => s.normalize("NFD").replace(/[̀-ͯ]/g, "").replace(/đ/g, "d").replace(/Đ/g, "D").toLowerCase().trim();

export const groupLabels: Record<string, string> = {
  DOCUMENT: "Giấy tờ", WALLET_BAG: "Ví / túi", ELECTRONICS: "Đồ điện tử", JEWELRY_WATCH: "Trang sức / đồng hồ", KEYS: "Chìa khóa",
  VEHICLE: "Xe cộ", PERSONAL: "Đồ cá nhân", CHILD: "Đồ trẻ em", OTHER: "Khác",
};
export const kindLabels: Record<string, string> = { TRAVEL: "Du lịch", STUDY: "Học nhóm", ACTIVITY: "Hoạt động" };

/** Item categories grouped in dictionary order, filtered by a typed query against label and synonyms. */
export function categoryGroups(dictionary: Dictionary | undefined, query: string) {
  const q = fold(query);
  const groups: { group: string; label: string; items: DictItem[] }[] = [];
  for (const item of dictList(dictionary, "item_categories")) {
    if (q && ![item.label, ...(item.synonyms ?? [])].some((s) => fold(s).includes(q))) continue;
    const group = item.group ?? "OTHER";
    let entry = groups.find((g) => g.group === group);
    if (!entry) groups.push(entry = { group, label: groupLabels[group] ?? group, items: [] });
    entry.items.push(item);
  }
  return groups;
}

export const isDocument = (dictionary: Dictionary | undefined, category: string) =>
  dictList(dictionary, "item_categories").some((c) => c.code === category && c.group === "DOCUMENT");

export const breedsOf = (dictionary: Dictionary | undefined, species: string) =>
  dictList(dictionary, "species").find((s) => s.code === species)?.breeds ?? [];

export const subtopicsOf = (dictionary: Dictionary | undefined, topic: string) =>
  dictList(dictionary, "purpose_topics").find((t) => t.code === topic)?.subtopics ?? [];

// ---- client checks (mirror PostValidator) ----

type Ctx = { step: 1 | 2; today: string; document?: boolean };

const blank = (v: string) => v.trim() === "";
const numberOf = (v: string) => (blank(v) ? undefined : Number(v));
const intIn = (v: string, lo: number, hi: number) => { const n = numberOf(v); return n === undefined || (Number.isInteger(n) && n >= lo && n <= hi); };

/** Errors of step 1 (required fields) or of both steps (step 2 adds the limits of optional fields). */
export function validate(domain: Domain, v: FormValues, ctx: Ctx): Errors {
  const e: Errors = {};
  const { today } = ctx;
  if (domain === "LOST_ITEM" || domain === "PET") {
    if (!v.side) e.side = "Chọn loại tin.";
    if (domain === "LOST_ITEM" && !v.category) e.category = "Chọn loại đồ.";
    if (domain === "PET" && !v.species) e.species = "Chọn loài.";
  }
  if (domain === "PURPOSE" && !v.topic) e.topic = "Chọn chủ đề.";
  if (!v.provinceNew) e.province = "Chọn tỉnh/thành.";
  if (domain === "LOST_ITEM" || domain === "PET") {
    if (!v.eventDate) e.eventDate = "Chọn ngày.";
    else if (v.eventDate > today) e.eventDate = "Ngày không được ở tương lai.";
    else if (v.eventDate < addYears(today, -1)) e.eventDate = "Chỉ đăng tin trong vòng 1 năm.";
  }
  if (domain === "PURPOSE") {
    if (!v.dateFrom) e.dateFrom = "Chọn ngày bắt đầu.";
    if (!v.dateTo) e.dateTo = "Chọn ngày kết thúc.";
    else if (v.dateTo < today) e.dateTo = "Ngày kết thúc đã qua.";
    else if (v.dateFrom && v.dateTo < v.dateFrom) e.dateTo = "Ngày kết thúc phải sau ngày bắt đầu.";
    else if (v.dateFrom && daysBetween(v.dateFrom, v.dateTo) > 365) e.dateTo = "Tối đa 365 ngày.";
  }
  if (domain === "ROOMMATE") {
    const areas = splitAreas(v.areas);
    const pinned = !!v.lat && !!v.lng;
    if (areas.length > LIMITS.areas) e.areas = "Tối đa 10 khu vực.";
    else if (areas.some((a) => a.length > LIMITS.text)) e.areas = "Mỗi khu vực tối đa 80 ký tự.";
    else if (areas.length === 0 && !pinned) e.areas = "Nhập ít nhất một khu vực, hoặc dùng vị trí hiện tại.";
    if (!intIn(v.radiusKm, 1, 20)) e.radiusKm = "Bán kính từ 1 đến 20 km.";
    else if (areas.length === 0 && pinned && blank(v.radiusKm)) e.radiusKm = "Nhập bán kính 1–20 km.";
    if (!v.wantGender) e.wantGender = "Chọn giới tính mong muốn.";
    const max = numberOf(v.budgetMax);
    if (max === undefined || !(max > 0)) e.budgetMax = "Nhập ngân sách tối đa.";
    if (!v.moveInDate) e.moveInDate = "Chọn ngày dọn vào.";
    else if (v.moveInDate < addDays(today, -30) || v.moveInDate > addDays(today, 365)) e.moveInDate = "Chọn ngày trong khoảng 30 ngày trước đến 1 năm tới.";
  }
  if (ctx.step === 1) return e;

  const long = (key: keyof FormValues, max = LIMITS.text) => {
    const value = v[key];
    if (typeof value === "string" && value.trim().length > max) e[key] = `Tối đa ${max} ký tự.`;
  };
  long("title", LIMITS.title); long("description", LIMITS.description); long("ward");
  const landmarks = v.landmarks.map((l) => l.trim()).filter(Boolean);
  if (landmarks.length > LIMITS.landmarks) e.landmarks = "Tối đa 5 địa điểm.";
  else if (landmarks.some((l) => l.length > LIMITS.text)) e.landmarks = "Mỗi địa điểm tối đa 80 ký tự.";
  if (domain === "LOST_ITEM") {
    long("color"); long("material"); long("brand");
    if (ctx.document) {
      if (blank(v.docNumber)) { if (!blank(v.docHolder)) e.docNumber = "Nhập số giấy tờ khi đã nhập họ tên."; }
      else if (v.docNumber.length > LIMITS.doc) e.docNumber = `Tối đa ${LIMITS.doc} ký tự.`;
      else if (!/[0-9A-Za-z]/.test(v.docNumber)) e.docNumber = "Số giấy tờ cần có chữ hoặc số.";
      long("docHolder", LIMITS.holder);
    }
  }
  if (domain === "PET") { long("color"); long("marks"); long("petName"); }
  if (domain === "PURPOSE") {
    long("level"); long("transport"); long("subject"); long("grade");
    if (!intIn(v.peopleNeeded, 1, 50)) e.peopleNeeded = "Từ 1 đến 50 người.";
    if (!intIn(v.ageMin, 16, 99)) e.ageMin = "Tuổi từ 16 đến 99.";
    if (!intIn(v.ageMax, 16, 99)) e.ageMax = "Tuổi từ 16 đến 99.";
    else if (!e.ageMin && !blank(v.ageMin) && !blank(v.ageMax) && Number(v.ageMax) < Number(v.ageMin)) e.ageMax = "Phải từ mức tối thiểu trở lên.";
    budget(v, e);
  }
  if (domain === "ROOMMATE") {
    long("school", LIMITS.title);
    if (!blank(v.budgetMin) && !(Number(v.budgetMin) >= 0)) e.budgetMin = "Không được âm.";
    else if (!e.budgetMax && !blank(v.budgetMin) && Number(v.budgetMax) < Number(v.budgetMin)) e.budgetMax = "Phải từ mức tối thiểu trở lên.";
    if (!intIn(v.cleanliness, 1, 5)) e.cleanliness = "Chọn từ 1 đến 5.";
  }
  return e;
}

function budget(v: FormValues, e: Errors) {
  const min = numberOf(v.budgetMin); const max = numberOf(v.budgetMax);
  if (min !== undefined && !(min >= 0)) e.budgetMin = "Không được âm.";
  if (max !== undefined && !(max >= 0)) e.budgetMax = "Không được âm.";
  else if (min !== undefined && max !== undefined && max < min) e.budgetMax = "Phải từ mức tối thiểu trở lên.";
}

export const splitAreas = (text: string) => text.split(/[,\n]/).map((a) => a.trim()).filter(Boolean);

// ---- request body ----

const str = (v: string) => (blank(v) ? undefined : v.trim());
const num = (v: string) => numberOf(v);

/** The body of POST /find/posts and PUT /find/posts/{id}. `skipOptional` ("Bỏ qua") keeps only step-1 fields. */
export function toBody(domain: Domain, v: FormValues, opts: { skipOptional?: boolean; document?: boolean } = {}) {
  const opt = <T,>(value: T) => (opts.skipOptional ? undefined : value);
  const lat = num(v.lat); const lng = num(v.lng);
  const location = {
    province_new: v.provinceNew, province_old: str(v.provinceOld), ward: opt(str(v.ward)),
    landmarks: opts.skipOptional ? [] : v.landmarks.map((l) => l.trim()).filter(Boolean),
    ...(lat !== undefined && lng !== undefined ? { lat, lng } : {}),
  };
  let attributes: Record<string, unknown>;
  let dates: Record<string, string | undefined> = {};
  let doc: Record<string, string | undefined> = {};
  if (domain === "LOST_ITEM") {
    attributes = { category: v.category, color: opt(str(v.color)), material: opt(str(v.material)), brand: opt(str(v.brand)) };
    dates = { event_date: v.eventDate };
    if (opts.document && !opts.skipOptional) doc = { doc_number: str(v.docNumber), doc_holder_name: str(v.docHolder) };
  } else if (domain === "PET") {
    attributes = {
      species: v.species, breed: opt(str(v.breed)), color: opt(str(v.color)), marks: opt(str(v.marks)),
      collar: opt(v.collar === "" ? undefined : v.collar === "yes"), pet_name: opt(str(v.petName)),
    };
    dates = { event_date: v.eventDate };
  } else if (domain === "PURPOSE") {
    attributes = {
      topic: v.topic, subtopic: opt(str(v.subtopic)), people_needed: opt(num(v.peopleNeeded)), want_gender: opt(str(v.wantGender)),
      age_min: opt(num(v.ageMin)), age_max: opt(num(v.ageMax)), level: opt(str(v.level)), budget_min: opt(num(v.budgetMin)),
      budget_max: opt(num(v.budgetMax)), transport: opt(str(v.transport)), subject: opt(str(v.subject)), grade: opt(str(v.grade)),
    };
    dates = { date_from: v.dateFrom, date_to: v.dateTo };
  } else {
    attributes = {
      areas: splitAreas(v.areas), radius_km: num(v.radiusKm), want_gender: v.wantGender, budget_min: opt(num(v.budgetMin)),
      budget_max: num(v.budgetMax), move_in_date: v.moveInDate, has_room: opt(v.hasRoom || undefined), school: opt(str(v.school)),
      hometown_province: opt(str(v.hometown)), cleanliness: opt(num(v.cleanliness)), schedule: opt(str(v.schedule)),
      smoking: opt(str(v.smoking)), pets: opt(str(v.pets)),
    };
  }
  return clean({
    domain, side: domain === "PURPOSE" || domain === "ROOMMATE" ? "SEEK" : v.side,
    title: opt(str(v.title)), description: opt(str(v.description)), location, ...dates, attributes, ...doc,
  });
}

/** Drops undefined values (one level deep into plain objects) so the body is easy to compare. */
function clean<T extends Record<string, unknown>>(o: T): T {
  const out: Record<string, unknown> = {};
  for (const [k, val] of Object.entries(o)) {
    if (val === undefined) continue;
    out[k] = val && typeof val === "object" && !Array.isArray(val) ? clean(val as Record<string, unknown>) : val;
  }
  return out as T;
}

// ---- edit mode ----

const s = (v: unknown) => (typeof v === "string" ? v : typeof v === "number" && v !== 0 ? String(v) : "");

/** The form values of a stored post. Document number and holder name are write-only: always empty here. */
export function fromPost(post: PostView): FormValues {
  const a = post.attributes ?? {};
  const loc = post.location;
  const landmarks = loc.landmarks?.length ? [...loc.landmarks] : [""];
  return {
    ...emptyValues(post.domain),
    side: post.side, title: post.title ?? "", description: post.description ?? "",
    provinceNew: loc.province_new, provinceOld: loc.province_old ?? "", ward: loc.ward ?? "", landmarks,
    lat: loc.lat === undefined ? "" : String(loc.lat), lng: loc.lng === undefined ? "" : String(loc.lng),
    eventDate: post.event_date ?? "", dateFrom: post.date_from ?? "", dateTo: post.date_to ?? "",
    category: s(a.category), color: s(a.color), material: s(a.material), brand: s(a.brand),
    species: s(a.species), breed: s(a.breed), marks: s(a.marks), collar: a.collar === true ? "yes" : a.collar === false ? "no" : "",
    petName: s(a.pet_name), topic: s(a.topic), subtopic: s(a.subtopic), peopleNeeded: s(a.people_needed), wantGender: s(a.want_gender),
    ageMin: s(a.age_min), ageMax: s(a.age_max), level: s(a.level), budgetMin: s(a.budget_min), budgetMax: s(a.budget_max),
    transport: s(a.transport), subject: s(a.subject), grade: s(a.grade),
    areas: Array.isArray(a.areas) ? a.areas.filter((x) => typeof x === "string").join(", ") : "",
    radiusKm: s(a.radius_km), moveInDate: s(a.move_in_date), hasRoom: a.has_room === true, school: s(a.school),
    hometown: s(a.hometown_province), cleanliness: s(a.cleanliness), schedule: s(a.schedule), smoking: s(a.smoking), pets: s(a.pets),
  };
}

// ---- server errors ----

const camel = (snake: string) => snake.replace(/_([a-z])/g, (_, c: string) => c.toUpperCase());
const specialKeys: Record<string, string> = {
  "location.province_new": "province", "location.province_old": "province", "location.ward": "ward",
  "location.landmarks": "landmarks", "location.lat": "location", "location.lng": "location",
  doc_number: "docNumber", doc_holder_name: "docHolder", "attributes.hometown_province": "hometown",
  attributes: "form", domain: "form",
};

/** The form field a find-svc error field belongs to ("form" when it has no field of its own). */
export function errorKey(field: string) {
  if (specialKeys[field]) return specialKeys[field];
  if (field.startsWith("attributes.")) return camel(field.slice(11));
  return camel(field);
}

const maxLength: Record<string, number> = { title: LIMITS.title, description: LIMITS.description, school: LIMITS.title, docNumber: LIMITS.doc, docHolder: LIMITS.holder };
const required: Record<string, string> = {
  side: "Chọn loại tin.", category: "Chọn loại đồ.", species: "Chọn loài.", topic: "Chọn chủ đề.", province: "Chọn tỉnh/thành.",
  eventDate: "Chọn ngày.", dateFrom: "Chọn ngày bắt đầu.", dateTo: "Chọn ngày kết thúc.",
  areas: "Nhập ít nhất một khu vực, hoặc dùng vị trí hiện tại.", radiusKm: "Nhập bán kính 1–20 km.",
  wantGender: "Chọn giới tính mong muốn.", budgetMax: "Nhập ngân sách tối đa.", moveInDate: "Chọn ngày dọn vào.",
  docNumber: "Nhập số giấy tờ khi đã nhập họ tên.", location: "Vị trí cần đủ vĩ độ và kinh độ.",
};
const outOfRange: Record<string, string> = {
  peopleNeeded: "Từ 1 đến 50 người.", ageMin: "Tuổi từ 16 đến 99.", ageMax: "Tuổi từ 16 đến 99.", budgetMin: "Không được âm.",
  budgetMax: "Không được âm.", radiusKm: "Bán kính từ 1 đến 20 km.", cleanliness: "Chọn từ 1 đến 5.",
  moveInDate: "Chọn ngày trong khoảng 30 ngày trước đến 1 năm tới.", location: "Vị trí nằm ngoài Việt Nam.",
};

/** Vietnamese text for a find-svc field error. */
export function fieldMessage(key: string, reason: string): string {
  switch (reason) {
    case "required": return required[key] ?? "Vui lòng nhập mục này.";
    case "too_long":
      if (key === "dateTo") return "Tối đa 365 ngày.";
      if (key === "areas") return "Mỗi khu vực tối đa 80 ký tự.";
      if (key === "landmarks") return "Mỗi địa điểm tối đa 80 ký tự.";
      return `Tối đa ${maxLength[key] ?? LIMITS.text} ký tự.`;
    case "too_many": return key === "areas" ? "Tối đa 10 khu vực." : "Tối đa 5 địa điểm.";
    case "out_of_range": return outOfRange[key] ?? "Giá trị nằm ngoài khoảng cho phép.";
    case "below_min": return "Phải từ mức tối thiểu trở lên.";
    case "in_future": return "Ngày không được ở tương lai.";
    case "too_old": return "Chỉ đăng tin trong vòng 1 năm.";
    case "in_past": return "Ngày kết thúc đã qua.";
    case "before_date_from": return "Ngày kết thúc phải sau ngày bắt đầu.";
    case "unknown_breed": return "Giống này không thuộc loài đã chọn.";
    case "doc_number_not_allowed": return "Chỉ nhập số giấy tờ khi loại đồ là giấy tờ.";
    case "mismatch": return key === "subtopic" ? "Nhánh này không cùng loại với chủ đề." : "Tỉnh cũ không thuộc tỉnh mới đã chọn.";
    case "unknown": return "Giá trị không có trong danh mục.";
    case "invalid": return key === "docNumber" ? "Số giấy tờ cần có chữ hoặc số." : "Giá trị không hợp lệ.";
    default: return "Kiểm tra lại mục này.";
  }
}

/** Field errors of a 400 problem, keyed by form field (first error per field wins). */
export function serverErrors(errors: { field: string; reason: string }[]): Errors {
  const out: Errors = {};
  for (const { field, reason } of errors) {
    const key = errorKey(field);
    if (key !== "form") out[key] ??= fieldMessage(key, reason);
  }
  return out;
}

/** The fields shown on step 1, so a server error there sends the user back to it. */
export const STEP1_KEYS = new Set(["side", "category", "species", "topic", "province", "location", "eventDate", "dateFrom", "dateTo",
  "areas", "radiusKm", "moveInDate"]);
export const step1Key = (domain: Domain, key: string) =>
  STEP1_KEYS.has(key) || (domain === "ROOMMATE" && (key === "wantGender" || key === "budgetMax"));

// ---- images ----

/** Why a chosen file cannot be uploaded, checked before sending (the server checks again). */
export function imageProblem(file: { size: number; type: string }) {
  if (!IMAGE_TYPES.includes(file.type)) return "Chỉ nhận ảnh JPEG, PNG hoặc WebP.";
  if (file.size > LIMITS.imageBytes) return "Ảnh quá lớn (tối đa 10 MB).";
  return undefined;
}
