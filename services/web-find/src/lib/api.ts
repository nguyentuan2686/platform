/** Browser helpers for the same-origin BFF (/api/*). Never import server-only code here. */

export type FieldError = { field: string; reason: string };

/** Vietnamese text for the problem reasons the BFF, identity-svc and find-svc return. */
export const reasons: Record<string, string> = {
  session_required: "Bạn cần đăng nhập trước.",
  unauthenticated: "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.",
  account_required: "Bạn cần đăng nhập bằng tài khoản.",
  profile_missing: "Bạn cần hoàn tất hồ sơ trước khi đăng tin.",
  age_restricted: "Mục này chưa dành cho độ tuổi của bạn.",
  under_16: "Bạn cần từ 16 tuổi trở lên để dùng ứng dụng.",
  invalid_birth_year: "Năm sinh không hợp lệ.",
  consent_required: "Bạn cần đồng ý với chính sách quyền riêng tư.",
  rate_limited: "Bạn đã đăng đủ số tin cho hôm nay. Hãy thử lại vào ngày mai.",
  not_found: "Không tìm thấy tin này.",
  post_hidden: "Tin này đang bị ẩn.",
  not_renewable: "Tin này không gia hạn được.",
  too_large: "Ảnh quá lớn (tối đa 10 MB).",
  unsupported_type: "Chỉ nhận ảnh JPEG, PNG hoặc WebP.",
  unreadable: "Không đọc được ảnh này.",
  too_many_images: "Tin đã đủ số ảnh cho phép.",
  images_not_allowed: "Loại tin này không đăng ảnh.",
  username_taken: "Tên đăng nhập đã có người dùng.",
  email_in_use: "Email này đã gắn với tài khoản khác.",
  login_throttled: "Bạn thử quá nhiều lần. Vui lòng đợi một lúc.",
  turnstile_failed: "Xác minh chống spam chưa thành công. Vui lòng thử lại.",
  mail_daily_cap: "Hệ thống đã gửi quá nhiều email hôm nay. Vui lòng thử lại sau.",
  origin: "Yêu cầu không hợp lệ. Vui lòng tải lại trang.",
  dependency_unavailable: "Dịch vụ tạm thời gián đoạn. Bạn có thể thử lại.",
  identity_unavailable: "Dịch vụ tài khoản tạm thời gián đoạn. Bạn có thể thử lại.",
};

export class ApiProblem extends Error {
  constructor(readonly status: number, readonly reason: string, readonly errors: FieldError[], message: string) {
    super(message);
  }
}

function fallback(status: number) {
  if (status === 401) return reasons.unauthenticated;
  if (status === 404) return "Không tìm thấy dữ liệu.";
  if (status === 413) return reasons.too_large;
  if (status === 429) return "Bạn thao tác quá nhanh. Vui lòng thử lại sau.";
  if (status >= 500) return reasons.dependency_unavailable;
  return "Kiểm tra lại thông tin rồi thử lại.";
}

/** Turns a failed BFF response into an ApiProblem with a Vietnamese message. */
export async function toProblem(response: Response): Promise<ApiProblem> {
  // catch-ok: a problem body that is not JSON (proxy error page, empty 502) is treated as empty; the status still picks the message
  const body = await response.json().catch(() => ({})) as { reason?: unknown; errors?: unknown };
  const reason = typeof body.reason === "string" ? body.reason : "";
  const errors = Array.isArray(body.errors)
    ? body.errors.filter((e): e is FieldError => !!e && typeof e.field === "string" && typeof e.reason === "string")
    : [];
  return new ApiProblem(response.status, reason, errors, reasons[reason] ?? fallback(response.status));
}

async function read<T>(response: Response): Promise<T> {
  if (!response.ok) throw await toProblem(response);
  if (response.status === 204) return undefined as T;
  return response.json() as Promise<T>;
}

/** GET /api/<path> and parse the JSON answer; throws ApiProblem on a non-2xx status. */
export async function getJson<T>(path: string, signal?: AbortSignal): Promise<T> {
  return read<T>(await fetch("/api/" + path, { credentials: "same-origin", signal }));
}

/** Send JSON (or nothing) to /api/<path>; resolves undefined on 204, throws ApiProblem on a non-2xx status. */
export async function sendJson<T>(path: string, method: "POST" | "PUT" | "DELETE", body?: unknown): Promise<T> {
  return read<T>(await fetch("/api/" + path, {
    method, credentials: "same-origin",
    ...(body === undefined ? {} : { headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) }),
  }));
}

/** POST one image file to /api/posts/<id>/images (multipart, 10 MB cap enforced by the BFF). */
export async function uploadImage(postId: string, file: File): Promise<{ id: string }> {
  const form = new FormData();
  form.set("file", file);
  return read(await fetch("/api/posts/" + postId + "/images", { method: "POST", credentials: "same-origin", body: form }));
}

/** The user-facing text of any error thrown by these helpers. */
export function errorText(error: unknown) {
  return error instanceof ApiProblem ? error.message : reasons.dependency_unavailable;
}
