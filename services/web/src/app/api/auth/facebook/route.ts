import { startLogin } from "@/lib/oauthLogin";

export const dynamic = "force-dynamic";

/** Starts Facebook login (the "Tiếp tục với Facebook" form); 404 while FACEBOOK_LOGIN is off. */
export async function POST(req: Request): Promise<Response> {
  return startLogin(req, "facebook");
}
