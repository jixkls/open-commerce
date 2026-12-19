import { describe, expect, it, vi } from "vitest";
import { getApi } from "./api";

describe("getApi", () => {
  it("usesWindowLocationOriginAsBaseUrl", async () => {
    const fetchStub = vi.fn(async () => Response.json({ name: "Loja", currency: "BRL" }));

    await getApi({ fetch: fetchStub }).GET("/api/store/meta");

    const request = fetchStub.mock.calls[0] as unknown as [Request];
    expect(request[0].url).toBe(`${window.location.origin}/api/store/meta`);
  });
});
