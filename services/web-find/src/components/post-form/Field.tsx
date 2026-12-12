"use client";
import { useId, type ReactNode } from "react";
import type { Dictionary } from "@/lib/posts";
import type { Errors, FormValues } from "./model";

/** What every domain section receives from PostForm. */
export type SectionProps = {
  step: 1 | 2; values: FormValues; set: (patch: Partial<FormValues>) => void; errors: Errors; dictionary?: Dictionary; editing: boolean;
};

export type ControlProps = { id: string; "aria-invalid"?: true; "aria-describedby"?: string };

/** A labelled control with an optional hint and its error message right under it. */
export function Field({ label, error, hint, children }: {
  label: string; error?: string; hint?: string; children: (props: ControlProps) => ReactNode;
}) {
  const id = useId();
  const describedBy = [hint ? id + "-hint" : "", error ? id + "-error" : ""].filter(Boolean).join(" ") || undefined;
  return <div className="field">
    <label htmlFor={id}>{label}</label>
    {children({ id, ...(error ? { "aria-invalid": true } : {}), ...(describedBy ? { "aria-describedby": describedBy } : {}) })}
    {hint && <small id={id + "-hint"} className="muted">{hint}</small>}
    {error && <p id={id + "-error"} className="field-error">{error}</p>}
  </div>;
}

/** A text input bound to one string field of the form. */
export function TextField({ label, name, values, set, errors, hint, type = "text", maxLength, inputMode, autoComplete }: {
  label: string; name: keyof FormValues; values: FormValues; set: SectionProps["set"]; errors: Errors; hint?: string;
  type?: "text" | "date" | "number"; maxLength?: number; inputMode?: "numeric"; autoComplete?: "off";
}) {
  return <Field label={label} error={errors[name]} hint={hint}>
    {(p) => <input {...p} type={type} value={String(values[name])} maxLength={maxLength} inputMode={inputMode} autoComplete={autoComplete}
      onChange={(e) => set({ [name]: e.target.value } as Partial<FormValues>)} />}
  </Field>;
}

/** A select bound to one string field; options are [value, label] pairs after an empty first option. */
export function SelectField({ label, name, values, set, errors, empty, options, hint }: {
  label: string; name: keyof FormValues; values: FormValues; set: SectionProps["set"]; errors: Errors;
  empty: string; options: [string, string][]; hint?: string;
}) {
  return <Field label={label} error={errors[name]} hint={hint}>
    {(p) => <select {...p} value={String(values[name])} onChange={(e) => set({ [name]: e.target.value } as Partial<FormValues>)}>
      <option value="">{empty}</option>
      {options.map(([value, text]) => <option key={value} value={value}>{text}</option>)}
    </select>}
  </Field>;
}

export const genderOptions: [string, string][] = [["ANY", "Không yêu cầu"], ["MALE", "Nam"], ["FEMALE", "Nữ"]];
