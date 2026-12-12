"use client";

import Link from "next/link";
import { useActionState, useId, useState, type FormEvent } from "react";
import { submitBirth, type FormState } from "@/app/vi/actions";
import { resolveBirthDate } from "@/lib/birthForm";
import { formatDmy, parseDmy } from "@platform/web-core/dateInput";
import { SegmentedInput } from "@platform/web-core/ui/SegmentedInput";
import { ZONES } from "@/lib/labels";
import { solarToLunar, yearCanChi } from "@/lib/lunar";
import { clearSubject, draftFromProfile, saveSubject, type BirthLike, type SubjectDraft } from "@/lib/subject";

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
 * Birth fields are filled only from the viewer's own saved chart (`saved`), and then a banner says so
 * and offers to start empty; nothing typed earlier is refilled from the browser. Họ tên starts from
 * the account's display name when there is one. What is submitted is kept in this browser
 * (lib/subject) only for the "Người xem" card of that chart.
 */
export function BirthForm({
  initialState = null,
  saved = null,
  viewerName = "",
  after,
}: {
  initialState?: FormState;
  saved?: BirthLike | null;
  viewerName?: string;
  /** A page the form lands on after saving, from AFTER_BIRTH (sent as the hidden `sau` field). */
  after?: string;
}) {
  const [state, action, pending] = useActionState(submitBirth, initialState);
  const errors = state?.errors ?? {};
  const v = state?.values;
  const uid = useId();
  const blank: SubjectDraft = { ...EMPTY, name: viewerName.slice(0, 80) };
  const [draft, setDraft] = useState<SubjectDraft>(() =>
    v
      ? {
          ...blank,
          cal: v.cal === "lunar" ? "lunar" : "solar",
          date: v.date,
          leap: v.leap === "1",
          time: v.time,
          gender: v.gender === "male" || v.gender === "female" ? v.gender : "",
          zone: v.zone || VN,
        }
      : saved
        ? { ...draftFromProfile(saved), name: blank.name }
        : blank,
  );
  const [abroad, setAbroad] = useState(draft.zone !== VN);
  const [dateTouched, setDateTouched] = useState(false);
  // The saved chart is in the form: say so, until the visitor picks what to do with it.
  const [fromSaved, setFromSaved] = useState(!v && saved !== null);
  const startEmpty = () => {
    setDraft({ ...EMPTY });
    setAbroad(false);
    setDateTouched(false);
    setFromSaved(false);
  };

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
  const [consent, setConsent] = useState(v?.consent === "1");
  const [why, setWhy] = useState<string[]>([]);

  // Say next to the button what is still missing, instead of a silent server round trip.
  const check = (e: FormEvent<HTMLFormElement>) => {
    const missing: string[] = [];
    const date = resolveBirthDate(draft.date, draft.cal, draft.leap);
    if (!draft.date) missing.push("ngày sinh");
    else if (!date.ok) missing.push("ngày sinh hợp lệ");
    if (!hint) missing.push("giờ sinh (giờ và phút)");
    if (!draft.gender) missing.push("giới tính Nam hay Nữ");
    if (!consent) missing.push("dấu đồng ý lưu ngày giờ sinh");
    setWhy(missing);
    if (missing.length > 0) {
      e.preventDefault();
      setDateTouched(true);
      return;
    }
    saveSubject({ ...draft, zone: abroad ? draft.zone : VN });
  };
  const serverErrors = Object.keys(errors).length > 0;

  return (
    <form action={action} onSubmit={check} className="slip birth-form" noValidate autoComplete="off">
      {after && <input type="hidden" name="sau" value={after} />}
      {fromSaved && saved && (
        <div className="saved-note" role="note">
          <p>
            <strong>Đây là lá số con đã lưu</strong> ({draftFromProfile(saved).date}, {draftFromProfile(saved).time},{" "}
            {saved.gender === "male" ? "Nam" : "Nữ"}).
          </p>
          <div className="saved-actions">
            <Link href="/vi/la-so" className="btn btn-sm">
              Dùng lá số này
            </Link>
            <button type="button" className="tag" onClick={() => setFromSaved(false)}>
              Sửa
            </button>
            <button type="button" className="tag" onClick={startEmpty}>
              Lập lá số mới (để trống)
            </button>
          </div>
        </div>
      )}
      <p className="req-note">
        <Req /> là thông tin bắt buộc
      </p>

      <div className="form-row name-row">
      <div className="field" data-guide="name">
        <label htmlFor={`${uid}-name`}>Họ tên</label>
        {/* No `name` attribute: the name never leaves this browser. */}
        <input
          id={`${uid}-name`}
          value={draft.name}
          onChange={(e) => set("name", e.target.value.slice(0, 80))}
          className="in"
          autoComplete="off"
          placeholder="Không bắt buộc"
        />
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
      </div>

      <div className="form-row date-row">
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
        <div className="field" data-guide="date" role="group" aria-labelledby={`${uid}-date-l`}>
          <span id={`${uid}-date-l`} className="field-label">
            Ngày sinh <Req />
          </span>
          <SegmentedInput
            name="date"
            idPrefix="date"
            sep="/"
            segments={[
              { label: "Ngày", placeholder: "dd", len: 2 },
              { label: "Tháng", placeholder: "mm", len: 2 },
              { label: "Năm", placeholder: "yyyy", len: 4 },
            ]}
            maxFirst={[3, 1, 9]}
            value={draft.date}
            onChange={(d) => set("date", d)}
            onBlur={() => setDateTouched(true)}
            invalid={Boolean(dateError)}
            describedBy={dateError ? "err-date" : `${uid}-date-hint`}
          />
          {dateError ? (
            <FieldError id="err-date" message={dateError} />
          ) : (
            <span id={`${uid}-date-hint`} className="hint" aria-live="polite">
              {echo || "Gõ liền số, ví dụ 15081994"}
            </span>
          )}
          {draft.cal === "lunar" && (
            <label className="check">
              <input type="checkbox" name="leap" value="1" checked={draft.leap} onChange={(e) => set("leap", e.target.checked)} />
              Tháng nhuận
            </label>
          )}
        </div>
        <div className="field" data-guide="time" role="group" aria-labelledby={`${uid}-time-l`}>
          <span id={`${uid}-time-l`} className="field-label">
            Giờ sinh <Req />
          </span>
          <SegmentedInput
            name="time"
            idPrefix="time"
            sep=":"
            segments={[
              { label: "Giờ", placeholder: "giờ", len: 2 },
              { label: "Phút", placeholder: "phút", len: 2 },
            ]}
            maxFirst={[2, 5]}
            value={draft.time}
            onChange={(t) => set("time", t)}
            invalid={Boolean(errors.time)}
            describedBy={errors.time ? "err-time" : `${uid}-time-hint`}
          />
          {errors.time ? (
            <FieldError id="err-time" message={errors.time} />
          ) : (
            <span id={`${uid}-time-hint`} className="hint">
              {hint || "Theo 24 giờ, ví dụ 08:30 hay 20:15"}
            </span>
          )}
        </div>
      </div>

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
          checked={consent}
          onChange={(e) => setConsent(e.target.checked)}
          required
          {...err("consent")}
        />
        <label htmlFor="consent">
          Ta được lưu ngày giờ sinh của con (đã mã hóa) để lập lá số.{" "}
          <Link href="/vi/chinh-sach-rieng-tu">Xem chính sách riêng tư</Link>. <Req />
        </label>
        <FieldError id="err-consent" message={errors.consent} />
      </div>

      {why.length > 0 && (
        <p className="submit-why" role="alert">
          Con còn thiếu: {why.join(", ")}.
        </p>
      )}
      {why.length === 0 && serverErrors && (
        <p className="submit-why" role="alert">
          Có ô chưa đúng, con xem dòng chữ đỏ ở trên nhé.
        </p>
      )}
      {state?.unavailable && (
        <p role="alert" className="submit-why">
          Lão Thiên Cơ đang cần một lát để xem lại thiên cơ. Con chờ chút rồi bấm lại nhé.
        </p>
      )}
      <button type="submit" className="btn" disabled={pending} aria-busy={pending || undefined}>
        <span className="stamp stamp-sm" aria-hidden="true">
          命
        </span>
        {pending ? "Lão Thiên Cơ đang xem…" : "Xin Lão Thiên Cơ xem giúp"}
      </button>
      <p className="fine">
        Không cần đăng nhập. Ngày giờ sinh không dùng vào việc khác.{" "}
        <button
          type="button"
          className="link-button forget"
          onClick={() => {
            clearSubject();
            startEmpty();
            setWhy([]);
          }}
        >
          Xóa thông tin trên máy này
        </button>
      </p>
    </form>
  );
}
