import "@/lib/site";
import { NextResponse } from "next/server";
import { coreConfig } from "@platform/web-core/config";
import { problem } from "@platform/web-core/route";
import { assertSameOrigin, ForbiddenOrigin } from "@platform/web-core/sameOrigin";
import { isLocale, url } from "@/i18n/locales";

export async function POST(request: Request, { params }: { params: Promise<{ locale: string }> }) {
  try {
    assertSameOrigin(request);
  } catch (e) {
    if (e instanceof ForbiddenOrigin) return problem(403, "origin");
    throw e;
  }
  const { locale } = await params;
  if (!isLocale(locale)) return problem(404, "route_not_found");

  const config = coreConfig();
  const response = NextResponse.redirect(new URL(url(locale), config.webOrigin), 303);
  response.headers.set("Cache-Control", "private, no-store");
  response.cookies.set("NEXT_LOCALE", locale, {
    path: "/", httpOnly: true, sameSite: "lax", secure: config.cookieSecure, maxAge: 31_536_000,
  });
  return response;
}
