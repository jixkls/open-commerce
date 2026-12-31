import { describe, expect, it } from "vitest";
import robots from "./robots";

describe("robots route", () => {
  it("allows crawling public pages and disallows /api/ without advertising a missing sitemap", () => {
    const result = robots();

    expect(result).toEqual({
      rules: [
        {
          userAgent: "*",
          allow: "/",
          disallow: ["/api/"],
        },
      ],
    });
    expect(result.sitemap).toBeUndefined();
  });
});
