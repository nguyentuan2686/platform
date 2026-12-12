"use client";
import { Field, genderOptions, SelectField, TextField, type SectionProps } from "./Field";
import { dictList, kindLabels, LIMITS, subtopicsOf } from "./model";

/** Cùng mục đích. Step 1: topic (grouped by kind), dates. Step 2: subtopic, people, gender, ages, budget and kind-specific details. */
export function PurposeForm({ step, values, set, errors, dictionary }: SectionProps) {
  const common = { values, set, errors };
  const topics = dictList(dictionary, "purpose_topics");
  if (step === 1) {
    const kinds = [...new Set(topics.map((t) => t.kind ?? "ACTIVITY"))];
    return <>
      <Field label="Chủ đề" error={errors.topic}>
        {(p) => <select {...p} value={values.topic} onChange={(e) => set({ topic: e.target.value, subtopic: "" })}>
          <option value="">Chọn chủ đề</option>
          {kinds.map((kind) => <optgroup key={kind} label={kindLabels[kind] ?? kind}>
            {topics.filter((t) => (t.kind ?? "ACTIVITY") === kind).map((t) => <option key={t.code} value={t.code}>{t.label}</option>)}
          </optgroup>)}
        </select>}
      </Field>
      <TextField label="Từ ngày" name="dateFrom" type="date" {...common} />
      <TextField label="Đến ngày" name="dateTo" type="date" hint="Tin tự hết hạn sau ngày này." {...common} />
    </>;
  }
  const kind = topics.find((t) => t.code === values.topic)?.kind;
  const subtopics = subtopicsOf(dictionary, values.topic).map((t): [string, string] => [t.code, t.label]);
  return <>
    {subtopics.length > 0 && <SelectField label="Nhánh cụ thể" name="subtopic" empty="Không chọn" options={subtopics} {...common} />}
    <TextField label="Số người cần" name="peopleNeeded" type="number" inputMode="numeric" {...common} />
    <SelectField label="Giới tính mong muốn" name="wantGender" empty="Không chọn" options={genderOptions} {...common} />
    <TextField label="Tuổi từ" name="ageMin" type="number" inputMode="numeric" {...common} />
    <TextField label="Tuổi đến" name="ageMax" type="number" inputMode="numeric" {...common} />
    <TextField label="Trình độ" name="level" maxLength={LIMITS.text} {...common} />
    <TextField label="Ngân sách từ (₫)" name="budgetMin" type="number" inputMode="numeric" {...common} />
    <TextField label="Ngân sách đến (₫)" name="budgetMax" type="number" inputMode="numeric" {...common} />
    {kind === "TRAVEL" && <TextField label="Phương tiện" name="transport" maxLength={LIMITS.text} {...common} />}
    {kind === "STUDY" && <>
      <TextField label="Môn học" name="subject" maxLength={LIMITS.text} {...common} />
      <TextField label="Lớp" name="grade" maxLength={LIMITS.text} {...common} />
    </>}
  </>;
}
