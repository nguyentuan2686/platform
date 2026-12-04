import { NextResponse, type NextRequest } from "next/server";
import { isLocale, preferredLocale } from "./i18n/locales";

export function middleware(request: NextRequest) {
  const explicit = request.nextUrl.pathname.slice(1);
  if (explicit) {
    const response = NextResponse.next();
    if (isLocale(explicit) && request.cookies.get("NEXT_LOCALE")?.value !== explicit) {
      response.cookies.set("NEXT_LOCALE", explicit, { path: "/", sameSite: "lax",
        secure: process.env.COOKIE_SECURE !== "0", maxAge: 31_536_000 });
    }
    return response;
  }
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

export const config = { matcher: ["/", "/:locale(vi|en|zh-Hant)"] };
