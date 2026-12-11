"use client";
import { useId, useState } from "react";
import { useProvinces } from "@/lib/catalog";

/** `newCode` is set for a pre-merger province: the new province it belongs to now. */
export type PickedProvince = { code: string; name: string; newCode?: string };

const DEFAULT_LABEL = "Tỉnh/thành";

/** Province search box: type a new or pre-merger name, pick a suggestion; "Bỏ chọn" clears it. */
export function ProvincePicker({ value, onChange, label = DEFAULT_LABEL, error }: {
  value?: PickedProvince; onChange: (next?: PickedProvince) => void; label?: string; error?: string;
}) {
  const [query, setQuery] = useState("");
  const { hits, loading } = useProvinces(query, 8);
  const id = useId();
  if (value) {
    return <div className="picked">
      <span>{label}: <strong>{value.name}</strong></span>
      <button type="button" className="link-button" aria-label={label === DEFAULT_LABEL ? undefined : `Bỏ chọn ${label.toLowerCase()}`}
        onClick={() => onChange(undefined)}>Bỏ chọn</button>
      {error && <p className="field-error">{error}</p>}
    </div>;
  }
  return <div className="province-picker">
    <label htmlFor={id}>{label}</label>
    <input id={id} type="search" value={query} placeholder="Gõ tên tỉnh, cũ hoặc mới" autoComplete="off" onChange={(e) => setQuery(e.target.value)}
      {...(error ? { "aria-invalid": true, "aria-describedby": id + "-error" } : {})} />
    {error && <p id={id + "-error"} className="field-error">{error}</p>}
    {loading && <p className="muted">Đang tìm…</p>}
    {hits.length > 0 && <ul className="suggestions">
      {hits.map((hit) => {
        const name = hit.old && hit.new_name ? `${hit.name} (nay thuộc ${hit.new_name})` : hit.name;
        return <li key={hit.code}><button type="button" onClick={() => {
          setQuery("");
          onChange({ code: hit.code, name, ...(hit.old && hit.new_code ? { newCode: hit.new_code } : {}) });
        }}>{name}</button></li>;
      })}
    </ul>}
  </div>;
}
