"use client";
import { useEffect, useId, useState, type FormEvent } from "react";
import Link from "next/link";
import { SegmentedInput } from "@platform/web-core/ui/SegmentedInput";
import { api, message, RequestProblem } from "@/lib/client";
import type { Chart, Place, Profile, Reading } from "@/lib/astro";
import { apiTimeToHm, dmyToIso, hmToApi, isoToDmy } from "@/lib/birth-input";
import { ChartData, Interpretation } from "./chart-data";

/** `date` is typed as dd/mm/yyyy and `time` as hh:mm; the API gets yyyy-mm-dd and HH:mm (lib/birth-input). */
type Input = { label: string; date: string; time: string; known: boolean; placeText: string; houseSystem: string };
const empty: Input = { label: "", date: "", time: "", known: true, placeText: "", houseSystem: "placidus" };
const DATE_SEGMENTS = [
  { label: "Ngày", placeholder: "dd", len: 2 },
  { label: "Tháng", placeholder: "mm", len: 2 },
  { label: "Năm", placeholder: "yyyy", len: 4 },
];
const TIME_SEGMENTS = [
  { label: "Giờ", placeholder: "giờ", len: 2 },
  { label: "Phút", placeholder: "phút", len: 2 },
];

export function ChartWorkspace() {
  const uid = useId();
  const [profile, setProfile] = useState<Profile>();
  const [draft, setDraft] = useState(empty);
  const [fieldErrors, setFieldErrors] = useState<{ date?: string; time?: string }>({});
  const [place, setPlace] = useState<Place>();
  const [choices, setChoices] = useState<Place[]>([]);
  const [placedError, setPlaceError] = useState("");
  const [chart, setChart] = useState<Chart>();
  const [reading, setReading] = useState<Reading>();
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(true);

  useEffect(() => {
    const controller = new AbortController();
    async function load() {
      try {
        const saved = await api<Profile>("profile", "GET", undefined, controller.signal);
        setProfile(saved);
        const [date, time] = saved.birth.birth.split("T");
        setDraft({ date: isoToDmy(date), time: apiTimeToHm(time), label: saved.label, known: saved.birth.timeKnown, houseSystem: saved.houseSystem, placeText: saved.birth.placeLabel });
        setPlace({ id: "saved", name: saved.birth.placeLabel, country: "", region: "", lat: saved.birth.lat, lon: saved.birth.lon, zone: saved.birth.zone });
        const [computed, interpretation] = await Promise.allSettled([
          api<Chart>("chart", "GET", undefined, controller.signal),
          api<Reading>("readings/basic", "POST", { lang: "vi" }, controller.signal),
        ]);
        if (controller.signal.aborted) return;
        if (computed.status === "fulfilled") setChart(computed.value);
        if (interpretation.status === "fulfilled") setReading(interpretation.value);
        if (computed.status === "rejected") setError(message(computed.reason));
        else if (interpretation.status === "rejected") setError(message(interpretation.reason));
      } catch (error) {
        // catch-ok: browser code; the error is shown to the user (a 404 is "no profile yet")
        if (!controller.signal.aborted && !(error instanceof RequestProblem && error.status === 404)) setError(message(error));
      } finally {
        if (!controller.signal.aborted) setBusy(false);
      }
    }
    void load();
    return () => controller.abort();
  }, []);

  useEffect(() => {
    if (place || draft.placeText.trim().length < 2 || profile?.birthLocked) return;
    const controller = new AbortController();
    const timer = setTimeout(() => {
      api<Place[]>("places?q=" + encodeURIComponent(draft.placeText), "GET", undefined, controller.signal)
        .then((results) => { setChoices(results); setPlaceError(results.length ? "" : "Chưa tìm thấy thành phố này."); })
        .catch((error) => { if (!controller.signal.aborted) setPlaceError(message(error)); });
    }, 220);
    return () => { clearTimeout(timer); controller.abort(); };
  }, [draft.placeText, place, profile?.birthLocked]);

  function change<K extends keyof Input>(key: K, value: Input[K]) {
    setDraft((previous) => ({ ...previous, [key]: value }));
  }
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const date = dmyToIso(draft.date);
    const time = draft.known ? hmToApi(draft.time) : { ok: true as const, value: "12:00" };
    setFieldErrors({ date: date.ok ? undefined : date.error, time: time.ok ? undefined : time.error });
    if (!date.ok || !time.ok) return;
    if (!place) { setError("Chọn một thành phố từ kết quả tìm kiếm."); return; }
    setBusy(true); setError(""); setChart(undefined); setReading(undefined);
    try {
      const saved = await api<Profile>("profile", "PUT", {
        label: draft.label.trim(), houseSystem: draft.houseSystem,
        birth: { birth: date.value + "T" + time.value, timeKnown: draft.known,
          lat: place.lat, lon: place.lon, zone: place.zone, placeLabel: draft.placeText },
      });
      setProfile(saved);
      const [computed, interpretation] = await Promise.allSettled([api<Chart>("chart"), api<Reading>("readings/basic", "POST", { lang: "vi" })]);
      if (computed.status === "fulfilled") setChart(computed.value);
      if (interpretation.status === "fulfilled") setReading(interpretation.value);
      if (computed.status === "rejected") setError(message(computed.reason));
      else if (interpretation.status === "rejected") setError(message(interpretation.reason));
    } catch (error) { setError(message(error)); /* catch-ok: browser code; the error is shown to the user */ }
    finally { setBusy(false); }
  }
  return <div className="workspace-grid">
    <section className="panel"><h2>Hồ sơ sinh</h2>
      {profile?.birthLocked && <p className="notice">Hồ sơ đã khóa dữ kiện sinh sau lượt hỏi trả phí. Bạn vẫn có thể sửa tên hồ sơ.</p>}
      <form onSubmit={submit} className="profile-form" aria-busy={busy}>
        <label>Tên hồ sơ<input required maxLength={40} value={draft.label} onChange={(event) => change("label", event.target.value)} /></label>
        <div className="date-row">
          <div className="field" role="group" aria-labelledby={`${uid}-date-l`}>
            <span id={`${uid}-date-l`}>Ngày sinh</span>
            <SegmentedInput name="date" idPrefix={`${uid}-date`} sep="/" segments={DATE_SEGMENTS} maxFirst={[3, 1, 9]}
              value={draft.date} onChange={(value) => { change("date", value); setFieldErrors((e) => ({ ...e, date: undefined })); }}
              disabled={profile?.birthLocked} invalid={Boolean(fieldErrors.date)}
              describedBy={fieldErrors.date ? `${uid}-date-e` : `${uid}-date-h`} />
            {fieldErrors.date ? <p id={`${uid}-date-e`} className="field-error" role="alert">{fieldErrors.date}</p>
              : <span id={`${uid}-date-h`} className="hint">Ngày/tháng/năm, ví dụ 12031994</span>}
          </div>
          <div className="field" role="group" aria-labelledby={`${uid}-time-l`}>
            <span id={`${uid}-time-l`}>Giờ sinh</span>
            <SegmentedInput name="time" idPrefix={`${uid}-time`} sep=":" segments={TIME_SEGMENTS} maxFirst={[2, 5]}
              value={draft.time} onChange={(value) => { change("time", value); setFieldErrors((e) => ({ ...e, time: undefined })); }}
              disabled={!draft.known || profile?.birthLocked} invalid={Boolean(fieldErrors.time)}
              describedBy={fieldErrors.time ? `${uid}-time-e` : `${uid}-time-h`} />
            {fieldErrors.time ? <p id={`${uid}-time-e`} className="field-error" role="alert">{fieldErrors.time}</p>
              : <span id={`${uid}-time-h`} className="hint">Theo 24 giờ, ví dụ 08:30</span>}
          </div>
        </div>
        <label className="checkbox"><input type="checkbox" checked={!draft.known} disabled={profile?.birthLocked}
          onChange={(event) => { change("known", !event.target.checked); setFieldErrors((e) => ({ ...e, time: undefined })); }} /> Tôi không biết giờ sinh</label>
        <label>Nơi sinh<input autoComplete="off" disabled={profile?.birthLocked} value={draft.placeText}
          onChange={(event) => { change("placeText", event.target.value); setPlace(undefined); setChoices([]); setPlaceError(""); }} /></label>
        {place ? <p className="hint">Múi giờ {place.zone}</p> : placedError ? <p role="status">{placedError}</p>
          : <p className="hint">Gõ tên thành phố rồi chọn trong danh sách.</p>}
        {choices.length > 0 && !place && <ul className="places" aria-label="Thành phố tìm thấy">{choices.map((city) => <li key={city.id}>
          <button type="button" onClick={() => {
            setPlace(city); setChoices([]); change("placeText", [city.name, city.region, city.country].filter(Boolean).join(", ").slice(0, 80));
          }}>{city.name} {city.region && "· " + city.region} {city.country && "· " + city.country}</button></li>)}</ul>}
        <details className="advanced">
          <summary>Tùy chọn nâng cao</summary>
          <label>Hệ nhà<select value={draft.houseSystem} disabled={profile?.birthLocked} aria-describedby={`${uid}-house-h`}
            onChange={(event) => change("houseSystem", event.target.value)}>
            <option value="placidus">Placidus</option><option value="whole-sign">Whole Sign</option><option value="equal">Equal</option></select></label>
          <p id={`${uid}-house-h`} className="hint">Cách chia bầu trời thành 12 nhà. Không chắc thì giữ Placidus.</p>
        </details>
        <button className="button" disabled={busy}>{busy ? "Đang tải…" : "Lưu và lập bản đồ sao"}</button>
      </form>
      <p className="disclaimer">Dữ liệu thành phố từ <a href="https://www.geonames.org/">GeoNames</a>.</p>
    </section>
    <div className="stack" aria-live="polite">
      {error && <p className="form-error" role="alert">{error}</p>}
      {chart && <ChartData chart={chart} />}
      {reading && <Interpretation reading={reading} title="Luận cơ bản" chart={chart} />}
      {!chart && !busy && !error && <section className="panel"><h2>Đọc bản đồ sao</h2><p>Điền hồ sơ sinh để xem vị trí các hành tinh, nhà và góc chiếu của bạn.</p></section>}
    </div>
  </div>;
}

function localDate(zone: string) {
  const parts = new Intl.DateTimeFormat("en", { timeZone: zone, year: "numeric", month: "2-digit", day: "2-digit" }).formatToParts();
  return ["year", "month", "day"].map((key) => parts.find(({ type }) => type === key)?.value).join("-");
}

export function TodayWorkspace({ chartUrl }: { chartUrl: string }) {
  const [reading, setReading] = useState<Reading>();
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(true);
  useEffect(() => {
    const controller = new AbortController();
    const zone = Intl.DateTimeFormat().resolvedOptions().timeZone;
    api<Reading>("readings/today", "POST", { lang: "vi", date: localDate(zone), viewerZone: zone }, controller.signal)
      .then(setReading).catch((error) => { if (!controller.signal.aborted) setError(message(error)); })
      .finally(() => { if (!controller.signal.aborted) setBusy(false); });
    return () => controller.abort();
  }, []);
  return <div className="stack">{busy && <p role="status">Đang tính dữ kiện trong ngày…</p>}
    {error && <div><p className="form-error" role="alert">{error}</p><Link className="button secondary" href={chartUrl}>Mở hồ sơ sinh</Link></div>}
    {reading && <Interpretation reading={reading} title={reading.date ? "Ngày " + reading.date : "Luận trong ngày"} />}
  </div>;
}
