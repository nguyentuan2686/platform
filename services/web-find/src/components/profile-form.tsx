"use client";
import Link from "next/link";
import { useEffect, useState, type FormEvent } from "react";
import { ApiProblem, errorText, getJson, sendJson } from "@/lib/api";

type Gender = "MALE" | "FEMALE" | "OTHER";
type Profile = { gender: Gender; birth_year: number; age: number; consent_at: string };
const genders: [Gender, string][] = [["MALE", "Nam"], ["FEMALE", "Nữ"], ["OTHER", "Khác"]];

/**
 * Where to go after saving: the same-site path in `?next=` (set by the posting form when the profile is
 * missing), "/" for any other value, undefined when there is no `next`. The value must start with a single
 * "/", hold no control characters or backslashes (the URL parser strips tab/newline, so "/\t/evil.com"
 * would become "//evil.com"), and still resolve to `origin`.
 */
export function safeNext(search: string, origin: string): string | undefined {
  const next = new URLSearchParams(search).get("next");
  if (next === null) return undefined;
  if (!/^\/(?!\/)/.test(next) || /[\u0000-\u001f\u007f\\]/.test(next)) return "/";
  let url: URL;
  try {
    url = new URL(next, origin);
  } catch {
    // catch-ok: parsing untrusted input; an unparsable value falls back to the home page
    return "/";
  }
  if (url.origin !== origin) return "/";
  // Dot segments can normalize "/.//evil.com" to the path "//evil.com", which assign() reads as another host.
  const path = url.pathname + url.search + url.hash;
  return /^\/[\/\\]/.test(path) ? "/" : path;
}

export function ProfileForm() {
  const [state, setState] = useState<"loading" | "anon" | "ready">("loading");
  const [profile, setProfile] = useState<Profile>();
  const [gender, setGender] = useState<Gender | "">(""), [birthYear, setBirthYear] = useState(""), [consent, setConsent] = useState(false);
  const [busy, setBusy] = useState(false), [error, setError] = useState(""), [notice, setNotice] = useState("");

  function show(saved: Profile) {
    setProfile(saved); setGender(saved.gender); setBirthYear(String(saved.birth_year)); setConsent(true);
  }

  useEffect(() => {
    const controller = new AbortController();
    getJson<Profile>("profile", controller.signal).then((saved) => { show(saved); setState("ready"); }, (failure: unknown) => {
      if (controller.signal.aborted) return;
      if (failure instanceof ApiProblem && (failure.status === 401 || failure.status === 403)) { setState("anon"); return; }
      if (!(failure instanceof ApiProblem && failure.reason === "profile_missing")) setError(errorText(failure));
      setState("ready");
    });
    return () => controller.abort();
  }, []);

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setBusy(true); setError(""); setNotice("");
    try {
      show(await sendJson<Profile>("profile", "PUT", { gender, birth_year: Number(birthYear), consent }));
      setNotice("Đã lưu hồ sơ.");
      const next = safeNext(window.location.search, window.location.origin);
      if (next) window.location.assign(next);
    } catch (failure) {
      // catch-ok: browser code; the error is shown to the user
      setError(errorText(failure));
    } finally {
      setBusy(false);
    }
  }

  async function logout() {
    setBusy(true);
    try {
      await sendJson("auth/logout", "DELETE");
      window.location.assign("/");
    } catch (failure) {
      // catch-ok: browser code; the error is shown to the user
      setError(errorText(failure));
      setBusy(false);
    }
  }

  if (state === "loading") return <section className="panel"><p role="status">Đang tải hồ sơ…</p></section>;
  if (state === "anon") {
    return <section className="panel"><h1>Hồ sơ</h1>
      <p>Bạn cần <Link href="/dang-nhap">đăng nhập</Link> hoặc <Link href="/dang-ky">tạo tài khoản</Link> để có hồ sơ.</p></section>;
  }
  const maxYear = new Date().getFullYear() - 16;
  return <section className="panel">
    <h1>Hồ sơ</h1>
    <div className="rules">
      <p>Ứng dụng dành cho người <strong>từ 16 tuổi</strong> trở lên.</p>
      <ul>
        <li>Tìm người <strong>ở ghép</strong> và <strong>du lịch</strong>: từ 18 tuổi.</li>
        <li>Từ 16 đến 17 tuổi: chỉ <strong>học nhóm</strong> và <strong>hoạt động</strong>, và chỉ với người cùng độ tuổi 16–17.</li>
      </ul>
      <p>Giới tính và năm sinh không hiển thị công khai; chúng chỉ dùng để áp dụng các giới hạn trên.</p>
    </div>
    <form className="form-stack" onSubmit={save}>
      <label>Giới tính<select name="gender" required value={gender} onChange={(e) => setGender(e.target.value as Gender)}>
        <option value="" disabled>Chọn giới tính</option>
        {genders.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
      </select></label>
      <label>Năm sinh<input name="birth_year" type="number" inputMode="numeric" required min={1900} max={maxYear}
        value={birthYear} onChange={(e) => setBirthYear(e.target.value)} /></label>
      <label className="checkbox"><input type="checkbox" name="consent" required checked={consent} onChange={(e) => setConsent(e.target.checked)} />
        Tôi đồng ý để ứng dụng lưu và dùng thông tin này theo <Link href="/chinh-sach">chính sách quyền riêng tư</Link></label>
      <button className="button" disabled={busy}>{busy ? "Đang lưu…" : "Lưu hồ sơ"}</button>
    </form>
    {profile && <p>Tuổi hiện tại theo hồ sơ: {profile.age}</p>}
    {notice && <p className="notice" role="status">{notice}</p>}
    {error && <p className="form-error" role="alert">{error}</p>}
    <div className="action-row"><button type="button" className="button secondary" disabled={busy} onClick={() => void logout()}>Đăng xuất</button></div>
  </section>;
}
