import { planetSymbols, zodiac, type Chart, type Reading } from "@/lib/astro";
import { balance, bigThree, degree, dominant, itemHeading, type Balance } from "@/lib/chart-summary";
import { Wheel } from "./wheel";

/** Symbols get the text presentation selector so they never turn into colour emoji; letters (AC) stay as they are. */
const glyph = (symbol: string) => symbol.split(" ").map((part) => /^[A-Za-z]*$/.test(part) ? part : part + String.fromCharCode(0xfe0e)).join(" ");

function BigThree({ chart }: { chart: Chart }) {
  return <section className="big-three" aria-labelledby="big-three-title">
    <h3 id="big-three-title">Bộ ba</h3>
    <ul>{bigThree(chart).map((placement) => <li key={placement.title} className="placement">
      <span className="sigil" aria-hidden="true">{glyph(placement.glyph)}</span>
      <span className="placement-copy">
        <span className="placement-title">{placement.title}</span>
        {placement.sign ? <strong>{glyph(placement.sign.glyph)} {placement.sign.name}{placement.deg !== undefined && <span className="placement-deg"> {degree(placement.deg)}</span>}</strong>
          : <strong className="placement-missing">—</strong>}
        <small>{[placement.sign?.element && "Nguyên tố " + placement.sign.element.toLowerCase(), placement.note].filter(Boolean).join(" · ")}</small>
      </span>
    </li>)}</ul>
  </section>;
}

function Bars({ title, rows, total }: { title: string; rows: Balance; total: number }) {
  const lead = dominant(rows);
  return <div className="balance-group">
    <h4>{title}{lead && <span className="balance-lead"> · trội {lead}</span>}</h4>
    <ul>{rows.map((row) => <li key={row.label} className={row.label === lead ? "lead" : undefined}>
      <span className="balance-label">{row.label}</span>
      <span className="balance-bar" aria-hidden="true"><span style={{ width: (total ? row.count / total * 100 : 0) + "%" }} /></span>
      <span className="balance-count">{row.count}</span>
    </li>)}</ul>
  </div>;
}

function ChartBalance({ chart }: { chart: Chart }) {
  const counts = balance(chart);
  if (counts.total === 0) return null;
  return <section className="balance" aria-labelledby="balance-title">
    <h3 id="balance-title">Cân bằng</h3>
    <p className="hint">Đếm trên Mặt Trời đến Sao Thổ{chart.timeKnown ? " và cung Mọc" : ""}.</p>
    <div className="balance-grid">
      <Bars title="Nguyên tố" rows={counts.elements} total={counts.total} />
      <Bars title="Tính chất" rows={counts.modalities} total={counts.total} />
    </div>
  </section>;
}

export function ChartData({ chart }: { chart: Chart }) {
  return <section className="chart-data panel" aria-labelledby="chart-data-title">
    <h2 id="chart-data-title">Bản đồ sao của bạn</h2>
    {!chart.timeKnown && <p className="notice">Chưa có giờ sinh. Bản đồ bỏ qua cung Mọc và các nhà.</p>}
    {chart.houseFallback && <p className="notice">Đã dùng Whole Sign vì Placidus không xác định ở vĩ độ này.</p>}
    {chart.moonSignUncertain && <p className="notice">Cung Mặt Trăng chưa xác định chắc chắn.</p>}
    <BigThree chart={chart} />
    <Wheel chart={chart} />
    <p className="wheel-legend"><span className="legend-soft">Đường xanh: góc chiếu thuận</span> · <span className="legend-hard">đường đỏ: góc chiếu căng</span></p>
    <ChartBalance chart={chart} />
    <details><summary>Bảng vị trí hành tinh</summary><table><thead><tr><th scope="col">Thiên thể</th><th scope="col">Cung</th><th scope="col">Độ</th>{chart.timeKnown && <th scope="col">Nhà</th>}</tr></thead>
      <tbody>{chart.bodies.map((body) => <tr key={body.key}><th scope="row">{planetSymbols[body.key]?.[1] ?? body.key}{body.retrograde && " ℞"}</th>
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

/**
 * A reading. Sections that carry `items` (the basic reading) show one titled passage per item and are left out when no
 * passage was found, so the missing-knowledge line never shows; sections without `items` (today, older API) show `text`.
 */
export function Interpretation({ reading, title, chart }: { reading: Reading; title: string; chart?: Chart }) {
  const sections = reading.sections.filter((section) => !section.items || section.items.length > 0);
  return <section className="interpretation panel"><h2>{title}</h2>
    {reading.notices.map((notice) => <p className="notice" key={notice.code}>{notice.text}</p>)}
    {sections.map((section) => <article key={section.id} className={section.id === "opening" ? "reading-opening" : undefined}>
      {section.id !== "opening" && <h3><span className="section-star" aria-hidden="true">✦</span>{headers[section.id] ?? section.id}</h3>}
      {section.items ? section.items.map((item) => {
        const heading = itemHeading(item, chart);
        return <div key={item.key} className="passage">
          {heading && <h4><span className="passage-glyph" aria-hidden="true">{glyph(heading.glyph)}</span>{heading.text}</h4>}
          <p className="reading-copy">{item.text}</p>
        </div>;
      }) : <p className="reading-copy">{section.text}</p>}
    </article>)}
    <p className="disclaimer">{reading.disclaimer}</p>
  </section>;
}
