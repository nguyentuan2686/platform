import { planetSymbols, zodiac, type Chart, type Reading } from "@/lib/astro";
import { Wheel } from "./wheel";

export function ChartData({ chart }: { chart: Chart }) {
  return <section className="chart-data panel" aria-labelledby="chart-data-title">
    <h2 id="chart-data-title">Bản đồ sao của bạn</h2>
    {!chart.timeKnown && <p className="notice">Chưa có giờ sinh. Bản đồ bỏ qua cung Mọc và các nhà.</p>}
    {chart.houseFallback && <p className="notice">Đã dùng Whole Sign vì Placidus không xác định ở vĩ độ này.</p>}
    {chart.moonSignUncertain && <p className="notice">Cung Mặt Trăng chưa xác định chắc chắn.</p>}
    <Wheel chart={chart} />
    <details><summary>Bảng vị trí hành tinh</summary><table><thead><tr><th scope="col">Thiên thể</th><th scope="col">Cung</th><th scope="col">Độ</th>{chart.timeKnown && <th scope="col">Nhà</th>}</tr></thead>
      <tbody>{chart.bodies.map((body) => <tr key={body.key}><th scope="row">{planetSymbols[body.key]?.[1] ?? body.key}</th>
        <td>{chart.moonSignUncertain && body.key === "Moon" ? "Chưa xác định" : zodiac.find(([key]) => key === body.sign)?.[1] ?? body.sign}</td>
        <td>{chart.moonSignUncertain && body.key === "Moon" ? "—" : body.deg.toFixed(1) + "°"}</td>
        {chart.timeKnown && <td>{body.house ?? "—"}</td>}</tr>)}</tbody></table></details>
  </section>;
}

const headers: Record<string, string> = {
  opening: "Mở đầu", sun: "Mặt Trời", moon: "Mặt Trăng", planets: "Hành tinh", angles: "Các góc",
  houses: "Các nhà", aspects: "Góc chiếu", "moon-phase": "Pha trăng", "moon-sign": "Mặt Trăng theo cung",
  "moon-house": "Nhà của Mặt Trăng", "moon-ingress": "Giờ chuyển cung", "transit-aspects": "Góc chiếu hôm nay",
};
export function Interpretation({ reading, title }: { reading: Reading; title: string }) {
  return <section className="interpretation panel"><h2>{title}</h2>
    {reading.notices.map((notice) => <p className="notice" key={notice.code}>{notice.text}</p>)}
    {reading.sections.map((section) => <article key={section.id}><h3>{headers[section.id] ?? section.id}</h3>
      <p className="reading-copy">{section.text}</p></article>)}
    <p className="disclaimer">{reading.disclaimer}</p>
  </section>;
}
