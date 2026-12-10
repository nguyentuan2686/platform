import "server-only";
import { callJson } from "./http";
import { site } from "./site";

export type MergeResult = { moved: number };

/**
 * Moves a guest's history (Q&A) to the account it just logged into, at the site's `guestMerge` upstream path
 * (internal token only; idempotent). A site without `guestMerge` has nothing to move.
 */
export function mergeGuest(guestId: string, accountId: string): Promise<MergeResult> {
  const m = site().guestMerge;
  if (!m) return Promise.resolve({ moved: 0 });
  return callJson<MergeResult>(m.upstream, m.path, {
    method: "POST",
    body: { guest_id: guestId, account_id: accountId },
  });
}
