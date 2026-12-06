export const errors: Record<string, string> = {
  no_profile: "Bạn cần lưu hồ sơ sinh trước.",
  session_required: "Bạn cần lưu hồ sơ hoặc đăng nhập trước.",
  account_required: "Đăng nhập để dùng lượt hỏi trả phí.",
  no_credits: "Tài khoản đã hết lượt hỏi.",
  free_quota: "Bạn đã dùng hết lượt hỏi miễn phí hôm nay.",
  follow_ups_exhausted: "Phiên hỏi này đã hết lượt hỏi tiếp.",
  dependency_unavailable: "Dịch vụ tạm thời gián đoạn. Bạn có thể thử lại.",
};
export class RequestProblem extends Error {
  constructor(readonly status: number, message: string) { super(message); }
}
export async function requestProblem(response: Response) {
  const error = await response.json().catch(() => ({}));
  const detail = Array.isArray(error.errors) ? error.errors.map((entry: {field?: string; message?: string}) =>
    typeof entry.message === "string" ? entry.message : "").join(" ") : "";
  const message = errors[error.reason] ?? (/(ambiguous|gap|nonexistent|does not exist|không tồn tại)/i.test(detail)
    ? "Giờ sinh trùng hoặc bị bỏ qua do đổi giờ địa phương. Kiểm tra giờ sinh rồi thử lại."
    : response.status === 409 ? "Yêu cầu chưa thể thực hiện với hồ sơ hiện tại."
    : response.status === 401 ? "Phiên đã hết hạn. Vui lòng đăng nhập lại."
    : response.status === 404 ? "Chưa tìm thấy dữ liệu."
    : response.status >= 500 ? errors.dependency_unavailable : "Kiểm tra thông tin rồi thử lại.");
  return new RequestProblem(response.status, message);
}
export async function api<T>(path: string, method = "GET", body?: unknown, signal?: AbortSignal): Promise<T> {
  const response = await fetch("/api/" + path, {
    method, signal, credentials: "same-origin",
    ...(body === undefined ? {} : { headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) }),
  });
  if (!response.ok) throw await requestProblem(response);
  return response.status === 204 ? undefined as T : response.json();
}
export function message(error: unknown) {
  return error instanceof RequestProblem ? error.message : errors.dependency_unavailable;
}
