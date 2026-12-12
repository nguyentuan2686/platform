"use client";
import { useRouter } from "next/navigation";
import { sideLabel, type DomainInfo, type Side } from "@/lib/posts";
import { ProvincePicker, type PickedProvince } from "./ProvincePicker";

/** List filters (province; side for lost items and pets): each change reloads the list with new query params. */
export function ListFilters({ domain, province, side }: { domain: DomainInfo; province?: PickedProvince; side?: Side }) {
  const router = useRouter();
  const go = (next: { province?: string; side?: string }) => {
    const query = new URLSearchParams();
    if (next.province) query.set("province", next.province);
    if (next.side) query.set("side", next.side);
    const qs = query.toString();
    router.push(`/${domain.slug}${qs ? "?" + qs : ""}`);
  };
  return <div className="filters">
    <ProvincePicker value={province} onChange={(p) => go({ province: p?.code, side })} />
    {domain.sides.length > 1 && <label className="side-filter">
      Loại tin
      <select value={side ?? ""} onChange={(e) => go({ province: province?.code, side: e.target.value })}>
        <option value="">Tất cả</option>
        {domain.sides.map((s) => <option key={s} value={s}>{sideLabel(domain.domain, s)}</option>)}
      </select>
    </label>}
  </div>;
}
