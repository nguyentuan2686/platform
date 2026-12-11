// Stub find-svc for the web-find e2e suite (port 18088). Test data only, kept in memory.
// Controls: POST /__reset (fixtures back), GET /__up (ready), GET /__calls ("METHOD /path" since the last reset).
// The bearer "owner-token" is the owner of every fixture post (so `mine` is true); any other caller is anonymous.
import { createServer } from "node:http";

export const MAIN_ID = "11111111-2222-4333-8444-555555555555";
export const IMAGE_ID = "66666666-7777-4888-8999-000000000000";
const OWNER = "Bearer owner-token";

const provinces = [
  { code: "phu-tho", name: "Phú Thọ", old: false },
  { code: "ha-noi", name: "Hà Nội", old: false },
  { code: "vinh-phuc", name: "Vĩnh Phúc", new_code: "phu-tho", new_name: "Phú Thọ", old: true },
];
const dictionary = {
  version: "fixture",
  item_categories: [{ code: "wallet", label: "Ví / bóp", group: "PERSONAL" }],
  colors: [{ code: "color.black", label: "Đen" }],
  materials: [], place_types: [], species: [{ code: "dog", label: "Chó", breeds: [] }], purpose_topics: [],
};
// A 1x1 white JPEG.
const JPEG = Buffer.from("/9j/4AAQSkZJRgABAQEASABIAAD/2wBDAP//////////////////////////////////////////////////////////////////////////////////////wgALCAABAAEBAREA/8QAFBABAAAAAAAAAAAAAAAAAAAAAP/aAAgBAQABPxA=", "base64");

let posts = [];
let calls = [];
function reset() {
  calls = [];
  const base = Date.parse("2026-12-12T03:00:00Z");
  posts = [{
    id: MAIN_ID, domain: "LOST_ITEM", side: "LOST", title: "Mất ví da đen ở chợ Vĩnh Yên",
    description: "Ví da màu đen, bên trong có thẻ sinh viên.",
    location: { province_new: "phu-tho", province_old: "vinh-phuc", ward: "Phường Vĩnh Yên", landmarks: ["chợ Vĩnh Yên"], lat: 21.31, lng: 105.6 },
    event_date: "2026-12-10", status: "OPEN", expires_at: "2027-01-11T03:00:00Z",
    attributes: { category: "wallet", color: "color.black" }, images: [{ id: IMAGE_ID }], created_at: new Date(base).toISOString(),
  }];
  for (let i = 1; i <= 24; i++) {
    posts.push({
      id: `aaaaaaaa-bbbb-4ccc-8ddd-${String(i).padStart(12, "0")}`, domain: "LOST_ITEM", side: i % 2 ? "FOUND" : "LOST",
      title: `Tin thử số ${i}`, location: { province_new: i % 3 ? "phu-tho" : "ha-noi" }, event_date: "2026-12-01",
      status: "OPEN", expires_at: "2027-01-01T00:00:00Z", attributes: { category: "wallet" }, images: [],
      created_at: new Date(base - i * 60_000).toISOString(),
    });
  }
}
reset();

const summary = (p) => ({
  id: p.id, domain: p.domain, side: p.side, title: p.title, province_new: p.location.province_new, status: p.status,
  created_at: p.created_at, ...(p.images[0] ? { thumbnail_image_id: p.images[0].id } : {}),
});
const problem = (res, status, reason) => send(res, status, { type: "about:blank", title: reason, status, reason, trace_id: "0" }, "application/problem+json");
function send(res, status, body, type = "application/json") {
  if (body === undefined) { res.writeHead(status).end(); return; }
  res.writeHead(status, { "content-type": type }).end(typeof body === "string" || Buffer.isBuffer(body) ? body : JSON.stringify(body));
}
const fold = (s) => s.normalize("NFD").replace(/[̀-ͯ]/g, "").replace(/đ/g, "d").replace(/Đ/g, "D").toLowerCase();

function route(req, res, url, body) {
  const path = url.pathname;
  const owner = req.headers.authorization === OWNER;
  const postMatch = path.match(/^\/find\/posts\/([^/]+)(\/status|\/renew)?$/);
  if (req.method === "GET" && path === "/find/catalog/provinces") {
    const q = fold(url.searchParams.get("q") ?? "");
    return send(res, 200, provinces.filter((p) => fold(p.name).includes(q)));
  }
  if (req.method === "GET" && path === "/find/catalog/dictionary") return send(res, 200, dictionary);
  if (req.method === "GET" && path.startsWith("/find/images/")) {
    return posts.some((p) => p.images.some((i) => i.id === path.slice(13))) ? send(res, 200, JPEG, "image/jpeg") : problem(res, 404, "not_found");
  }
  if (req.method === "GET" && path === "/find/posts") {
    const { domain, side, province } = Object.fromEntries(url.searchParams);
    const list = posts.filter((p) => p.status === "OPEN" && (!domain || p.domain === domain) && (!side || p.side === side)
      && (!province || p.location.province_new === province || p.location.province_old === province));
    const start = Number(url.searchParams.get("cursor") ?? 0);
    const limit = Math.min(Number(url.searchParams.get("limit") ?? 20), 50);
    const items = list.slice(start, start + limit).map(summary);
    return send(res, 200, { items, ...(start + limit < list.length ? { next_cursor: String(start + limit) } : {}) });
  }
  if (req.method === "GET" && path === "/find/me/posts") {
    return owner ? send(res, 200, { items: posts.map(summary) }) : problem(res, 401, "unauthenticated");
  }
  if (postMatch) {
    const post = posts.find((p) => p.id === postMatch[1]);
    if (!post) return problem(res, 404, "not_found");
    if (req.method === "GET" && !postMatch[2]) return send(res, 200, { ...post, mine: owner });
    if (!owner) return problem(res, req.headers.authorization ? 404 : 401, req.headers.authorization ? "not_found" : "unauthenticated");
    if (req.method === "POST" && postMatch[2] === "/status") { post.status = body?.status; return send(res, 204); }
    if (req.method === "POST" && postMatch[2] === "/renew") { post.expires_at = "2027-02-11T03:00:00Z"; return send(res, 204); }
    if (req.method === "DELETE" && !postMatch[2]) { posts = posts.filter((p) => p !== post); return send(res, 204); }
  }
  return problem(res, 404, "not_found");
}

createServer((req, res) => {
  const chunks = [];
  req.on("data", (c) => chunks.push(c));
  req.on("end", () => {
    const url = new URL(req.url ?? "/", "http://127.0.0.1");
    if (url.pathname === "/__up") return send(res, 200, { up: true });
    if (url.pathname === "/__reset") { reset(); return send(res, 204); }
    if (url.pathname === "/__calls") return send(res, 200, calls);
    calls.push(`${req.method} ${url.pathname}`);
    let body;
    try { body = chunks.length ? JSON.parse(Buffer.concat(chunks).toString("utf8")) : undefined; } catch { body = undefined; }
    route(req, res, url, body);
  });
}).listen(18088, "127.0.0.1");
