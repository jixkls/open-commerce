import { createApiClient } from "@open-commerce/api-client";
import { NextRequest } from "next/server";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { clearRedirectCache } from "./lib/redirects";
import { config, proxy } from "./proxy";

const fetchStub = vi.fn<typeof fetch>();

vi.mock("./lib/api", () => ({
  getServerApi: () => createApiClient("http://api.test", { fetch: fetchStub }),
}));

describe("storefront proxy", () => {
  beforeEach(() => {
    vi.resetAllMocks();
    clearRedirectCache();
  });

  it("returns 301 with preserved query params and triggers hit asynchronously", async () => {
    const id = "11111111-1111-7111-8111-111111111111";
    const neverResolvingHit = new Promise<Response>(() => {});

    fetchStub.mockImplementation(async (input) => {
      const request = input as Request;
      const url = new URL(request.url);
      if (request.method === "GET" && url.pathname === "/api/store/redirects") {
        return Response.json([{ id, sourcePath: "/legacy-item", targetPath: "/products/item" }]);
      }
      if (request.method === "POST" && url.pathname === `/api/store/redirects/${id}/hit`) {
        return neverResolvingHit;
      }
      return new Response(null, { status: 404 });
    });

    const response = await proxy(
      new NextRequest("https://shop.example/legacy-item/?utm_source=google"),
    );

    expect(response.status).toBe(301);
    expect(response.headers.get("location")).toBe(
      "https://shop.example/products/item?utm_source=google",
    );
    expect(fetchStub).toHaveBeenCalledTimes(2);
  });

  it("passes through non-matching paths and non-GET/HEAD methods", async () => {
    fetchStub.mockResolvedValue(Response.json([]));

    const miss = await proxy(new NextRequest("https://shop.example/catalog"));
    expect(miss.status).toBe(200);
    expect(miss.headers.get("x-middleware-next")).toBe("1");

    const post = await proxy(
      new NextRequest("https://shop.example/legacy-item", { method: "POST" }),
    );
    expect(post.status).toBe(200);
    expect(post.headers.get("x-middleware-next")).toBe("1");
    expect(fetchStub).toHaveBeenCalledTimes(1);
  });

  it("passes through when backend ignores redirect safety rule", async () => {
    fetchStub.mockResolvedValue(
      Response.json([{ id: "1", sourcePath: "/bad", targetPath: "//evil.example/x" }]),
    );

    const response = await proxy(new NextRequest("https://shop.example/bad"));
    expect(response.status).toBe(200);
    expect(response.headers.get("x-middleware-next")).toBe("1");
  });

  it("excludes media, robots.txt, and sitemap.xml from the proxy matcher", () => {
    const matcherPattern = new RegExp(`^${config.matcher[0]}$`);

    expect(matcherPattern.test("/media/products/1/cover_card.jpg")).toBe(false);
    expect(matcherPattern.test("/robots.txt")).toBe(false);
    expect(matcherPattern.test("/sitemap.xml")).toBe(false);
    expect(matcherPattern.test("/legacy-item")).toBe(true);
    expect(matcherPattern.test("/categorias/camisetas")).toBe(true);
  });
});
