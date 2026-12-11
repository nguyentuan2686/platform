/** The fixed anti-scam notice shown on every post (and, from M3, next to contact). Copy is fixed by the spec. */
export const SCAM_WARNING =
  "Cảnh báo: Không chuyển tiền cọc, phí ship trước hay bất kỳ khoản nào để nhận lại đồ/vật nuôi; không gửi mã OTP cho bất kỳ ai.";

export function ScamWarning() {
  return <p role="note" className="scam-warning">{SCAM_WARNING}</p>;
}
