"use client";
import { ProvincePicker } from "@/components/ProvincePicker";
import { genderOptions, SelectField, TextField, type SectionProps } from "./Field";
import { LIMITS } from "./model";

const levels: [string, string][] = [["1", "1 – thoải mái"], ["2", "2"], ["3", "3"], ["4", "4"], ["5", "5 – rất gọn gàng"]];
const schedules: [string, string][] = [["EARLY", "Ngủ sớm, dậy sớm"], ["LATE", "Ngủ muộn, dậy muộn"]];
const smoking: [string, string][] = [["NO", "Không hút"], ["YES", "Có hút"], ["INTOLERANT", "Không chấp nhận khói thuốc"]];
const pets: [string, string][] = [["NO", "Không nuôi"], ["YES", "Có nuôi"], ["INTOLERANT", "Không chấp nhận vật nuôi"]];

/** Ở ghép. Step 1: areas (or a pin + radius), wanted gender, max budget, move-in date. Step 2: habits and background. */
export function RoommateForm({ step, values, set, errors }: SectionProps) {
  const common = { values, set, errors };
  if (step === 1) {
    return <>
      <TextField label="Khu vực mong muốn" name="areas" hint="Cách nhau bằng dấu phẩy, tối đa 10 khu vực." maxLength={LIMITS.areas * (LIMITS.text + 2)} {...common} />
      <TextField label="Bán kính (km)" name="radiusKm" type="number" inputMode="numeric"
        hint="Cần khi chỉ dùng vị trí hiện tại, không nhập khu vực." {...common} />
      <SelectField label="Giới tính mong muốn" name="wantGender" empty="Chọn" options={genderOptions} {...common} />
      <TextField label="Ngân sách tối đa (₫/tháng)" name="budgetMax" type="number" inputMode="numeric" {...common} />
      <TextField label="Ngày dọn vào" name="moveInDate" type="date" {...common} />
    </>;
  }
  const hometown = values.hometown ? { code: values.hometown, name: values.hometownName || values.hometown } : undefined;
  return <>
    <TextField label="Ngân sách tối thiểu (₫/tháng)" name="budgetMin" type="number" inputMode="numeric" {...common} />
    <div className="field">
      <label className="checkbox"><input type="checkbox" checked={values.hasRoom} onChange={(e) => set({ hasRoom: e.target.checked })} />
        Tôi đã có phòng, cần tìm người ở cùng</label>
    </div>
    <TextField label="Trường" name="school" maxLength={LIMITS.title} {...common} />
    <ProvincePicker label="Quê quán" value={hometown} error={errors.hometown}
      onChange={(next) => set(next ? { hometown: next.code, hometownName: next.name } : { hometown: "", hometownName: "" })} />
    <SelectField label="Mức gọn gàng" name="cleanliness" empty="Không chọn" options={levels} {...common} />
    <SelectField label="Giờ giấc" name="schedule" empty="Không chọn" options={schedules} {...common} />
    <SelectField label="Hút thuốc" name="smoking" empty="Không chọn" options={smoking} {...common} />
    <SelectField label="Vật nuôi" name="pets" empty="Không chọn" options={pets} {...common} />
  </>;
}
