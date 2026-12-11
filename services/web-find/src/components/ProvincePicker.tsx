"use client";
import { useId, useState } from "react";
import { useProvinces } from "@/lib/catalog";

export type PickedProvince = { code: string; name: string };

/** Province search box: type a new or pre-merger name, pick a suggestion; "Bỏ chọn" clears it. */
export function ProvincePicker({ value, onChange }: { value?: PickedProvince; onChange: (next?: PickedProvince) => void }) {
  const [query, setQuery] = useState("");
  const { hits, loading } = useProvinces(query, 8);
  const id = useId();
  if (value) {
    return <div className="picked">
      <span>Tỉnh/thành: <strong>{value.name}</strong></span>
      <button type="button" className="link-button" onClick={() => onChange(undefined)}>Bỏ chọn</button>
    </div>;
  }
  return <div className="province-picker">
    <label htmlFor={id}>Tỉnh/thành</label>
    <input id={id} type="search" value={query} placeholder="Gõ tên tỉnh, cũ hoặc mới" autoComplete="off" onChange={(e) => setQuery(e.target.value)} />
    {loading && <p className="muted">Đang tìm…</p>}
    {hits.length > 0 && <ul className="suggestions">
      {hits.map((hit) => {
        const name = hit.old && hit.new_name ? `${hit.name} (nay thuộc ${hit.new_name})` : hit.name;
        return <li key={hit.code}><button type="button" onClick={() => { setQuery(""); onChange({ code: hit.code, name }); }}>{name}</button></li>;
      })}
    </ul>}
  </div>;
}
