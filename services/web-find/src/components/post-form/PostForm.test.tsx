// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { PostForm } from "./PostForm";
import { todayVN } from "./model";

const router = { push: vi.fn(), replace: vi.fn(), refresh: vi.fn() };
vi.mock("next/navigation", () => ({ useRouter: () => router }));

const dictionary = {
  item_categories: [
    { code: "doc.national_id", label: "Căn cước công dân / CMND", group: "DOCUMENT" },
    { code: "wallet", label: "Ví / bóp", group: "WALLET_BAG" },
  ],
  colors: [{ code: "color.black", label: "Đen" }], materials: [],
  species: [{ code: "dog", label: "Chó", breeds: [{ code: "dog.corgi", label: "Corgi" }] }],
  purpose_topics: [
    { code: "travel.trip", label: "Du lịch / chuyến đi", kind: "TRAVEL", subtopics: [] },
    { code: "study.group", label: "Học nhóm", kind: "STUDY", subtopics: [] },
  ],
};
const POST_ID = "aaaaaaaa-bbbb-4ccc-8ddd-000000000001";
type Handler = (init: RequestInit | undefined, url: string) => Response | Promise<Response>;
let handlers: Record<string, Handler>;
let calls: { method: string; url: string; body?: unknown }[];
const json = (status: number, body: unknown, type = "application/json") =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": type } });
const problem = (status: number, reason: string, errors: unknown[] = []) => json(status, { reason, errors }, "application/problem+json");

beforeEach(() => {
  router.push.mockReset(); router.replace.mockReset();
  calls = [];
  handlers = {
    "GET /api/profile": () => json(200, { gender: "MALE", birth_year: 1995, age: 31, consent_at: "x" }),
    "GET /api/catalog/dictionary": () => json(200, dictionary),
    "GET /api/catalog/provinces": () => json(200, [
      { code: "ha-noi", name: "Hà Nội", old: false },
      { code: "vinh-phuc", name: "Vĩnh Phúc", new_code: "phu-tho", new_name: "Phú Thọ", old: true },
    ]),
    "POST /api/posts": () => json(201, { id: POST_ID }),
  };
  vi.stubGlobal("fetch", vi.fn(async (input: string, init?: RequestInit) => {
    const url = String(input);
    const method = init?.method ?? "GET";
    const body = typeof init?.body === "string" ? JSON.parse(init.body) : init?.body;
    calls.push({ method, url, body });
    const key = `${method} ${url.split("?")[0]}`;
    const handler = handlers[key] ?? Object.entries(handlers).find(([k]) => k.endsWith("*") && key.startsWith(k.slice(0, -1)))?.[1];
    return handler ? handler(init, url) : problem(404, "not_found");
  }));
});
afterEach(() => { cleanup(); vi.unstubAllGlobals(); });

const today = todayVN();
const change = (label: string | RegExp, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });
async function pickProvince(name = "Vĩnh Phúc (nay thuộc Phú Thọ)") {
  change("Tỉnh/thành", "vinh");
  fireEvent.click(await screen.findByRole("button", { name }));
}
const posted = () => calls.filter((c) => c.method === "POST" && c.url === "/api/posts").map((c) => c.body as Record<string, unknown>);

async function lostItemStep1(category = "wallet") {
  render(<PostForm slug="do-that-lac" />);
  await screen.findByRole("heading", { name: "Đăng tin: Đồ thất lạc" });
  await screen.findByRole("option", { name: "Ví / bóp" });
  change("Loại tin", "FOUND");
  change("Loại đồ", category);
  await pickProvince();
  change("Ngày nhặt được", today);
  fireEvent.click(screen.getByRole("button", { name: "Tiếp tục" }));
}

describe("LostItemForm", () => {
  it("shows required messages next to the step-1 fields", async () => {
    render(<PostForm slug="do-that-lac" />);
    fireEvent.click(await screen.findByRole("button", { name: "Tiếp tục" }));
    expect(await screen.findByText("Chọn loại tin.")).toBeTruthy();
    expect(screen.getByText("Chọn loại đồ.")).toBeTruthy();
    expect(screen.getByText("Chọn tỉnh/thành.")).toBeTruthy();
    expect(screen.getByText("Chọn ngày.")).toBeTruthy();
    expect(screen.getByLabelText("Loại đồ").getAttribute("aria-invalid")).toBe("true");
    expect(posted()).toEqual([]);
  });

  it("a DOCUMENT category hides images and shows the private document fields", async () => {
    await lostItemStep1("doc.national_id");
    expect(await screen.findByLabelText("Số giấy tờ")).toBeTruthy();
    expect(screen.getByLabelText("Họ tên trên giấy tờ")).toBeTruthy();
    expect(screen.getByText("Chỉ dùng để so khớp kín, không ai nhìn thấy")).toBeTruthy();
    expect(screen.queryByLabelText(/Thêm ảnh/)).toBeNull();
    change("Số giấy tờ", "001 092 001234");
    fireEvent.click(screen.getByRole("button", { name: "Đăng tin" }));
    await waitFor(() => expect(router.push).toHaveBeenCalledWith(`/tin/${POST_ID}`));
    expect(posted()[0]).toMatchObject({
      domain: "LOST_ITEM", side: "FOUND", event_date: today, doc_number: "001 092 001234",
      location: { province_new: "phu-tho", province_old: "vinh-phuc" }, attributes: { category: "doc.national_id" },
    });
  });

  it("other categories offer images and no document fields", async () => {
    await lostItemStep1("wallet");
    expect(await screen.findByLabelText(/Thêm ảnh/)).toBeTruthy();
    expect(screen.queryByLabelText("Số giấy tờ")).toBeNull();
  });

  it("a failed submit keeps every typed value and puts server errors next to the fields", async () => {
    handlers["POST /api/posts"] = () => problem(400, "too_long", [{ field: "title", reason: "too_long" }, { field: "attributes.brand", reason: "too_long" }]);
    await lostItemStep1();
    change("Tiêu đề", "Nhặt được ví da");
    change("Hiệu", "Gucci");
    fireEvent.click(screen.getByRole("button", { name: "Đăng tin" }));
    expect(await screen.findByText("Tối đa 120 ký tự.")).toBeTruthy();
    expect(screen.getByText("Tối đa 80 ký tự.")).toBeTruthy();
    expect((screen.getByLabelText("Tiêu đề") as HTMLInputElement).value).toBe("Nhặt được ví da");
    expect((screen.getByLabelText("Hiệu") as HTMLInputElement).value).toBe("Gucci");
    fireEvent.click(screen.getByRole("button", { name: "Quay lại" }));
    expect((screen.getByLabelText("Loại đồ") as HTMLSelectElement).value).toBe("wallet");
    expect((screen.getByLabelText("Ngày nhặt được") as HTMLInputElement).value).toBe(today);
    expect(screen.getByText("Vĩnh Phúc (nay thuộc Phú Thọ)")).toBeTruthy();
    expect(router.push).not.toHaveBeenCalled();
  });

  it("Bỏ qua posts only the step-1 fields", async () => {
    await lostItemStep1();
    change("Tiêu đề", "bỏ đi");
    fireEvent.click(screen.getByRole("button", { name: "Bỏ qua" }));
    await waitFor(() => expect(router.push).toHaveBeenCalledWith(`/tin/${POST_ID}`));
    expect(posted()[0]).not.toHaveProperty("title");
  });

  it("a failed image upload after the post is saved links to the post, and the retry PUTs instead of posting again", async () => {
    let uploads = 0;
    handlers[`POST /api/posts/${POST_ID}/images`] = () => { uploads++; return problem(415, "unsupported_type"); };
    handlers[`PUT /api/posts/${POST_ID}`] = () => new Response(null, { status: 204 });
    await lostItemStep1();
    const photo = new File([new Uint8Array(10)], "vi.jpg", { type: "image/jpeg" });
    fireEvent.change(await screen.findByLabelText(/Thêm ảnh/), { target: { files: [photo] } });
    fireEvent.click(screen.getByRole("button", { name: "Đăng tin" }));
    expect(await screen.findByText("Chỉ nhận ảnh JPEG, PNG hoặc WebP.")).toBeTruthy();
    expect(screen.getByRole("link", { name: "xem tin" }).getAttribute("href")).toBe(`/tin/${POST_ID}`);
    expect(screen.getByText("vi.jpg")).toBeTruthy();
    expect(router.push).not.toHaveBeenCalled();

    handlers[`POST /api/posts/${POST_ID}/images`] = () => { uploads++; return json(201, { id: "img" }); };
    fireEvent.click(screen.getByRole("button", { name: "Lưu thay đổi" }));
    await waitFor(() => expect(router.push).toHaveBeenCalledWith(`/tin/${POST_ID}`));
    expect(posted()).toHaveLength(1);
    expect(calls.filter((c) => c.method === "PUT" && c.url === `/api/posts/${POST_ID}`)).toHaveLength(1);
    expect(uploads).toBe(2);
  });

  it("rate_limited is shown in Vietnamese", async () => {
    handlers["POST /api/posts"] = () => problem(429, "rate_limited");
    await lostItemStep1();
    fireEvent.click(screen.getByRole("button", { name: "Đăng tin" }));
    expect((await screen.findByRole("alert")).textContent).toBe("Bạn đã đăng 5 tin hôm nay, hãy thử lại ngày mai");
  });
});

describe("PetForm", () => {
  it("requires side, species, province and date; maps unknown_breed next to Giống; uploads the image then opens the post", async () => {
    let uploads = 0;
    handlers[`POST /api/posts/${POST_ID}/images`] = () => { uploads++; return json(201, { id: "img" }); };
    render(<PostForm slug="vat-nuoi" />);
    fireEvent.click(await screen.findByRole("button", { name: "Tiếp tục" }));
    expect(await screen.findByText("Chọn loài.")).toBeTruthy();
    expect(screen.getByText("Chọn loại tin.")).toBeTruthy();
    await screen.findByRole("option", { name: "Chó" });
    change("Loại tin", "LOST");
    change("Loài", "dog");
    await pickProvince("Hà Nội");
    change("Ngày lạc", today);
    fireEvent.click(screen.getByRole("button", { name: "Tiếp tục" }));
    change("Giống", "dog.corgi");
    const big = new File([new Uint8Array(11 * 1024 * 1024)], "big.jpg", { type: "image/jpeg" });
    fireEvent.change(screen.getByLabelText(/Thêm ảnh/), { target: { files: [big] } });
    expect(await screen.findByText("Ảnh quá lớn (tối đa 10 MB).")).toBeTruthy();
    const photo = new File([new Uint8Array(10)], "cho.jpg", { type: "image/jpeg" });
    fireEvent.change(screen.getByLabelText(/Thêm ảnh/), { target: { files: [photo] } });
    expect(await screen.findByText("cho.jpg")).toBeTruthy();

    handlers["POST /api/posts"] = () => problem(400, "unknown_breed", [{ field: "attributes.breed", reason: "unknown_breed" }]);
    fireEvent.click(screen.getByRole("button", { name: "Đăng tin" }));
    expect(await screen.findByText("Giống này không thuộc loài đã chọn.")).toBeTruthy();
    expect((screen.getByLabelText("Giống") as HTMLSelectElement).value).toBe("dog.corgi");

    handlers["POST /api/posts"] = () => json(201, { id: POST_ID });
    fireEvent.click(screen.getByRole("button", { name: "Đăng tin" }));
    await waitFor(() => expect(router.push).toHaveBeenCalledWith(`/tin/${POST_ID}`));
    expect(uploads).toBe(1);
    expect(posted()[1]).toMatchObject({ domain: "PET", side: "LOST", attributes: { species: "dog", breed: "dog.corgi" } });
  });
});

describe("PurposeForm", () => {
  it("requires topic, province and both dates; a 16–17 refusal is explained", async () => {
    handlers["GET /api/profile"] = () => json(200, { gender: "FEMALE", birth_year: 2009, age: 17, consent_at: "x" });
    handlers["POST /api/posts"] = () => problem(403, "age_restricted");
    render(<PostForm slug="cung-muc-dich" />);
    fireEvent.click(await screen.findByRole("button", { name: "Tiếp tục" }));
    expect(await screen.findByText("Chọn chủ đề.")).toBeTruthy();
    expect(screen.getByText("Chọn ngày bắt đầu.")).toBeTruthy();
    expect(screen.getByText("Chọn ngày kết thúc.")).toBeTruthy();
    await screen.findByRole("option", { name: "Du lịch / chuyến đi" });
    change("Chủ đề", "travel.trip");
    await pickProvince("Hà Nội");
    change("Từ ngày", today);
    change("Đến ngày", today);
    fireEvent.click(screen.getByRole("button", { name: "Tiếp tục" }));
    change("Số người cần", "3");
    fireEvent.click(screen.getByRole("button", { name: "Đăng tin" }));
    expect((await screen.findByRole("alert")).textContent).toBe("Bạn 16–17 tuổi chỉ đăng được học nhóm và hoạt động");
    expect((screen.getByLabelText("Số người cần") as HTMLInputElement).value).toBe("3");
    expect(posted()[0]).toMatchObject({ domain: "PURPOSE", side: "SEEK", date_from: today, date_to: today, attributes: { topic: "travel.trip", people_needed: 3 } });
  });
});

describe("RoommateForm", () => {
  it("requires area, gender, budget and move-in date; an adult-only refusal is explained", async () => {
    handlers["GET /api/profile"] = () => json(200, { gender: "MALE", birth_year: 2009, age: 17, consent_at: "x" });
    handlers["POST /api/posts"] = () => problem(403, "age_restricted");
    render(<PostForm slug="o-ghep" />);
    fireEvent.click(await screen.findByRole("button", { name: "Tiếp tục" }));
    expect(await screen.findByText("Nhập ít nhất một khu vực, hoặc dùng vị trí hiện tại.")).toBeTruthy();
    expect(screen.getByText("Chọn giới tính mong muốn.")).toBeTruthy();
    expect(screen.getByText("Nhập ngân sách tối đa.")).toBeTruthy();
    expect(screen.getByText("Chọn ngày dọn vào.")).toBeTruthy();
    await pickProvince("Hà Nội");
    change("Khu vực mong muốn", "Cầu Giấy, Đống Đa");
    change("Giới tính mong muốn", "ANY");
    change(/Ngân sách tối đa/, "3000000");
    change("Ngày dọn vào", today);
    fireEvent.click(screen.getByRole("button", { name: "Tiếp tục" }));
    fireEvent.click(await screen.findByRole("button", { name: "Đăng tin" }));
    expect((await screen.findByRole("alert")).textContent).toBe("Mảng này dành cho người từ 18 tuổi");
    expect(posted()[0]).toMatchObject({ domain: "ROOMMATE", side: "SEEK", attributes: { areas: ["Cầu Giấy", "Đống Đa"], want_gender: "ANY", budget_max: 3000000, move_in_date: today } });
  });

  it("without a profile it sends the user to /ho-so and back", async () => {
    handlers["GET /api/profile"] = () => problem(403, "profile_missing");
    render(<PostForm slug="o-ghep" />);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/ho-so?next=%2Fdang-tin%2Fo-ghep"));
  });
});

describe("edit mode", () => {
  it("loads the post, leaves the document fields empty, PUTs and manages images", async () => {
    handlers[`GET /api/posts/${POST_ID}`] = () => json(200, {
      id: POST_ID, domain: "LOST_ITEM", side: "LOST", title: "Mất ví", description: "Ví đen",
      location: { province_new: "ha-noi", landmarks: ["Hồ Gươm"] }, event_date: today, status: "OPEN", expires_at: "x", created_at: "x",
      attributes: { category: "wallet", color: "color.black" }, images: [{ id: "img-1" }], mine: true,
    });
    handlers[`PUT /api/posts/${POST_ID}`] = () => new Response(null, { status: 204 });
    handlers[`DELETE /api/posts/${POST_ID}/images/img-1`] = () => new Response(null, { status: 204 });
    render(<PostForm slug="do-that-lac" editId={POST_ID} />);
    await screen.findByRole("heading", { name: "Sửa tin: Đồ thất lạc" });
    await waitFor(() => expect((screen.getByLabelText("Loại đồ") as HTMLSelectElement).value).toBe("wallet"));
    expect((screen.getByLabelText("Ngày mất") as HTMLInputElement).value).toBe(today);
    fireEvent.click(screen.getByRole("button", { name: "Tiếp tục" }));
    expect((screen.getByLabelText("Tiêu đề") as HTMLInputElement).value).toBe("Mất ví");
    expect((screen.getByLabelText("Địa điểm gần đó 1") as HTMLInputElement).value).toBe("Hồ Gươm");
    expect(screen.queryByRole("button", { name: "Bỏ qua" })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Xóa ảnh 1" }));
    await waitFor(() => expect(screen.queryByRole("button", { name: "Xóa ảnh 1" })).toBeNull());
    change("Tiêu đề", "Mất ví da");
    fireEvent.click(screen.getByRole("button", { name: "Lưu thay đổi" }));
    await waitFor(() => expect(router.push).toHaveBeenCalledWith(`/tin/${POST_ID}`));
    const put = calls.find((c) => c.method === "PUT")!;
    expect(put.url).toBe(`/api/posts/${POST_ID}`);
    expect(put.body).toMatchObject({ domain: "LOST_ITEM", title: "Mất ví da", attributes: { category: "wallet", color: "color.black" } });
    expect(put.body).not.toHaveProperty("doc_number");
  });
});
