import { afterEach, describe, expect, it, vi } from "vitest";
import robots from "./robots";

describe("robots route", () => {
  afterEach(() => {
    vi.unstubAllEnvs();
  });

  it("uses SITE_URL for the sitemap location", () => {
    vi.stubEnv("SITE_URL", "https://loja.example/");

    expect(robots()).toEqual({
      rules: [
        {
          userAgent: "*",
          allow: "/",
          disallow: ["/api/"],
        },
      ],
      sitemap: "https://loja.example/sitemap.xml",
    });
  });

  it("falls back to http://localhost:3000 when SITE_URL is not set", () => {
    vi.stubEnv("SITE_URL", undefined);
    vi.stubEnv("NEXT_PUBLIC_SITE_URL", undefined);

    expect(robots().sitemap).toBe("http://localhost:3000/sitemap.xml");
  });
});
