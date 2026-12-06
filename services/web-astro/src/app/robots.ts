import type { MetadataRoute } from "next";
export const dynamic = "force-dynamic";
export default function robots(): MetadataRoute.Robots {
  if (process.env.ASTRO_PUBLIC_INDEX !== "1") return { rules: { userAgent: "*", disallow: "/" } };
  const origin = process.env.WEB_ASTRO_ORIGIN ?? "http://localhost:3002";
  return { rules: { userAgent: "*", allow: "/", disallow: ["/api/", "/health/", "/*/tai-khoan", "/*/login/", "/*/account"] },
    sitemap: new URL("/sitemap.xml", origin).href };
}
