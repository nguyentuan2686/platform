import "server-only";
import { notFound } from "next/navigation";
import { cfg } from "@/lib/config";
import { getViewer } from "@/lib/session";

/**
 * The admin pages and actions call this first: an account that is admin (ADMIN_ACCOUNT_IDS, or identity's own admin
 * list), with ADMIN_API_TOKEN set. Everyone else gets 404 (not 403), so the pages are not discoverable.
 */
export async function requireAdmin(): Promise<{ accountId: string }> {
  const viewer = await getViewer();
  if (viewer.kind !== "account" || !viewer.isAdmin || !cfg().adminToken) notFound();
  return { accountId: viewer.accountId };
}
