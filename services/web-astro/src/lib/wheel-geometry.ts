/**
 * Geometry of the natal wheel (viewBox 0 0 500 500, centre 250/250). A Western chart runs COUNTER-CLOCKWISE with the
 * Ascendant at 9 o'clock: longitude `lon` sits at screen angle 180° + (lon − asc), measured like on paper (0° = right,
 * counter-clockwise positive, y up). Without a birth time `asc` is 0, so 0° Aries is at the left.
 */
export const CENTRE = 250;
export const R = {
  frame: 226,
  zodiacOuter: 222,
  zodiacGlyph: 206,
  zodiacInner: 190,
  planetGlyph: 165,
  houseOuter: 146,
  houseNumber: 135,
  houseInner: 124,
  aspect: 116,
  axisLabel: 238,
} as const;
/** Smallest angular gap between two planet glyphs on the planet ring, in degrees. */
export const MIN_GAP = 10;

const norm = (angle: number) => ((angle % 360) + 360) % 360;

/** Screen angle of an ecliptic longitude, in [0, 360): 180 = left, 90 = top. */
export function screenAngle(lon: number, asc = 0) {
  return norm(180 + lon - asc);
}

/** SVG point at `radius` from the centre for an ecliptic longitude. */
export function point(radius: number, lon: number, asc = 0): readonly [number, number] {
  const angle = screenAngle(lon, asc) * Math.PI / 180;
  return [CENTRE + radius * Math.cos(angle), CENTRE - radius * Math.sin(angle)] as const;
}

export function line(r1: number, r2: number, lon: number, asc = 0, lon2 = lon) {
  const [x1, y1] = point(r1, lon, asc), [x2, y2] = point(r2, lon2, asc);
  return `M${x1.toFixed(2)} ${y1.toFixed(2)}L${x2.toFixed(2)} ${y2.toFixed(2)}`;
}

/** Degree ticks on the inner edge of the zodiac ring: every 5°, longer every 10°. */
export function tickPath(asc = 0) {
  return Array.from({ length: 72 }, (_, index) =>
    line(R.zodiacInner, R.zodiacInner + (index % 2 === 0 ? 7 : 4), index * 5, asc)).join("");
}

/** Annular sector between two radii from `from` to `to` longitude (counter-clockwise), for a sign's tint. */
export function sector(inner: number, outer: number, from: number, to: number, asc = 0) {
  const [ax, ay] = point(outer, from, asc), [bx, by] = point(outer, to, asc);
  const [cx, cy] = point(inner, to, asc), [dx, dy] = point(inner, from, asc);
  const f = (n: number) => n.toFixed(2);
  // Longitude grows counter-clockwise on screen, which is sweep-flag 0 in SVG's y-down space.
  return `M${f(ax)} ${f(ay)}A${outer} ${outer} 0 0 0 ${f(bx)} ${f(by)}L${f(cx)} ${f(cy)}A${inner} ${inner} 0 0 1 ${f(dx)} ${f(dy)}Z`;
}

/** Counter-clockwise distance from `a` to `b`, in [0, 360). */
export function forward(a: number, b: number) {
  return norm(b - a);
}

/** Longitude halfway along house `index` (0-based) of the given cusps, for its number. */
export function houseMiddle(cusps: number[], index: number) {
  const start = cusps[index], end = cusps[(index + 1) % cusps.length];
  return norm(start + forward(start, end) / 2);
}

/**
 * Spreads glyphs sideways along the planet ring so no two are closer than `gap` degrees. Bodies that crowd together form
 * a cluster, laid out `gap` apart and centred on the mean of their true longitudes; clusters that then touch merge. The
 * circle is cut at its widest empty gap, so a cluster never straddles the cut. Returns the display longitude per key.
 */
export function spread(bodies: { key: string; lon: number }[], gap = MIN_GAP): Map<string, number> {
  const result = new Map<string, number>();
  if (bodies.length === 0) return result;
  const sorted = [...bodies].map((body) => ({ key: body.key, lon: norm(body.lon) })).sort((a, b) => a.lon - b.lon);
  let cut = 0, widest = -1;
  sorted.forEach((body, index) => {
    const space = index === sorted.length - 1 ? sorted[0].lon + 360 - body.lon : sorted[index + 1].lon - body.lon;
    if (space > widest) { widest = space; cut = (index + 1) % sorted.length; }
  });
  const ordered = [...sorted.slice(cut), ...sorted.slice(0, cut)];
  const base = ordered[0].lon;
  const unwrapped = ordered.map((body) => ({ key: body.key, lon: base + forward(base, body.lon) }));
  type Cluster = { members: typeof unwrapped; centre: number };
  const first = (c: Cluster) => c.centre - (c.members.length - 1) * gap / 2;
  const last = (c: Cluster) => c.centre + (c.members.length - 1) * gap / 2;
  let clusters: Cluster[] = unwrapped.map((body) => ({ members: [body], centre: body.lon }));
  for (let merged = true; merged;) {
    merged = false;
    for (let index = 0; index + 1 < clusters.length; index++) {
      const a = clusters[index], b = clusters[index + 1];
      if (first(b) - last(a) < gap - 1e-9) {
        const members = [...a.members, ...b.members];
        const centre = members.reduce((sum, body) => sum + body.lon, 0) / members.length;
        clusters = [...clusters.slice(0, index), { members, centre }, ...clusters.slice(index + 2)];
        merged = true;
        break;
      }
    }
  }
  for (const cluster of clusters) {
    cluster.members.forEach((body, index) => result.set(body.key, norm(first(cluster) + index * gap)));
  }
  return result;
}

export type AspectKind = "hard" | "soft";
/** Conjunctions are not drawn (the glyphs already sit together); other types are hard or soft. */
export function aspectKind(type: string): AspectKind | undefined {
  if (type === "square" || type === "opposition") return "hard";
  if (type === "trine" || type === "sextile") return "soft";
  return undefined;
}

/** Aspect chords for the bodies drawn on the wheel, both ends on the aspect circle at each body's true longitude. */
export function aspectLines(bodies: { key: string; lon: number }[], aspects: { a: string; b: string; type: string }[], asc = 0) {
  const at = new Map(bodies.map((body) => [body.key, body.lon]));
  return aspects.flatMap(({ a, b, type }) => {
    const kind = aspectKind(type), from = at.get(a), to = at.get(b);
    if (!kind || from === undefined || to === undefined || a === b) return [];
    const [x1, y1] = point(R.aspect, from, asc), [x2, y2] = point(R.aspect, to, asc);
    return [{ key: a + "-" + type + "-" + b, kind, x1, y1, x2, y2 }];
  });
}
