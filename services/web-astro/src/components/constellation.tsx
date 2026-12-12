import { CONSTELLATION_VIEWBOX, constellations, type ZodiacSlug } from "@/lib/constellations";

/**
 * The lines and stars of one zodiac figure, in the 0..100 view box. `animated` staggers the lines so they draw
 * themselves (CSS scale from the first star, transform + opacity only); without animation the final figure shows.
 */
export function ConstellationShape({ slug, animated = false }: { slug: ZodiacSlug; animated?: boolean }) {
  const { stars, lines } = constellations[slug];
  return <>
    <g className="constellation-lines">{lines.map(([a, b], index) => {
      const [x1, y1] = stars[a], [x2, y2] = stars[b];
      return <line key={a + "-" + b} x1={x1} y1={y1} x2={x2} y2={y2} vectorEffect="non-scaling-stroke"
        style={animated ? { transformOrigin: x1 + "px " + y1 + "px", animationDelay: (0.25 + index * 0.16).toFixed(2) + "s" } : undefined} />;
    })}</g>
    <g className="constellation-stars">{stars.map(([x, y, size], index) => <g key={index}>
      {size >= 2.4 && <circle cx={x} cy={y} r={size * 1.9} className="constellation-glow" />}
      <circle cx={x} cy={y} r={size * 0.62} />
    </g>)}</g>
  </>;
}

/** A standalone figure: labelled (role="img") on a sign page, decorative (aria-hidden) on cards. */
export function Constellation({ slug, label, className, animated = false }: {
  slug: ZodiacSlug; label?: string; className?: string; animated?: boolean;
}) {
  const box = "0 0 " + CONSTELLATION_VIEWBOX + " " + CONSTELLATION_VIEWBOX;
  const classes = ["constellation", animated ? "constellation-draw" : "", className ?? ""].filter(Boolean).join(" ");
  return label
    ? <svg className={classes} viewBox={box} role="img" aria-label={label}><ConstellationShape slug={slug} animated={animated} /></svg>
    : <svg className={classes} viewBox={box} aria-hidden="true" focusable="false"><ConstellationShape slug={slug} animated={animated} /></svg>;
}
