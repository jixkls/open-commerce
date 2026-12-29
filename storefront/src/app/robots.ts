import type { MetadataRoute } from "next";
import { buildAbsoluteUrl } from "../lib/seo";

// Resolve SITE_URL at request time instead of baking build-time defaults into the standalone image.
export const dynamic = "force-dynamic";

export default function robots(): MetadataRoute.Robots {
  return {
    rules: [
      {
        userAgent: "*",
        allow: "/",
        disallow: ["/api/"],
      },
    ],
    sitemap: buildAbsoluteUrl("/sitemap.xml"),
  };
}
