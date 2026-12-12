"use client";
import { useState } from "react";
import { Field, SelectField, TextField, type SectionProps } from "./Field";
import { categoryGroups, dictList, isDocument, LIMITS } from "./model";

const sides: [string, string][] = [["LOST", "Mất"], ["FOUND", "Nhặt được"]];

/** Đồ thất lạc. Step 1: side, category (grouped, filterable), date. Step 2: color, material, brand; document fields for DOCUMENT categories. */
export function LostItemForm({ step, values, set, errors, dictionary, editing }: SectionProps) {
  const [filter, setFilter] = useState("");
  const common = { values, set, errors };
  if (step === 1) {
    const groups = categoryGroups(dictionary, filter);
    // Keep the chosen category selectable even when the filter hides it.
    const chosen = dictList(dictionary, "item_categories").find((c) => c.code === values.category);
    const hidden = chosen && !groups.some((g) => g.items.some((i) => i.code === chosen.code));
    return <>
      <SelectField label="Loại tin" name="side" empty="Chọn mất hay nhặt được" options={sides} {...common} />
      <div className="field">
        <label htmlFor="category-filter">Lọc danh sách</label>
        <input id="category-filter" type="search" value={filter} placeholder="Ví dụ: cccd, ví, chìa khóa" autoComplete="off"
          onChange={(e) => setFilter(e.target.value)} />
      </div>
      <Field label="Loại đồ" error={errors.category}>
        {(p) => <select {...p} value={values.category} onChange={(e) => set({ category: e.target.value })}>
          <option value="">Chọn loại đồ</option>
          {hidden && <option value={chosen.code}>{chosen.label}</option>}
          {groups.map((g) => <optgroup key={g.group} label={g.label}>
            {g.items.map((i) => <option key={i.code} value={i.code}>{i.label}</option>)}
          </optgroup>)}
        </select>}
      </Field>
      <TextField label={values.side === "FOUND" ? "Ngày nhặt được" : values.side === "LOST" ? "Ngày mất" : "Ngày xảy ra"}
        name="eventDate" type="date" {...common} />
    </>;
  }
  const options = (key: string) => dictList(dictionary, key).map((c): [string, string] => [c.code, c.label]);
  const document = isDocument(dictionary, values.category);
  return <>
    <SelectField label="Màu" name="color" empty="Không chọn" options={options("colors")} {...common} />
    <SelectField label="Chất liệu" name="material" empty="Không chọn" options={options("materials")} {...common} />
    <TextField label="Hiệu" name="brand" maxLength={LIMITS.text} {...common} />
    {document && <fieldset className="field-group doc">
      <legend>Thông tin giấy tờ</legend>
      <p className="rules">Chỉ dùng để so khớp kín, không ai nhìn thấy</p>
      {editing && <p className="muted">Số đã lưu không hiển thị lại. Để trống thì giữ số đã lưu; nếu đổi sang loại giấy tờ khác, hãy nhập lại.</p>}
      {/* Never offered by browser autofill or stored in its form history. */}
      <TextField label="Số giấy tờ" name="docNumber" maxLength={LIMITS.doc} autoComplete="off" {...common} />
      <TextField label="Họ tên trên giấy tờ" name="docHolder" maxLength={LIMITS.holder} autoComplete="off" {...common} />
    </fieldset>}
  </>;
}
