import { finishOAuth } from "@/lib/oauthLogin";

export const dynamic = "force-dynamic";

/** Facebook's redirect back (Valid OAuth Redirect URI of the Meta app): login or link. */
export async function GET(req: Request): Promise<Response> {
  return finishOAuth(req, "facebook");
}
