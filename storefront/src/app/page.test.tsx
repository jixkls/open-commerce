import { createApiClient } from "@open-commerce/api-client";
import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import Page, { generateMetadata } from "./page";

const fetchStub = vi.fn<typeof fetch>();

vi.mock("../lib/api", () => ({
  getServerApi: () => createApiClient("http://test", { fetch: fetchStub }),
}));

function requestUrl(input: Parameters<typeof fetch>[0]): string {
  if (typeof input === "string") return input;
  if (input instanceof URL) return input.toString();
  return input.url;
}

describe("Home page", () => {
  beforeEach(() => {
    fetchStub.mockReset();
  });

  it("shows the store name, categories and latest products returned by the API", async () => {
    fetchStub.mockImplementation(async (input) => {
      const url = requestUrl(input);
      if (url.endsWith("/api/store/meta")) {
        return Response.json({ name: "Loja Teste", currency: "BRL" });
      }
      if (url.endsWith("/api/store/categories")) {
        return Response.json([
          { id: "cat-1", name: "Roupas", slug: "roupas", children: [] },
        ]);
      }
      if (url.includes("/api/store/products")) {
        return Response.json({
          items: [
            {
              id: "prod-1",
              name: "Camiseta Básica",
              slug: "camiseta-basica",
              mainCategory: { id: "cat-1", name: "Roupas", slug: "roupas" },
              primaryImage: null,
              minPrice: 79.9,
              maxPrice: 79.9,
              compareAtPrice: null,
              inStock: true,
            },
          ],
          page: 0,
          size: 12,
          totalItems: 1,
          totalPages: 1,
        });
      }
      return new Response("not found", { status: 404 });
    });

    render(await Page());

    expect(
      screen.getByRole("heading", { level: 1, name: "Loja Teste" }),
    ).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Roupas" })).toHaveAttribute(
      "href",
      "/categorias/roupas",
    );
    expect(screen.getByText("Camiseta Básica")).toBeInTheDocument();
  });

  it("generates canonical and Open Graph metadata", async () => {
    fetchStub.mockResolvedValue(
      Response.json({ name: "Loja Teste", currency: "BRL" }),
    );

    const metadata = await generateMetadata();
    expect(metadata.title).toEqual({ absolute: "Loja Teste" });
    expect(metadata.alternates?.canonical).toBe("http://localhost:3000/");
    expect(metadata.openGraph?.title).toBe("Loja Teste");
  });

  it("rejects when the API responds with an error", async () => {
    fetchStub.mockImplementation(async () => new Response("boom", { status: 500 }));

    await expect(Page()).rejects.toThrow(/Failed to load store metadata/);
  });
});
