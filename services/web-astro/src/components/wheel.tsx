import { planetSymbols, zodiac, type Chart } from "@/lib/astro";
import { aspectLines, CENTRE, forward, houseMiddle, line, point, R, sector, spread, tickPath } from "@/lib/wheel-geometry";

/** Text presentation selector: keeps ☉ ♈ … as glyphs, never colour emoji. */
const TEXT = String.fromCharCode(0xfe0e);

/** The illustration on the landing page: the same geometry as a real chart, with a few bodies and equal houses. */
const demo: Chart = {
  timeKnown: true, houseSystem: "equal", moonSignUncertain: false,
  angles: { asc: { lon: 100 }, mc: { lon: 10 } },
  houses: Array.from({ length: 12 }, (_, index) => ({ house: index + 1, cusp: (100 + index * 30) % 360, sign: "" })),
  bodies: [
    { key: "Sun", lon: 33, sign: "Taurus", deg: 3, retrograde: false },
    { key: "Moon", lon: 128, sign: "Leo", deg: 8, retrograde: false },
    { key: "Mercury", lon: 47, sign: "Taurus", deg: 17, retrograde: true },
    { key: "Venus", lon: 255, sign: "Sagittarius", deg: 15, retrograde: false },
    { key: "Mars", lon: 312, sign: "Aquarius", deg: 12, retrograde: false },
    { key: "Jupiter", lon: 190, sign: "Libra", deg: 10, retrograde: false },
  ],
  aspects: [
    { a: "Sun", b: "Moon", type: "square", orb: 5 }, { a: "Moon", b: "Venus", type: "trine", orb: 7 },
    { a: "Venus", b: "Mars", type: "sextile", orb: 3 }, { a: "Mars", b: "Sun", type: "square", orb: 9 },
    { a: "Jupiter", b: "Mars", type: "trine", orb: 2 }, { a: "Mercury", b: "Moon", type: "square", orb: 9 },
  ],
};

const elementClass = ["fire", "earth", "air", "water"];

export function Wheel({ chart }: { chart?: Chart }) {
  const live = !chart;
  const data = chart ?? demo;
  const angles = data.timeKnown ? data.angles : undefined;
  const asc = angles?.asc.lon ?? 0;
  const houses = data.timeKnown ? data.houses ?? [] : [];
  const cusps = houses.map((house) => house.cusp);
  const shown = spread(data.bodies);
  const chords = aspectLines(data.bodies, data.aspects, asc);
  const axes = angles ? [
    { lon: angles.asc.lon, label: "AC" }, { lon: angles.asc.lon + 180, label: "DC" },
    { lon: angles.mc.lon, label: "MC" }, { lon: angles.mc.lon + 180, label: "IC" },
  ] : [];
  return <svg className={live ? "wheel wheel-live" : "wheel"} viewBox="0 0 500 500" role="img"
    aria-label={live ? "Vòng bản đồ sao minh họa" : "Vòng bản đồ sao, có bảng dữ kiện bên dưới"}>
    <defs><radialGradient id={live ? "demo-light" : "chart-light"}><stop stopColor="#292040" /><stop offset="1" stopColor="#0d1226" /></radialGradient></defs>
    <circle cx={CENTRE} cy={CENTRE} r={R.frame} fill={`url(#${live ? "demo-light" : "chart-light"})`} />
    <g className="wheel-dial">
      {zodiac.map(([, , slug, glyph], index) => {
        const [x, y] = point(R.zodiacGlyph, index * 30 + 15, asc);
        return <g key={slug}>
          <path d={sector(R.zodiacInner, R.zodiacOuter, index * 30, index * 30 + 30, asc)} className={"wheel-sign " + elementClass[index % 4]} />
          <path d={line(R.zodiacInner, R.zodiacOuter, index * 30, asc)} className="wheel-ring" />
          <text x={x} y={y} dominantBaseline="central" textAnchor="middle" className={"wheel-zodiac " + elementClass[index % 4]}>{glyph + TEXT}</text>
        </g>;
      })}
      <path d={tickPath(asc)} className="wheel-tick" fill="none" />
    </g>
    {[R.frame, R.zodiacOuter, R.zodiacInner, R.houseOuter, R.houseInner].map((radius) =>
      <circle key={radius} cx={CENTRE} cy={CENTRE} r={radius} className="wheel-ring" />)}
    <circle cx={CENTRE} cy={CENTRE} r={R.aspect} className="wheel-ring wheel-aspect-ring" />
    {houses.length === 12 && <g className="wheel-houses">
      {cusps.map((cusp, index) => <path key={"c" + index} d={line(R.houseInner, R.zodiacInner, cusp, asc)} className="wheel-house" />)}
      {cusps.map((_, index) => {
        const [x, y] = point(R.houseNumber, houseMiddle(cusps, index), asc);
        return <text key={"n" + index} x={x} y={y} dominantBaseline="central" textAnchor="middle" className="wheel-house-number">{houses[index].house}</text>;
      })}
    </g>}
    {axes.length > 0 && <g className="wheel-axes">
      {axes.map(({ lon, label }) => {
        const [x, y] = point(R.axisLabel, lon, asc);
        return <g key={label}><path d={line(R.houseInner, R.zodiacOuter + 4, lon, asc)} className="wheel-axis" />
          <text x={x} y={y} dominantBaseline="central" textAnchor="middle" className="wheel-axis-label">{label}</text></g>;
      })}
    </g>}
    <g className="wheel-inner">
      {chords.map((chord) => <line key={chord.key} x1={chord.x1} y1={chord.y1} x2={chord.x2} y2={chord.y2} className={"wheel-aspect " + chord.kind} />)}
      {data.bodies.map((body) => {
        const at = shown.get(body.key) ?? body.lon;
        const moved = Math.min(forward(at, body.lon), forward(body.lon, at)) > 0.5;
        const [x, y] = point(R.planetGlyph, at, asc);
        const [dx, dy] = point(R.aspect, body.lon, asc);
        return <g key={body.key}>
          <path d={line(R.zodiacInner, R.zodiacInner - 6, body.lon, asc)} className="wheel-body-tick" />
          {moved && <path d={line(R.zodiacInner - 7, R.planetGlyph + 13.5, body.lon, asc, at)} className="wheel-leader" />}
          <circle cx={dx} cy={dy} r="1.8" className="wheel-aspect-dot" />
          <g transform={`translate(${x.toFixed(2)} ${y.toFixed(2)})`}>
            <circle r="12.5" className="wheel-point" />
            <text dominantBaseline="central" textAnchor="middle" className="wheel-planet">{(planetSymbols[body.key]?.[0] ?? "·") + TEXT}</text>
            {body.retrograde && <text x="10" y="10" dominantBaseline="central" textAnchor="middle" className="wheel-retro">℞</text>}
          </g>
        </g>;
      })}
    </g>
    {live && <>
      <path className="wheel-star" d="M250 236 Q252 248 264 250 Q252 252 250 264 Q248 252 236 250 Q248 248 250 236Z" />
      {[45, 135, 225, 315].map((angle) => {
        const radians = angle * Math.PI / 180;
        return <circle key={angle} cx={CENTRE + 234 * Math.cos(radians)} cy={CENTRE - 234 * Math.sin(radians)} r="2.2" className="wheel-star" />;
      })}
    </>}
  </svg>;
}
