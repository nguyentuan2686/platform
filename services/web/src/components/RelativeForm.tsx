"use client";

import { startTransition, useActionState, useId, useRef, useState, type FormEvent } from "react";
import {
  deleteRelativeAction,
  renameRelativeAction,
  saveRelativeAction,
  type RelativeState,
} from "@/app/vi/tai-khoan/actions";
import { SegmentedInput } from "@platform/web-core/ui/SegmentedInput";
import type { Relation, Relative } from "@/lib/identity";
import { impliedGender, isRelation, LABEL_MAX, RELATION_LABEL, RELATIONS, relativeSummary } from "@/lib/relatives";

type Draft = { relation: Relation | ""; label: string; cal: "solar" | "lunar"; date: string; leap: boolean; time: string; gender: "male" | "female" | "" };
type Errors = NonNullable<NonNullable<RelativeState>["errors"]>;

const EMPTY: Draft = { relation: "", label: "", cal: "solar", date: "", leap: false, time: "", gender: "" };

function draftOf(r?: Relative): Draft {
  if (!r) return EMPTY;
  const { date, time } = relativeSummary(r.birth);
  return { relation: r.relation, label: r.label, cal: "solar", date, leap: false, time, gender: r.birth.gender };
}

function FieldError({ id, message }: { id: string; message?: string }) {
  if (!message) return null;
  return (
    <p id={id} className="field-error" role="alert">
      {message}
    </p>
  );
}

function Outcome({ state }: { state: RelativeState }) {
  if (state?.alert) {
    return (
      <p role="alert" className="form-alert">
        {state.alert}
      </p>
    );
  }
  return state?.done ? (
    <p role="status" className="auth-note">
      {state.done}
    </p>
  ) : null;
}

/**
 * "Thêm người thân" (no `relative`) or "Sửa thông tin" of an unlocked one: relation, Tên gọi and the birth.
 * Every field is state-bound, so React's reset after the action never empties what was typed or saved.
 * The relation fixes the gender (Nam/Nữ locked), except Cháu and Khác. The birth date is solar or lunar
 * as typed; identity stores the solar one. Consent is asked once, when the relative is added.
 */
export function RelativeForm({
  relative,
  initialRelation,
  next,
}: {
  relative?: Relative;
  /** A new relative of this relation (from the ask page); its gender follows as when picked. */
  initialRelation?: Relation;
  /** Posted back so the action returns there once the relative is saved (the ask page only). */
  next?: "/vi/hoi";
}) {
  const [state, action, pending] = useActionState<RelativeState, FormData>(saveRelativeAction, null);
  const [d, setD] = useState<Draft>(() =>
    relative || !initialRelation ? draftOf(relative) : { ...EMPTY, relation: initialRelation, gender: impliedGender(initialRelation) ?? "" },
  );
  const [consent, setConsent] = useState(false);
  const uid = useId();
  // React resets a <form action> after it runs, and a controlled <select> does not survive that reset: with
  // JS, dispatch from onSubmit instead (no reset), so the typed or saved values stay; without JS, `action` posts.
  const submit = (ev: FormEvent<HTMLFormElement>) => {
    ev.preventDefault();
    const fd = new FormData(ev.currentTarget);
    startTransition(() => action(fd));
  };
  const e: Errors = state?.errors ?? {};
  const set = <K extends keyof Draft>(k: K, v: Draft[K]) => setD((x) => ({ ...x, [k]: v }));
  const implied = d.relation ? impliedGender(d.relation) : null;
  const pickRelation = (v: string) => {
    const relation = isRelation(v) ? v : "";
    const g = relation ? impliedGender(relation) : null;
    setD((x) => ({ ...x, relation, gender: g ?? x.gender }));
  };
  const invalid = (k: keyof Errors) => ({
    "aria-invalid": e[k] ? true : undefined,
    "aria-describedby": e[k] ? `${uid}-err-${k}` : undefined,
  });

  return (
    <form action={action} onSubmit={submit} className="slip relative-form" noValidate autoComplete="off">
      <Outcome state={state} />
      {relative && <input type="hidden" name="id" value={relative.id} />}
      {next && !relative && <input type="hidden" name="next" value={next} />}
      <input type="hidden" name="calendar" value={relative?.calendar ?? "VN"} />
      <input type="hidden" name="zone" value={relative?.birth.zone ?? "Asia/Ho_Chi_Minh"} />
      <div className="form-row">
        <div className="field">
          <label htmlFor={`${uid}-relation`}>Quan hệ</label>
          <select id={`${uid}-relation`} name="relation" value={d.relation} onChange={(ev) => pickRelation(ev.target.value)} className="in" {...invalid("relation")}>
            <option value="">Chọn quan hệ</option>
            {RELATIONS.map((r) => (
              <option key={r} value={r}>
                {RELATION_LABEL[r]}
              </option>
            ))}
          </select>
          <FieldError id={`${uid}-err-relation`} message={e.relation} />
        </div>
        <div className="field">
          <label htmlFor={`${uid}-label`}>Tên gọi</label>
          <input
            id={`${uid}-label`}
            name="label"
            value={d.label}
            onChange={(ev) => set("label", ev.target.value)}
            maxLength={LABEL_MAX}
            className="in"
            placeholder="Ví dụ: Bé Na, Mẹ"
            {...invalid("label")}
          />
          <FieldError id={`${uid}-err-label`} message={e.label} />
        </div>
      </div>

      <fieldset className="field" aria-describedby={e.gender ? `${uid}-err-gender` : `${uid}-gender-hint`}>
        <legend>Giới tính</legend>
        <div className="gender-pick">
          {(["male", "female"] as const).map((g) => (
            <span key={g} className="gender-opt">
              <input
                id={`${uid}-${g}`}
                type="radio"
                name={implied ? undefined : "gender"}
                value={g}
                checked={d.gender === g}
                disabled={implied !== null}
                onChange={() => set("gender", g)}
              />
              <label htmlFor={`${uid}-${g}`}>{g === "male" ? "Nam" : "Nữ"}</label>
            </span>
          ))}
        </div>
        {implied && <input type="hidden" name="gender" value={implied} />}
        {e.gender ? (
          <FieldError id={`${uid}-err-gender`} message={e.gender} />
        ) : (
          <span id={`${uid}-gender-hint`} className="hint">
            {implied ? `Theo quan hệ ${RELATION_LABEL[d.relation as Relation]}.` : "Chọn Nam hay Nữ."}
          </span>
        )}
      </fieldset>

      <div className="form-row date-row">
        <fieldset className="field">
          <legend>Ngày sinh theo</legend>
          <div className="seg">
            {(["solar", "lunar"] as const).map((c) => (
              <span key={c}>
                <input id={`${uid}-cal-${c}`} type="radio" name="cal" value={c} checked={d.cal === c} onChange={() => set("cal", c)} />
                <label htmlFor={`${uid}-cal-${c}`}>{c === "solar" ? "Dương lịch" : "Âm lịch"}</label>
              </span>
            ))}
          </div>
          {d.cal === "lunar" && (
            <label className="check">
              <input type="checkbox" name="leap" value="1" checked={d.leap} onChange={(ev) => set("leap", ev.target.checked)} />
              Tháng nhuận
            </label>
          )}
        </fieldset>
        <div className="field" role="group" aria-labelledby={`${uid}-date-l`}>
          <span id={`${uid}-date-l`} className="field-label">
            Ngày sinh
          </span>
          <SegmentedInput
            name="date"
            idPrefix={`${uid}-date`}
            sep="/"
            segments={[
              { label: "Ngày", placeholder: "dd", len: 2 },
              { label: "Tháng", placeholder: "mm", len: 2 },
              { label: "Năm", placeholder: "yyyy", len: 4 },
            ]}
            maxFirst={[3, 1, 9]}
            value={d.date}
            onChange={(v) => set("date", v)}
            invalid={Boolean(e.date)}
            describedBy={e.date ? `${uid}-err-date` : undefined}
          />
          <FieldError id={`${uid}-err-date`} message={e.date} />
        </div>
        <div className="field" role="group" aria-labelledby={`${uid}-time-l`}>
          <span id={`${uid}-time-l`} className="field-label">
            Giờ sinh
          </span>
          <SegmentedInput
            name="time"
            idPrefix={`${uid}-time`}
            sep=":"
            segments={[
              { label: "Giờ", placeholder: "giờ", len: 2 },
              { label: "Phút", placeholder: "phút", len: 2 },
            ]}
            maxFirst={[2, 5]}
            value={d.time}
            onChange={(v) => set("time", v)}
            invalid={Boolean(e.time)}
            describedBy={e.time ? `${uid}-err-time` : undefined}
          />
          <FieldError id={`${uid}-err-time`} message={e.time} />
        </div>
      </div>

      {relative ? (
        <input type="hidden" name="consent" value="1" />
      ) : (
        <div className="field consent">
          <input
            id={`${uid}-consent`}
            name="consent"
            type="checkbox"
            value="1"
            checked={consent}
            onChange={(ev) => setConsent(ev.target.checked)}
            {...invalid("consent")}
          />
          <label htmlFor={`${uid}-consent`}>Ta được lưu ngày giờ sinh của người thân (đã mã hóa) để lập lá số cho họ.</label>
          <FieldError id={`${uid}-err-consent`} message={e.consent} />
        </div>
      )}
      <button type="submit" className="btn" disabled={pending} aria-busy={pending || undefined}>
        {pending ? "Đang lưu…" : relative ? "Lưu thay đổi" : "Lưu người thân"}
      </button>
    </form>
  );
}

/** "Đổi tên gọi" of a locked relative: the saved (or typed and refused) name comes back after the form resets. */
export function RenameRelativeForm({ relative }: { relative: Relative }) {
  const [state, action, pending] = useActionState<RelativeState, FormData>(renameRelativeAction, null);
  const uid = useId();
  const msg = state?.errors?.label;
  const shown = state?.values?.label ?? relative.label;
  return (
    <form action={action} className="slip relative-form" noValidate autoComplete="off">
      <Outcome state={state} />
      <input type="hidden" name="id" value={relative.id} />
      <div className="field">
        <label htmlFor={`${uid}-label`}>Tên gọi</label>
        <input
          key={shown}
          id={`${uid}-label`}
          name="label"
          defaultValue={shown}
          maxLength={LABEL_MAX}
          className="in"
          aria-invalid={msg ? true : undefined}
          aria-describedby={msg ? `${uid}-err-label` : undefined}
        />
        <FieldError id={`${uid}-err-label`} message={msg} />
      </div>
      <button type="submit" className="btn btn-ghost" disabled={pending}>
        Lưu tên gọi
      </button>
    </form>
  );
}

/** "Xóa" of an unlocked relative asks first, in a modal dialog; only its form carries `confirm=1`. */
export function DeleteRelative({ relative }: { relative: Relative }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const uid = useId();
  return (
    <>
      <button type="button" className="link-button" aria-label={`Xóa ${relative.label}`} onClick={() => dialog.current?.showModal()}>
        Xóa
      </button>
      <dialog ref={dialog} className="confirm-dialog" aria-labelledby={`${uid}-title`}>
        <form action={deleteRelativeAction}>
          <h2 id={`${uid}-title`} className="h-display">
            Xóa {relative.label}?
          </h2>
          <p>Ngày giờ sinh của người này sẽ được xóa hẳn khỏi tài khoản. Con có thể thêm lại sau.</p>
          <input type="hidden" name="id" value={relative.id} />
          <input type="hidden" name="confirm" value="1" />
          <div className="dialog-actions">
            <button type="button" className="btn btn-ghost" onClick={() => dialog.current?.close()}>
              Thôi
            </button>
            <button type="submit" className="btn">
              Xóa hẳn
            </button>
          </div>
        </form>
      </dialog>
    </>
  );
}
