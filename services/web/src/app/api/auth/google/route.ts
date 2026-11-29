import { startLogin } from "@/lib/oauthLogin";

export const dynamic = "force-dynamic";

/** Starts Google login (the "Tiếp tục với Google" form); see lib/oauthLogin. */
export async function POST(req: Request): Promise<Response> {
  return startLogin(req, "google");
}
