import type { zodiac } from "@/lib/astro";

/** Side of the square view box every figure is drawn in (SVG user units). */
export const CONSTELLATION_VIEWBOX = 100;

/** [x, y, size]: size ~1.4 for faint stars up to 3 for the brightest (Aldebaran, Regulus, Antares, Spica...). */
export type Star = readonly [x: number, y: number, size: number];
/** Indexes into `stars`. */
export type Line = readonly [from: number, to: number];
export type Constellation = { readonly stars: readonly Star[]; readonly lines: readonly Line[] };
export type ZodiacSlug = (typeof zodiac)[number][2];

/**
 * Stylised, hand-placed figures of the twelve zodiac constellations: close to the real shapes (west to the
 * right as on a sky map), not astrometric. Pure data so the server renders the same SVG on every request.
 */
export const constellations: Record<ZodiacSlug, Constellation> = {
  // Mesarthim, Sheratan, Hamal, 41 Ari
  "bach-duong": {
    stars: [[18, 64, 1.8], [30, 56, 2.4], [58, 40, 3], [84, 48, 1.6]],
    lines: [[0, 1], [1, 2], [2, 3]],
  },
  // Hyades V (γ, Aldebaran, ε), horns to ζ and Elnath, λ/ο toward the Pleiades
  "kim-nguu": {
    stars: [[62, 58, 1.8], [40, 66, 3], [43, 46, 1.8], [12, 76, 2], [14, 22, 2.6], [76, 66, 1.5], [90, 60, 1.4], [84, 30, 1.6]],
    lines: [[0, 1], [1, 3], [0, 2], [2, 4], [0, 5], [5, 6]],
  },
  // Castor, Pollux and the two twins' bodies down to Alhena
  "song-tu": {
    stars: [[30, 14, 2.8], [50, 20, 3], [26, 44, 1.8], [18, 72, 1.8], [10, 80, 1.4], [52, 48, 1.6], [48, 66, 1.5], [44, 86, 2.6]],
    lines: [[0, 1], [0, 2], [2, 3], [3, 4], [1, 5], [5, 6], [6, 7]],
  },
  // Acubens, Asellus Australis/Borealis, ι, Altarf: an inverted Y
  "cu-giai": {
    stars: [[28, 82, 1.8], [50, 54, 2], [50, 38, 1.6], [44, 10, 1.8], [80, 80, 2.4]],
    lines: [[0, 1], [1, 2], [2, 3], [1, 4]],
  },
  // the Sickle from Regulus, the hind triangle Zosma, Denebola, Chertan
  "su-tu": {
    stars: [[72, 72, 3], [70, 54, 1.6], [74, 38, 2.4], [66, 24, 1.6], [76, 12, 1.5], [88, 18, 1.8], [36, 40, 2], [36, 62, 1.8], [8, 52, 2.6]],
    lines: [[0, 1], [1, 2], [2, 3], [3, 4], [4, 5], [2, 6], [6, 8], [8, 7], [7, 0]],
  },
  // Spica, Porrima, Vindemiatrix and the arms
  "xu-nu": {
    stars: [[56, 84, 3], [50, 52, 2], [36, 42, 1.8], [28, 18, 2], [32, 64, 1.6], [68, 48, 1.6], [88, 38, 1.8], [12, 74, 1.4], [8, 54, 1.4]],
    lines: [[0, 1], [1, 5], [5, 6], [1, 2], [2, 3], [2, 4], [4, 7], [7, 8]],
  },
  // Zubenelgenubi, Zubeneschamali, γ, σ, υ
  "thien-binh": {
    stars: [[30, 58, 2.4], [56, 24, 2.6], [82, 46, 1.6], [20, 86, 1.8], [78, 82, 1.4]],
    lines: [[0, 1], [1, 2], [2, 0], [0, 3], [2, 4]],
  },
  // the claws, Antares, and the long tail curling to Shaula
  "bo-cap": {
    stars: [[84, 10, 2], [88, 24, 2.2], [86, 38, 1.6], [70, 28, 1.6], [60, 38, 3], [54, 48, 1.8], [48, 62, 2], [44, 76, 1.8], [40, 88, 1.6],
      [28, 92, 1.6], [16, 86, 2], [10, 74, 1.6], [16, 64, 1.8], [26, 60, 2.6]],
    lines: [[0, 1], [1, 2], [1, 3], [3, 4], [4, 5], [5, 6], [6, 7], [7, 8], [8, 9], [9, 10], [10, 11], [11, 12], [12, 13]],
  },
  // the Teapot: Kaus Australis/Media/Borealis, Nunki, Ascella
  "nhan-ma": {
    stars: [[18, 58, 2], [34, 48, 2], [30, 74, 2.6], [44, 30, 2], [56, 50, 1.8], [74, 42, 2.6], [80, 62, 1.8], [58, 72, 2.2], [40, 12, 1.5]],
    lines: [[0, 1], [1, 2], [2, 0], [1, 3], [3, 4], [4, 1], [4, 5], [5, 6], [6, 7], [7, 4], [7, 2], [3, 8]],
  },
  // Algedi, Dabih down to Deneb Algedi: the sea-goat's arrowhead
  "ma-ket": {
    stars: [[82, 18, 2], [80, 32, 2.2], [66, 60, 1.6], [58, 78, 1.6], [42, 72, 1.6], [12, 38, 2.6], [24, 36, 1.8], [34, 40, 1.4], [48, 38, 1.5]],
    lines: [[0, 1], [1, 2], [2, 3], [3, 4], [4, 5], [5, 6], [6, 7], [7, 8], [8, 1]],
  },
  // Sadalsuud, Sadalmelik, the Water Jar, the stream down to Skat
  "bao-binh": {
    stars: [[88, 64, 1.6], [70, 44, 2.4], [52, 34, 2.4], [42, 30, 1.6], [36, 36, 1.6], [30, 26, 1.5], [48, 52, 1.6], [40, 66, 1.8],
      [46, 88, 2.2], [26, 72, 1.5], [16, 82, 1.5]],
    lines: [[0, 1], [1, 2], [2, 3], [3, 4], [4, 5], [2, 6], [6, 7], [7, 8], [7, 9], [9, 10]],
  },
  // Alrescha at the knot, the western fish's Circlet, the northern fish up to τ/υ
  "song-ngu": {
    stars: [[14, 80, 2.4], [28, 72, 1.5], [42, 66, 1.5], [56, 62, 1.5], [68, 58, 1.6], [78, 60, 1.6], [90, 54, 1.6], [92, 42, 1.8],
      [82, 38, 1.5], [76, 48, 1.5], [22, 58, 1.4], [30, 40, 1.5], [36, 24, 1.8], [44, 8, 1.6], [52, 16, 1.5]],
    lines: [[0, 1], [1, 2], [2, 3], [3, 4], [4, 5], [5, 6], [6, 7], [7, 8], [8, 9], [9, 5], [0, 10], [10, 11], [11, 12], [12, 13], [13, 14]],
  },
};
