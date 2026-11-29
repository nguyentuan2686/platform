import { finishOAuth } from "@/lib/oauthLogin";

export const dynamic = "force-dynamic";

/** Google's redirect back: a login, or a link started from the account page (lib/oauthLogin). */
export async function GET(req: Request): Promise<Response> {
  return finishOAuth(req, "google");
}
