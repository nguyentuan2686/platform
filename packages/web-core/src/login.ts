import "server-only";
import { svcName, UpstreamError, UpstreamProblem, UpstreamValidation } from "./http";
import type { LoginSession } from "./identity";
import { log } from "./log";
import { mergeGuest } from "./qaMerge";
import type { LoginGuest } from "./session";
import { setSessionCookie } from "./session";
import { site } from "./site";

/**
 * After identity accepted a login: the cookie is replaced by the new account session (no session
 * fixation), then the guest's Q&A history is moved to the account. identity merged its own guest
 * data during verification; the reading service's merge is idempotent, so an upstream failure is logged
 * (ids, upstream and status only) and the login goes on. A bug rethrows.
 */
export async function completeLogin(login: LoginSession, guest: LoginGuest | null): Promise<void> {
  await setSessionCookie(login.session_token, login.expires_at);
  const merge = site().guestMerge;
  if (!guest?.guestId || !merge) return;
  try {
    await mergeGuest(guest.guestId, login.account_id);
  } catch (e) {
    if (!(e instanceof UpstreamError || e instanceof UpstreamProblem || e instanceof UpstreamValidation)) throw e;
    const status = e instanceof UpstreamError ? "unavailable" : e instanceof UpstreamProblem ? String(e.status) : "400";
    log("warn", "qa merge failed", {
      guest_id: guest.guestId,
      account_id: login.account_id,
      upstream: svcName(merge.upstream),
      status,
    });
  }
}
