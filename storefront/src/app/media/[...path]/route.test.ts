import { NextRequest } from "next/server";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { GET, HEAD } from "./route";

describe("media proxy route handler", () => {
  const fetchSpy = vi.fn<typeof fetch>();

  beforeEach(() => {
    fetchSpy.mockReset();
    vi.stubGlobal("fetch", fetchSpy);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.unstubAllEnvs();
  });

  it("proxies media using API_INTERNAL_URL at runtime and forwards headers and body", async () => {
    vi.stubEnv("API_INTERNAL_URL", "http://backend:8080/");
    fetchSpy.mockResolvedValue(
      new Response("webp-bytes", {
        status: 200,
        headers: {
          "content-type": "image/webp",
          "cache-control": "public, max-age=31536000, immutable",
          etag: '"abc123"',
          "x-internal-debug": "should-not-leak",
        },
      }),
    );

    const response = await GET(
      new NextRequest("http://localhost:3000/media/products/1/cover_card.webp"),
      { params: Promise.resolve({ path: ["products", "1", "cover_card.webp"] }) },
    );

    expect(fetchSpy).toHaveBeenCalledWith(
      "http://backend:8080/media/products/1/cover_card.webp",
      { method: "GET", redirect: "manual" },
    );
    expect(response.status).toBe(200);
    expect(response.headers.get("content-type")).toBe("image/webp");
    expect(response.headers.get("cache-control")).toBe(
      "public, max-age=31536000, immutable",
    );
    expect(response.headers.get("etag")).toBe('"abc123"');
    expect(response.headers.get("x-internal-debug")).toBeNull();
    expect(await response.text()).toBe("webp-bytes");
  });

  it("falls back to http://localhost:8080 when API_INTERNAL_URL is not set", async () => {
    vi.stubEnv("API_INTERNAL_URL", undefined);
    fetchSpy.mockResolvedValue(new Response(null, { status: 404 }));

    const response = await GET(
      new NextRequest("http://localhost:3000/media/missing.webp"),
      { params: Promise.resolve({ path: ["missing.webp"] }) },
    );

    expect(fetchSpy).toHaveBeenCalledWith(
      "http://localhost:8080/media/missing.webp",
      { method: "GET", redirect: "manual" },
    );
    expect(response.status).toBe(404);
  });

  it("supports HEAD without returning a body", async () => {
    vi.stubEnv("API_INTERNAL_URL", "http://backend:8080");
    fetchSpy.mockResolvedValue(
      new Response(null, {
        status: 200,
        headers: { "content-type": "image/jpeg", "content-length": "42" },
      }),
    );

    const response = await HEAD(
      new NextRequest("http://localhost:3000/media/a.jpg", { method: "HEAD" }),
      { params: Promise.resolve({ path: ["a.jpg"] }) },
    );

    expect(fetchSpy).toHaveBeenCalledWith("http://backend:8080/media/a.jpg", {
      method: "HEAD",
      redirect: "manual",
    });
    expect(response.status).toBe(200);
    expect(response.headers.get("content-type")).toBe("image/jpeg");
    expect(response.body).toBeNull();
  });

  it("returns 502 when the upstream fetch throws", async () => {
    vi.stubEnv("API_INTERNAL_URL", "http://backend:8080");
    fetchSpy.mockRejectedValue(new Error("ECONNREFUSED"));

    const response = await GET(
      new NextRequest("http://localhost:3000/media/a.jpg"),
      { params: Promise.resolve({ path: ["a.jpg"] }) },
    );

    expect(response.status).toBe(502);
  });

  it.each([
    [[".."]],
    [["products", "..", "secret"]],
    [["%2e%2e"]],
    [["products", "a\\b"]],
    [["products", "a/b"]],
    [["products", ""]],
    [[]],
  ])("rejects unsafe media path %j with 400 without calling fetch", async (segments) => {
    const response = await GET(
      new NextRequest("http://localhost:3000/media/invalid"),
      { params: Promise.resolve({ path: segments }) },
    );

    expect(response.status).toBe(400);
    expect(fetchSpy).not.toHaveBeenCalled();
  });
});
