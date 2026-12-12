import { planetSymbols, zodiac, type Chart } from "@/lib/astro";

function position(radius: number, longitude: number, offset = 0) {
  const angle = (longitude - offset - 90) * Math.PI / 180;
  return [250 + radius * Math.cos(angle), 250 + radius * Math.sin(angle)] as const;
}

function tickPath(offset: number) {
  return Array.from({ length: 72 }, (_, index) => {
    const [x1, y1] = position(index % 6 === 0 ? 215 : 219, index * 5, offset);
    const [x2, y2] = position(224, index * 5, offset);
    return "M" + x1.toFixed(2) + " " + y1.toFixed(2) + "L" + x2.toFixed(2) + " " + y2.toFixed(2);
  }).join("");
}

const demoTicks = tickPath(0);
const demo: Chart["bodies"] = [
  { key: "Sun", lon: 33, sign: "Taurus", deg: 3, retrograde: false },
  { key: "Moon", lon: 128, sign: "Leo", deg: 8, retrograde: false },
  { key: "Venus", lon: 255, sign: "Sagittarius", deg: 15, retrograde: false },
  { key: "Mars", lon: 312, sign: "Aquarius", deg: 12, retrograde: false },
];

export function Wheel({ chart }: { chart?: Chart }) {
  const bodies = chart?.bodies ?? demo;
  const offset = chart?.angles?.asc.lon === undefined ? 0 : chart.angles.asc.lon - 270;
  const drawn = new Map<string, readonly [number, number]>();
  const occupied: number[] = [];
  for (const body of [...bodies].sort((a, b) => a.lon - b.lon)) {
    const nearby = occupied.filter((angle) => Math.min(Math.abs(angle - body.lon), 360 - Math.abs(angle - body.lon)) < 13).length;
    drawn.set(body.key, position(145 - Math.min(nearby, 3) * 21, body.lon, offset));
    occupied.push(body.lon);
  }
  const aspects = chart?.aspects.map(({ a, b, type }) => ({ a, b, type })) ??
    [{ a: "Sun", b: "Moon", type: "square" }, { a: "Moon", b: "Venus", type: "trine" },
      { a: "Venus", b: "Mars", type: "sextile" }, { a: "Mars", b: "Sun", type: "square" }];
  return <svg className={chart ? "wheel" : "wheel wheel-live"} viewBox="0 0 500 500" role="img"
    aria-label={chart ? "Vòng bản đồ sao, có bảng dữ kiện bên dưới" : "Vòng bản đồ sao minh họa"}>
    <defs><radialGradient id={chart ? "chart-light" : "demo-light"}><stop stopColor="#292040" /><stop offset="1" stopColor="#0d1226" /></radialGradient></defs>
    <circle cx="250" cy="250" r="229" fill={`url(#${chart ? "chart-light" : "demo-light"})`} />
    {[231, 224, 184, 166, 108, 40].map((radius) => <circle key={radius} cx="250" cy="250" r={radius} className="wheel-ring" />)}
    <g className="wheel-dial">
    <path d={offset === 0 ? demoTicks : tickPath(offset)} className="wheel-tick" fill="none" />
    {zodiac.map(([, , slug, glyph], i) => {
      const inside = position(184, i * 30, offset), outside = position(224, i * 30, offset);
      const label = position(205, i * 30 + 15, offset);
      return <g key={slug}><line x1={inside[0]} y1={inside[1]} x2={outside[0]} y2={outside[1]} className="wheel-ring" />
        <text x={label[0]} y={label[1]} dominantBaseline="central" textAnchor="middle" className="wheel-zodiac">{glyph + "\uFE0E"}</text></g>;
    })}
    </g>
    {chart?.houses?.map(({ house, cusp }) => {
      const a = position(51, cusp, offset), b = position(165, cusp, offset);
      return <line key={house} x1={a[0]} y1={a[1]} x2={b[0]} y2={b[1]} className="wheel-house" />;
    })}
    <g className="wheel-inner">
    {aspects.map(({ a, b, type }) => {
      const first = drawn.get(a), second = drawn.get(b);
      return first && second && <line key={a + b + type} x1={first[0]} y1={first[1]} x2={second[0]} y2={second[1]}
        className={type === "square" || type === "opposition" ? "wheel-aspect hard" : "wheel-aspect"} />;
    })}
    {bodies.map((body) => {
      const point = drawn.get(body.key);
      return point && <g key={body.key} transform={`translate(${point[0]} ${point[1]})`}>
        <circle r="13" className="wheel-point" /><text dominantBaseline="central" textAnchor="middle" className="wheel-planet">{planetSymbols[body.key]?.[0] ?? "·"}</text>
      </g>;
    })}
    </g>
    <path className="wheel-star" d="M250 220 Q254 246 280 250 Q254 254 250 280 Q246 254 220 250 Q246 246 250 220Z" />
    {[0,90,180,270].map((angle) => {
      const at = position(239, angle);
      return <circle key={angle} cx={at[0]} cy={at[1]} r="2.4" className="wheel-star" />;
    })}
  </svg>;
}
