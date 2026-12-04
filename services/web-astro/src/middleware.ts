import { NextResponse, type NextRequest } from "next/server";
import { preferredLocale } from "./i18n/locales";

export function middleware(request: NextRequest) {
  const locale = preferredLocale({
    cookie: request.cookies.get("NEXT_LOCALE")?.value,
    country: request.headers.get("cf-ipcountry"),
    accept: request.headers.get("accept-language"),
    crawler: /bot|crawler|spider|slurp/i.test(request.headers.get("user-agent") ?? ""),
  });
  const destination = request.nextUrl.clone();
  destination.pathname = "/" + locale;
  const response = NextResponse.redirect(destination, 307);
  response.headers.set("Vary", "Cookie, Accept-Language, CF-IPCountry, User-Agent");
  response.headers.set("Cache-Control", "private, no-store");
  return response;
}

export const config = { matcher: "/" };
