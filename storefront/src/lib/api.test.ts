import { createApiClient } from "@open-commerce/api-client";
import { afterEach, describe, expect, it, vi } from "vitest";
import { getServerApi } from "./api";

vi.mock("@open-commerce/api-client", () => ({
  createApiClient: vi.fn(() => ({})),
}));

describe("getServerApi", () => {
  afterEach(() => {
    vi.unstubAllEnvs();
    vi.clearAllMocks();
  });

  it("targets API_INTERNAL_URL when set", () => {
    vi.stubEnv("API_INTERNAL_URL", "http://backend:8080");

    getServerApi();

    expect(createApiClient).toHaveBeenCalledWith("http://backend:8080");
  });

  it("falls back to http://localhost:8080 when API_INTERNAL_URL is not set", () => {
    vi.stubEnv("API_INTERNAL_URL", undefined);

    getServerApi();

    expect(createApiClient).toHaveBeenCalledWith("http://localhost:8080");
  });
});
