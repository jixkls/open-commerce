import { createApiClient } from "@open-commerce/api-client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  buildRedirectDestination,
  clearRedirectCache,
  normalizeRequestPathname,
  recordRedirectHit,
  resolveRedirect,
} from "./redirects";

const fetchStub = vi.fn<typeof fetch>();

vi.mock("./api", () => ({
  getServerApi: () => createApiClient("http://api.test", { fetch: fetchStub }),
}));

describe("redirects helper", () => {
  beforeEach(() => {
    vi.resetAllMocks();
    clearRedirectCache();
    delete process.env.REDIRECTS_CACHE_TTL_MS;
  });

  afterEach(() => {
    clearRedirectCache();
    delete process.env.REDIRECTS_CACHE_TTL_MS;
  });

  it("normalizes trailing slashes except root", () => {
    expect(normalizeRequestPathname("/old/")).toBe("/old");
    expect(normalizeRequestPathname("/old")).toBe("/old");
    expect(normalizeRequestPathname("/")).toBe("/");
  });

  it("builds same-origin destination preserving incoming query params", () => {
    const reqUrl = new URL("https://shop.example/old?utm_source=google&ref=1");
    const destination = buildRedirectDestination(reqUrl, "/products/new?ref=target");

    expect(destination?.toString()).toBe("https://shop.example/products/new?ref=target&utm_source=google");
  });

  it("rejects unsafe external target paths", () => {
    const reqUrl = new URL("https://shop.example/old");
    expect(buildRedirectDestination(reqUrl, "//evil.example/x")).toBeNull();
    expect(buildRedirectDestination(reqUrl, "https://evil.example/x")).toBeNull();
    expect(buildRedirectDestination(reqUrl, "/\\evil.example")).toBeNull();
  });

  it("caches redirects within TTL and refreshes after expiration", async () => {
    process.env.REDIRECTS_CACHE_TTL_MS = "1000";
    vi.spyOn(Date, "now").mockReturnValue(1_000);

    fetchStub
      .mockResolvedValueOnce(
        Response.json([{ id: "1", sourcePath: "/old", targetPath: "/v1" }]),
      )
      .mockResolvedValueOnce(
        Response.json([{ id: "1", sourcePath: "/old", targetPath: "/v2" }]),
      );

    expect((await resolveRedirect("/old/", 1_000))?.targetPath).toBe("/v1");
    expect((await resolveRedirect("/old", 1_500))?.targetPath).toBe("/v1");
    expect(fetchStub).toHaveBeenCalledTimes(1);

    vi.spyOn(Date, "now").mockReturnValue(2_500);
    expect((await resolveRedirect("/old", 2_500))?.targetPath).toBe("/v2");
    expect(fetchStub).toHaveBeenCalledTimes(2);
  });

  it("fails open on cold start and retains stale cache when refresh fails", async () => {
    process.env.REDIRECTS_CACHE_TTL_MS = "100";
    vi.spyOn(Date, "now").mockReturnValue(1_000);

    fetchStub.mockRejectedValueOnce(new Error("backend down"));
    expect(await resolveRedirect("/old", 1_000)).toBeUndefined();

    fetchStub.mockResolvedValueOnce(
      Response.json([{ id: "1", sourcePath: "/old", targetPath: "/new" }]),
    );
    expect((await resolveRedirect("/old", 1_050))?.targetPath).toBe("/new");

    fetchStub.mockRejectedValueOnce(new Error("backend down again"));
    expect((await resolveRedirect("/old", 2_000))?.targetPath).toBe("/new");
  });

  it("recordRedirectHit does not throw when the request fails", async () => {
    fetchStub.mockRejectedValueOnce(new Error("network error"));

    expect(() => recordRedirectHit("abc")).not.toThrow();
    await Promise.resolve();
    expect(fetchStub).toHaveBeenCalledTimes(1);
  });
});
