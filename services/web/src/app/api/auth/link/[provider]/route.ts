import { isProvider, startLink } from "@/lib/oauthLogin";
import { notFound } from "@platform/web-core/responses";

export const dynamic = "force-dynamic";

/** "Liên kết Google/Facebook" on the account page: starts a link for the logged-in account. */
export async function POST(req: Request, ctx: { params: Promise<{ provider: string }> }): Promise<Response> {
  const { provider } = await ctx.params;
  if (!isProvider(provider)) return notFound();
  return startLink(req, provider);
}
