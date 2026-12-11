"use client";
import { SelectField, TextField, type SectionProps } from "./Field";
import { breedsOf, dictList, LIMITS } from "./model";

const sides: [string, string][] = [["LOST", "Lạc mất"], ["FOUND", "Tìm thấy"]];
const collar: [string, string][] = [["yes", "Có"], ["no", "Không"]];

/** Vật nuôi. Step 1: side, species, date. Step 2: breed of that species, color, marks, collar, name. */
export function PetForm({ step, values, set, errors, dictionary }: SectionProps) {
  const common = { values, set, errors };
  if (step === 1) {
    const species = dictList(dictionary, "species").map((s): [string, string] => [s.code, s.label]);
    return <>
      <SelectField label="Loại tin" name="side" empty="Chọn lạc hay tìm thấy" options={sides} {...common} />
      <SelectField label="Loài" name="species" empty="Chọn loài" options={species} {...common}
        set={(patch) => set({ ...patch, breed: "" })} />
      <TextField label={values.side === "FOUND" ? "Ngày thấy" : values.side === "LOST" ? "Ngày lạc" : "Ngày xảy ra"}
        name="eventDate" type="date" {...common} />
    </>;
  }
  const breeds = breedsOf(dictionary, values.species).map((b): [string, string] => [b.code, b.label]);
  const colors = dictList(dictionary, "colors").map((c): [string, string] => [c.code, c.label]);
  return <>
    <SelectField label="Giống" name="breed" empty="Không rõ / giống khác" options={breeds} {...common} />
    <SelectField label="Màu" name="color" empty="Không chọn" options={colors} {...common} />
    <TextField label="Đặc điểm nhận dạng" name="marks" maxLength={LIMITS.text} {...common} />
    <SelectField label="Vòng cổ" name="collar" empty="Không rõ" options={collar} {...common} />
    <TextField label="Tên vật nuôi" name="petName" maxLength={LIMITS.text} {...common} />
  </>;
}
