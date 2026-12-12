import { handle } from "@/lib/bff";

export const dynamic = "force-dynamic";

type Context = { params: Promise<{ route: string[] }> };
async function route(request: Request, context: Context) {
  return handle(request, (await context.params).route);
}
export { route as GET, route as POST, route as PUT, route as DELETE };
