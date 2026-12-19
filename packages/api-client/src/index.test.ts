import { describe, expect, expectTypeOf, it } from "vitest";
import { createApiClient, type components } from "./index";

describe("createApiClient", () => {
  it("returns typed data from the store meta endpoint", async () => {
    const fetchStub: typeof fetch = async () =>
      new Response(JSON.stringify({ name: "x", currency: "BRL" }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });

    const { data } = await createApiClient("http://test", { fetch: fetchStub }).GET("/api/store/meta");

    expect(data?.name).toBe("x");
    expectTypeOf(data).toEqualTypeOf<components["schemas"]["StoreMetaResponse"] | undefined>();
  });

  it("rejects an empty base URL", () => {
    expect(() => createApiClient("")).toThrow(/absolute URL/);
  });

  it("rejects a relative base URL", () => {
    expect(() => createApiClient("/api")).toThrow(/absolute URL/);
  });
});
