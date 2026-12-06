import { NextResponse } from "next/server";
import { isLocale, url } from "@/i18n/locales";
import { astroOrigin, sameOrigin } from "@/lib/astro-auth";
import { problem } from "@/lib/upstreams";

export async function POST(request: Request, { params }: { params: Promise<{ locale: string }> }) {
  if (!sameOrigin(request)) return problem(403, "origin");
  const { locale } = await params;
  if (!isLocale(locale)) return problem(404, "route_not_found");

  const response = NextResponse.redirect(new URL(url(locale), astroOrigin()), 303);
  response.headers.set("Cache-Control", "private, no-store");
  response.cookies.set("NEXT_LOCALE", locale, {
    path: "/", httpOnly: true, sameSite: "lax", secure: process.env.COOKIE_SECURE !== "0", maxAge: 31_536_000,
  });
  return response;
}
