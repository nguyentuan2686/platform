import "server-only";
import { callJson, UpstreamProblem } from "@/lib/http";
import type { YearOverview } from "@/lib/yearOverview";

/** The caller's computed year (six areas, GET /tuvi/year/{year}); null when they have no saved chart. */
export async function getYearOverview(bearer: string, year: number): Promise<YearOverview | null> {
  try {
    return await callJson<YearOverview>("reading", `/tuvi/year/${year}`, { bearer });
  } catch (e) {
    if (e instanceof UpstreamProblem && e.status === 409 && e.reason === "no_profile") return null;
    throw e;
  }
}
