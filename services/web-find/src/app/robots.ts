import type { MetadataRoute } from "next";
import { findOrigin } from "@/lib/origin";

export const dynamic = "force-dynamic";

export default function robots(): MetadataRoute.Robots {
  if (process.env.FIND_PUBLIC_INDEX !== "1") return { rules: { userAgent: "*", disallow: "/" } };
  return { rules: { userAgent: "*", allow: "/", disallow: ["/api/", "/health/", "/ho-so", "/login/", "/account/", "/dang-nhap", "/dang-ky"] },
    host: findOrigin() };
}
