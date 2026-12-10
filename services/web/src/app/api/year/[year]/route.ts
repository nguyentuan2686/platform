import { reply, upstreamFailure } from "@/lib/qaRoute";
import { readSessionToken } from "@/lib/session";
import { getYearOverview } from "@/lib/year";
import { yearAllowed } from "@/lib/yearOverview";

export const dynamic = "force-dynamic";

const NONE = () => new Response(null, { status: 204, headers: { "cache-control": "no-store" } });

/**
 * The caller's own year (six areas) for the static /vi/tu-vi-2027 page. A read: no CSRF check, no
 * guest created. 204 without a session or a saved chart, so the page keeps its generic grid; only
 * this year and the next one (400 otherwise, never forwarded).
 */
export async function GET(_req: Request, ctx: { params: Promise<{ year: string }> }): Promise<Response> {
  const { year: raw } = await ctx.params;
  const year = /^\d{4}$/.test(raw) ? Number(raw) : NaN;
  if (!yearAllowed(year)) return reply(400, { reason: "invalid", field: "year" });
  const token = await readSessionToken();
  if (!token) return NONE();
  try {
    const overview = await getYearOverview(token, year);
    return overview ? reply(200, overview) : NONE();
  } catch (e) {
    return upstreamFailure(e, "year-overview");
  }
}
