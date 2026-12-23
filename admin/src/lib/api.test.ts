import { describe, expect, it, vi } from "vitest";
import { getApi, SESSION_EXPIRED_EVENT } from "./api";

describe("getApi", () => {
  it("usesWindowLocationOriginAsBaseUrl", async () => {
    const fetchStub = vi.fn(async () => Response.json({ name: "Loja", currency: "BRL" }));

    await getApi({ fetch: fetchStub }).GET("/api/store/meta");

    const request = fetchStub.mock.calls[0] as unknown as [Request];
    expect(request[0].url).toBe(`${window.location.origin}/api/store/meta`);
  });

  it("sendsCsrfHeaderOnNonGetRequests", async () => {
    document.cookie = "XSRF-TOKEN=abc";
    const fetchStub = vi.fn(async () => Response.json({}));
    const api = getApi({ fetch: fetchStub });

    await api.POST("/api/admin/auth/logout");
    await api.GET("/api/admin/auth/session");

    const [[postRequest], [getRequest]] = fetchStub.mock.calls as unknown as [[Request], [Request]];
    expect(postRequest.headers.get("X-XSRF-TOKEN")).toBe("abc");
    expect(getRequest.headers.has("X-XSRF-TOKEN")).toBe(false);
    document.cookie = "XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT";
  });

  it("dispatchesSessionExpiredOnAdmin401ExceptLogin", async () => {
    const listener = vi.fn();
    window.addEventListener(SESSION_EXPIRED_EVENT, listener);
    const fetchStub = vi.fn(async () => Response.json({}, { status: 401 }));
    const api = getApi({ fetch: fetchStub });

    await api.POST("/api/admin/auth/login", { body: { email: "a@b.c", password: "x" } });
    expect(listener).not.toHaveBeenCalled();

    await api.POST("/api/admin/auth/logout");
    expect(listener).toHaveBeenCalledTimes(1);

    window.removeEventListener(SESSION_EXPIRED_EVENT, listener);
  });
});
