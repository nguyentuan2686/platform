import { findPlaces } from "@/lib/places";
import { isLocale } from "@/i18n/locales";

export async function GET(request: Request) {
  const query = new URL(request.url).searchParams;
  const locale = query.get("lang") ?? "vi";
  try {
    return Response.json(await findPlaces(query.get("q") ?? "", isLocale(locale) ? locale : "vi"));
  } catch {
    console.warn("Astrology place data unavailable");
    return Response.json({ reason: "dependency_unavailable" }, { status: 503 });
  }
}
