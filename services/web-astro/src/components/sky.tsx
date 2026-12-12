import { ConstellationShape } from "@/components/constellation";
import type { ZodiacSlug } from "@/lib/constellations";

/**
 * The night sky behind every page: nebulae and the Milky Way (static) and three star layers of different
 * brightness, two of which twinkle. Pure CSS tiles (site.css), fixed behind the content, never hit-tested.
 */
export function Sky() {
  return <div className="sky" aria-hidden="true">
    <span className="sky-stars sky-far" /><span className="sky-stars sky-mid" /><span className="sky-stars sky-near" />
  </div>;
}

const drifting: { slug: ZodiacSlug; x: number; y: number; scale: number }[] = [
  { slug: "nhan-ma", x: 40, y: 330, scale: 1.7 },
  { slug: "su-tu", x: 470, y: 20, scale: 1.4 },
  { slug: "song-tu", x: 1000, y: 360, scale: 1.5 },
  { slug: "bo-cap", x: 1060, y: 10, scale: 1.2 },
];

/** Home hero: faint constellations drifting slowly behind the copy, and a shooting star every 8 s (two paths taking turns). */
export function HeroSky() {
  return <div className="hero-sky" aria-hidden="true">
    <svg className="hero-drift" viewBox="0 0 1200 560" preserveAspectRatio="xMidYMid slice" focusable="false">
      {drifting.map(({ slug, x, y, scale }) => <g key={slug} transform={"translate(" + x + " " + y + ") scale(" + scale + ")"}>
        <ConstellationShape slug={slug} />
      </g>)}
    </svg>
    <span className="shooting-star" /><span className="shooting-star late" />
  </div>;
}
