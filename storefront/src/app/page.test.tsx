import { createApiClient } from "@open-commerce/api-client";
import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import Page from "./page";

const fetchStub = vi.fn<typeof fetch>();

vi.mock("../lib/api", () => ({
  getServerApi: () => createApiClient("http://test", { fetch: fetchStub }),
}));

describe("Home page", () => {
  it("shows the store name returned by the API", async () => {
    fetchStub.mockResolvedValue(
      Response.json({ name: "Loja Teste", currency: "BRL" }),
    );

    render(await Page());

    expect(
      screen.getByRole("heading", { level: 1, name: "Loja Teste" }),
    ).toBeInTheDocument();
  });

  it("rejects when the API responds with an error", async () => {
    fetchStub.mockResolvedValue(new Response("boom", { status: 500 }));

    await expect(Page()).rejects.toThrow(/Failed to load store metadata/);
  });
});
