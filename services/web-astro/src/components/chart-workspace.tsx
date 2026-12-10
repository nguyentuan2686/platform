"use client";
import { useEffect, useState, type FormEvent } from "react";
import Link from "next/link";
import { api, message, RequestProblem } from "@/lib/client";
import type { Chart, Place, Profile, Reading } from "@/lib/astro";
import { ChartData, Interpretation } from "./chart-data";

type Input = { label: string; date: string; time: string; known: boolean; placeText: string; houseSystem: string };
const empty: Input = { label: "", date: "", time: "", known: true, placeText: "", houseSystem: "placidus" };

export function ChartWorkspace() {
  const [profile, setProfile] = useState<Profile>();
  const [draft, setDraft] = useState(empty);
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
        setDraft({ date, time, label: saved.label, known: saved.birth.timeKnown, houseSystem: saved.houseSystem, placeText: saved.birth.placeLabel });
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
    if (!place) { setError("Chọn một thành phố từ kết quả tìm kiếm."); return; }
    setBusy(true); setError(""); setChart(undefined); setReading(undefined);
    try {
      const saved = await api<Profile>("profile", "PUT", {
        label: draft.label.trim(), houseSystem: draft.houseSystem,
        birth: { birth: draft.date + "T" + (draft.known ? draft.time : "12:00"), timeKnown: draft.known,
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
          <label>Ngày sinh<input required type="date" min="1900-01-01" max="2100-12-31" value={draft.date}
            disabled={profile?.birthLocked} onChange={(event) => change("date", event.target.value)} /></label>
          <label>Giờ sinh<input required={draft.known} disabled={!draft.known || profile?.birthLocked} type="time" value={draft.time}
            onChange={(event) => change("time", event.target.value)} /></label>
        </div>
        <label className="checkbox"><input type="checkbox" checked={!draft.known} disabled={profile?.birthLocked}
          onChange={(event) => change("known", !event.target.checked)} /> Tôi không biết giờ sinh</label>
        <label>Nơi sinh<input autoComplete="off" disabled={profile?.birthLocked} value={draft.placeText}
          onChange={(event) => { change("placeText", event.target.value); setPlace(undefined); setChoices([]); setPlaceError(""); }} /></label>
        {place ? <p className="hint">Múi giờ {place.zone}</p> : placedError ? <p role="status">{placedError}</p> : null}
        {choices.length > 0 && !place && <ul className="places" aria-label="Thành phố tìm thấy">{choices.map((city) => <li key={city.id}>
          <button type="button" onClick={() => {
            setPlace(city); setChoices([]); change("placeText", [city.name, city.region, city.country].filter(Boolean).join(", ").slice(0, 80));
          }}>{city.name} {city.region && "· " + city.region} {city.country && "· " + city.country}</button></li>)}</ul>}
        <label>Hệ nhà<select value={draft.houseSystem} disabled={profile?.birthLocked} onChange={(event) => change("houseSystem", event.target.value)}>
          <option value="placidus">Placidus</option><option value="whole-sign">Whole Sign</option><option value="equal">Equal</option></select></label>
        <button className="button" disabled={busy}>{busy ? "Đang tải…" : "Lưu và lập bản đồ sao"}</button>
      </form>
      <p className="disclaimer">Dữ liệu thành phố từ <a href="https://www.geonames.org/">GeoNames</a>.</p>
    </section>
    <div className="stack" aria-live="polite">
      {error && <p className="form-error" role="alert">{error}</p>}
      {chart && <ChartData chart={chart} />}
      {reading && <Interpretation reading={reading} title="Luận cơ bản" />}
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
