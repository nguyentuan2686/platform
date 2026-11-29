"use client";

import Link from "next/link";
import { useActionState, useEffect, useId, useState } from "react";
import { submitBirth, type FormState } from "@/app/vi/actions";
import { resolveBirthDate } from "@/lib/birthForm";
import { formatDmy, maskDate, parseDmy } from "@/lib/dateInput";
import { ZONES } from "@/lib/labels";
import { solarToLunar, yearCanChi } from "@/lib/lunar";
import { clearSubject, draftFromProfile, draftMatches, loadSubject, saveSubject, type BirthLike, type SubjectDraft } from "@/lib/subject";

const VN = "Asia/Ho_Chi_Minh";
const EMPTY: SubjectDraft = { name: "", cal: "solar", date: "", leap: false, time: "", gender: "", zone: VN };
const HOURS = ["Tý", "Sửu", "Dần", "Mão", "Thìn", "Tỵ", "Ngọ", "Mùi", "Thân", "Dậu", "Tuất", "Hợi"];

function FieldError({ id, message }: { id: string; message?: string }) {
  if (!message) return null;
  return (
    <p id={id} className="field-error" role="alert">
      {message}
    </p>
  );
}

const Req = () => (
  <span className="req" aria-hidden="true">
    *
  </span>
);

function MaleIcon() {
  return (
    <svg viewBox="0 0 32 32" aria-hidden="true" className="g-icon">
      <circle cx="13" cy="19" r="8" fill="none" stroke="currentColor" strokeWidth="2.2" />
      <path d="M19 13l8-8M20 5h7v7" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  );
}
function FemaleIcon() {
  return (
    <svg viewBox="0 0 32 32" aria-hidden="true" className="g-icon">
      <circle cx="16" cy="12" r="8" fill="none" stroke="currentColor" strokeWidth="2.2" />
      <path d="M16 20v10M11 25h10" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" />
    </svg>
  );
}

/** "giờ Thìn (07:00–08:59)" for a typed HH:mm (Việt Nam time), else "". */
export function hourHint(time: string): string {
  const t = /^(\d{1,2}):(\d{2})$/.exec(time);
  if (!t || Number(t[1]) > 23) return "";
  const i = Math.floor(((Number(t[1]) + 1) % 24) / 2);
  const from = (i * 2 + 23) % 24;
  const p = (n: number) => String(n).padStart(2, "0");
  return `giờ ${HOURS[i]} (${p(from)}:00–${p((from + 1) % 24)}:59)`;
}

/** The other calendar of what was typed, e.g. "Âm lịch: 19/12/1989, năm Kỷ Tỵ". */
export function otherCalendar(d: Pick<SubjectDraft, "cal" | "date" | "leap">): string {
  const typed = parseDmy(d.date);
  if (!typed) return "";
  const r = resolveBirthDate(d.date, d.cal, d.leap);
  if (!r.ok) return "";
  if (d.cal === "lunar") return `Dương lịch: ${formatDmy(r.solar)}`;
  const l = solarToLunar(r.solar);
  return `Âm lịch: ${formatDmy(l)}${l.leap ? " (tháng nhuận)" : ""}, năm ${yearCanChi(l.y)}`;
}

/**
 * The birth form: name (display only, never sent), calendar, dd/MM/yyyy date with a typing mask,
 * time, gender, consent. The birthplace stays Việt Nam unless "sinh ở nước ngoài" is ticked: it
 * changes the hour only for births abroad (chart-svc takes the zone's local standard time).
 * What was typed is kept in this browser (lib/subject) and refills the form on the next visit.
 */
export function BirthForm({ initialState = null, saved = null }: { initialState?: FormState; saved?: BirthLike | null }) {
  const [state, action, pending] = useActionState(submitBirth, initialState);
  const errors = state?.errors ?? {};
  const v = state?.values;
  const uid = useId();
  const [draft, setDraft] = useState<SubjectDraft>(() =>
    v
      ? {
          ...EMPTY,
          cal: v.cal === "lunar" ? "lunar" : "solar",
          date: v.date,
          leap: v.leap === "1",
          time: v.time,
          gender: v.gender === "male" || v.gender === "female" ? v.gender : "",
          zone: v.zone || VN,
        }
      : saved
        ? draftFromProfile(saved)
        : EMPTY,
  );
  const [abroad, setAbroad] = useState(draft.zone !== VN);
  const [dateTouched, setDateTouched] = useState(false);

  // After hydration: the browser's saved draft (with the name) wins when it is this profile, or there is none.
  useEffect(() => {
    const stored = loadSubject();
    if (!stored) return;
    if (v) {
      setDraft((d) => ({ ...d, name: stored.name }));
      return;
    }
    if (saved && !draftMatches(stored, saved)) return;
    setDraft(stored);
    setAbroad(stored.zone !== VN);
  }, [saved, v]);

  const set = <K extends keyof SubjectDraft>(k: K, value: SubjectDraft[K]) => setDraft((d) => ({ ...d, [k]: value }));
  const err = (k: keyof typeof errors) => ({
    "aria-invalid": errors[k] ? true : undefined,
    "aria-describedby": errors[k] ? `err-${k}` : undefined,
  });

  const complete = /^\d{2}\/\d{2}\/\d{4}$/.test(draft.date);
  const resolved = complete ? resolveBirthDate(draft.date, draft.cal, draft.leap) : null;
  const liveDateError = (dateTouched || complete) && draft.date && resolved && !resolved.ok ? resolved.error : undefined;
  const dateError = errors.date ?? liveDateError;
  const echo = otherCalendar(draft);
  const hint = hourHint(draft.time);

  return (
    <form action={action} onSubmit={() => saveSubject({ ...draft, zone: abroad ? draft.zone : VN })} className="slip birth-form" noValidate>
      {state?.unavailable && (
        <p role="alert" className="form-alert">
          Lão Thiên Cơ đang cần một lát để xem lại thiên cơ. Con chờ chút rồi thử lại nhé.
        </p>
      )}
      <p className="req-note">
        <Req /> là thông tin bắt buộc
      </p>

      <div className="field" data-guide="name">
        <label htmlFor={`${uid}-name`}>Họ tên</label>
        {/* No `name` attribute: the name never leaves this browser. */}
        <input
          id={`${uid}-name`}
          value={draft.name}
          onChange={(e) => set("name", e.target.value.slice(0, 80))}
          className="in"
          autoComplete="name"
          placeholder="Để ta gọi cho thân, ví dụ: Nguyễn Văn An"
          aria-describedby={`${uid}-name-hint`}
        />
        <span id={`${uid}-name-hint`} className="hint">
          Chỉ để hiển thị, lưu trên máy này, không gửi đi.
        </span>
      </div>

      <fieldset className="field" data-guide="cal">
        <legend>
          Ngày sinh theo <Req />
        </legend>
        <div className="seg">
          {(["solar", "lunar"] as const).map((c) => (
            <span key={c}>
              <input
                id={`cal-${c}`}
                type="radio"
                name="cal"
                value={c}
                checked={draft.cal === c}
                onChange={() => set("cal", c)}
              />
              <label htmlFor={`cal-${c}`}>{c === "solar" ? "Dương lịch" : "Âm lịch"}</label>
            </span>
          ))}
        </div>
      </fieldset>

      <div className="row2">
        <div className="field" data-guide="date">
          <label htmlFor="date">
            Ngày sinh <Req />
          </label>
          <input
            id="date"
            name="date"
            value={draft.date}
            onChange={(e) => set("date", maskDate(e.target.value))}
            onBlur={() => setDateTouched(true)}
            inputMode="numeric"
            autoComplete="off"
            placeholder="dd/mm/yyyy"
            maxLength={10}
            required
            className="in"
            aria-invalid={dateError ? true : undefined}
            aria-describedby={dateError ? "err-date" : `${uid}-date-hint`}
          />
          {dateError ? (
            <FieldError id="err-date" message={dateError} />
          ) : (
            <span id={`${uid}-date-hint`} className="hint" aria-live="polite">
              {echo || "Ngày/tháng/năm, ví dụ 15/01/1990"}
            </span>
          )}
          {draft.cal === "lunar" && (
            <label className="check">
              <input type="checkbox" name="leap" value="1" checked={draft.leap} onChange={(e) => set("leap", e.target.checked)} />
              Tháng nhuận
            </label>
          )}
        </div>
        <div className="field" data-guide="time">
          <label htmlFor="time">
            Giờ sinh <Req />
          </label>
          <input
            id="time"
            name="time"
            value={draft.time}
            onChange={(e) => set("time", e.target.value)}
            type="time"
            required
            className="in"
            {...err("time")}
          />
          {errors.time ? (
            <FieldError id="err-time" message={errors.time} />
          ) : (
            <span className="hint">{hint || "Giờ:phút, ví dụ 08:30"}</span>
          )}
        </div>
      </div>

      <fieldset className="field" data-guide="gender" aria-describedby={errors.gender ? "err-gender" : undefined}>
        <legend>
          Giới tính <Req />
        </legend>
        <div className="gender-pick">
          {(["male", "female"] as const).map((g) => (
            <span key={g} className="gender-opt">
              <input
                id={`gender-${g}`}
                type="radio"
                name="gender"
                value={g}
                checked={draft.gender === g}
                onChange={() => set("gender", g)}
                required
              />
              <label htmlFor={`gender-${g}`}>
                {g === "male" ? <MaleIcon /> : <FemaleIcon />}
                <span>{g === "male" ? "Nam" : "Nữ"}</span>
              </label>
            </span>
          ))}
        </div>
        <FieldError id="err-gender" message={errors.gender} />
      </fieldset>

      <div className="field abroad" data-guide="abroad">
        <label className="check">
          <input type="checkbox" checked={abroad} onChange={(e) => setAbroad(e.target.checked)} />
          Sinh ở nước ngoài
        </label>
        {abroad ? (
          <>
            <label htmlFor="zone" className="sr-only">
              Nơi sinh
            </label>
            <select id="zone" name="zone" value={draft.zone} onChange={(e) => set("zone", e.target.value)} className="in" {...err("zone")}>
              {ZONES.map((z) => (
                <option key={z.value} value={z.value}>
                  {z.label}
                </option>
              ))}
            </select>
            <span className="hint">Giờ sinh tính theo giờ chuẩn nơi sinh, nên nơi sinh chỉ cần khi sinh ở nước ngoài.</span>
          </>
        ) : (
          <input type="hidden" name="zone" value={VN} />
        )}
        <FieldError id="err-zone" message={errors.zone} />
      </div>

      <div className="field consent" data-guide="consent">
        <input
          id="consent"
          name="consent"
          type="checkbox"
          value="1"
          defaultChecked={v?.consent === "1"}
          required
          {...err("consent")}
        />
        <label htmlFor="consent">
          Ta được lưu ngày giờ sinh của con (đã mã hóa) để lập lá số.{" "}
          <Link href="/vi/chinh-sach-rieng-tu">Xem chính sách riêng tư</Link>. <Req />
        </label>
        <FieldError id="err-consent" message={errors.consent} />
      </div>
      <button type="submit" className="btn" disabled={pending}>
        <span className="stamp stamp-sm" aria-hidden="true">
          命
        </span>
        Xin Lão Thiên Cơ xem giúp
      </button>
      <p className="fine">
        Không cần đăng nhập. Ngày giờ sinh không được dùng vào việc khác.{" "}
        <button
          type="button"
          className="link-button forget"
          onClick={() => {
            clearSubject();
            setDraft(EMPTY);
            setAbroad(false);
          }}
        >
          Xóa thông tin trên máy này
        </button>
      </p>
    </form>
  );
}
