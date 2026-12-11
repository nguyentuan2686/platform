"use client";
import { useState } from "react";
import { ProvincePicker } from "@/components/ProvincePicker";
import { Field, type SectionProps } from "./Field";
import { LIMITS } from "./model";

const inVietnam = (lat: number, lng: number) => lat >= 8 && lat <= 24 && lng >= 102 && lng <= 110;
const round = (n: number) => String(Math.round(n * 100_000) / 100_000);

/**
 * Where it happened. Step 1: province search (old names shown as "Vĩnh Phúc (nay thuộc Phú Thọ)"; an old
 * province sends both codes) and "Dùng vị trí hiện tại" (Geolocation API; no map picker in M1).
 * Step 2: ward and up to five landmarks.
 */
export function LocationFields({ part, values, set, errors }: Pick<SectionProps, "values" | "set" | "errors"> & { part: "required" | "optional" }) {
  const [geo, setGeo] = useState("");
  if (part === "optional") {
    const landmarks = values.landmarks.length ? values.landmarks : [""];
    const setLandmark = (i: number, text: string) => set({ landmarks: landmarks.map((l, j) => (j === i ? text : l)) });
    return <fieldset className="field-group">
      <legend>Nơi cụ thể</legend>
      <Field label="Phường/xã" error={errors.ward}>
        {(p) => <input {...p} value={values.ward} maxLength={LIMITS.text} onChange={(e) => set({ ward: e.target.value })} />}
      </Field>
      {landmarks.map((text, i) => <Field key={i} label={`Địa điểm gần đó ${i + 1}`} error={i === 0 ? errors.landmarks : undefined}
        hint={i === 0 ? "Ví dụ: chợ, trường, bến xe" : undefined}>
        {(p) => <input {...p} value={text} maxLength={LIMITS.text} onChange={(e) => setLandmark(i, e.target.value)} />}
      </Field>)}
      {landmarks.length < LIMITS.landmarks &&
        <button type="button" className="link-button" onClick={() => set({ landmarks: [...landmarks, ""] })}>Thêm địa điểm</button>}
    </fieldset>;
  }

  const picked = values.provinceNew
    ? { code: values.provinceOld || values.provinceNew, name: values.provinceName || values.provinceOld || values.provinceNew }
    : undefined;

  function locate() {
    if (typeof navigator === "undefined" || !navigator.geolocation) {
      setGeo("Trình duyệt không hỗ trợ lấy vị trí.");
      return;
    }
    setGeo("Đang lấy vị trí…");
    navigator.geolocation.getCurrentPosition((position) => {
      const { latitude, longitude } = position.coords;
      if (!inVietnam(latitude, longitude)) { setGeo("Vị trí hiện tại nằm ngoài Việt Nam."); return; }
      set({ lat: round(latitude), lng: round(longitude) });
      setGeo("");
    }, () => {
      // Denied or unavailable: the post works without a pin, so only say so.
      setGeo("Không lấy được vị trí. Bạn vẫn đăng tin được mà không cần vị trí.");
    }, { timeout: 15_000, maximumAge: 60_000 });
  }

  return <div className="field-group">
    <ProvincePicker value={picked} error={errors.province}
      onChange={(next) => set(next
        ? { provinceNew: next.newCode ?? next.code, provinceOld: next.newCode ? next.code : "", provinceName: next.name }
        : { provinceNew: "", provinceOld: "", provinceName: "" })} />
    <div className="geo">
      {values.lat && values.lng
        ? <p>Đã ghim vị trí hiện tại ({values.lat}, {values.lng}). Người khác chỉ thấy vị trí gần đúng.{" "}
          <button type="button" className="link-button" onClick={() => set({ lat: "", lng: "" })}>Bỏ vị trí</button></p>
        : <button type="button" className="button secondary" onClick={locate}>Dùng vị trí hiện tại</button>}
      {geo && <p className="muted" role="status">{geo}</p>}
      {errors.location && <p className="field-error">{errors.location}</p>}
    </div>
  </div>;
}
