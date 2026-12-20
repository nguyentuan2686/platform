import { isUuid } from "@/lib/ids";
import { getReading } from "@/lib/qa";
import { reply, upstreamFailure } from "@/lib/qaRoute";
import { readSessionToken } from "@/lib/session";
import { UpstreamProblem } from "@/lib/upstream";

export const dynamic = "force-dynamic";

/**
 * The live status of one of the visitor's readings (polled by ReadingStatusPoller). reading-tuvi
 * scopes the read by the session, so another subject's reading answers 404. Only the status and
 * the follow-ups left leave, plus whose chart a relative's reading was read on (Tên gọi and
 * relation, for "Luận theo lá số của …"): never the question or the answer.
 */
export async function GET(_req: Request, ctx: { params: Promise<{ id: string }> }): Promise<Response> {
  const { id } = await ctx.params;
  const token = await readSessionToken();
  if (!token) return reply(401, { reason: "unauthenticated" });
  if (!isUuid(id)) return reply(404, { reason: "not_found" });
  try {
    const r = await getReading(token, id);
    const relative = r.relative ? { label: r.relative.label, relation: r.relative.relation } : null;
    return reply(200, { status: r.status, follow_ups_left: r.follow_ups_left, ...(relative ? { relative } : {}) });
  } catch (e) {
    if (e instanceof UpstreamProblem && e.status === 404) return reply(404, { reason: "not_found" });
    // An expired or revoked session: expected while a tab sits open; the poller stops, nothing to log.
    if (e instanceof UpstreamProblem && e.status === 401) return reply(401, { reason: "unauthenticated" });
    return upstreamFailure(e, "qa-status");
  }
}
