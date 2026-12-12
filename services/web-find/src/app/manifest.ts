import type { MetadataRoute } from "next";
import { appName } from "@/lib/site";

export const dynamic = "force-dynamic";

/** Served at /manifest.webmanifest; the name follows NEXT_PUBLIC_APP_NAME. */
export default function manifest(): MetadataRoute.Manifest {
  const name = appName();
  return {
    name, short_name: name, lang: "vi", start_url: "/", scope: "/", display: "standalone",
    background_color: "#f7f5f0", theme_color: "#1f6f5c",
    icons: [
      { src: "/icons/icon-192.png", sizes: "192x192", type: "image/png" },
      { src: "/icons/icon-512.png", sizes: "512x512", type: "image/png" },
      { src: "/icons/icon-512.png", sizes: "512x512", type: "image/png", purpose: "maskable" },
    ],
  };
}
