import { createApiClient } from "@open-commerce/api-client";
import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import SearchPage, { generateMetadata } from "./page";

const fetchStub = vi.fn<typeof fetch>();

vi.mock("../../lib/api", () => ({
  getServerApi: () => createApiClient("http://test", { fetch: fetchStub }),
}));

function requestUrl(input: Parameters<typeof fetch>[0]): string {
  if (typeof input === "string") return input;
  if (input instanceof URL) return input.toString();
  return input.url;
}

describe("Search page", () => {
  beforeEach(() => {
    fetchStub.mockReset();
  });

  it("forwards combined filters and converts 1-based page to 0-based API query", async () => {
    let capturedProductsUrl = "";
    fetchStub.mockImplementation(async (input) => {
      const url = requestUrl(input);
      if (url.endsWith("/api/store/categories")) {
        return Response.json([
          { id: "cat-1", name: "Roupas", slug: "roupas", children: [] },
        ]);
      }
      if (url.includes("/api/store/products")) {
        capturedProductsUrl = url;
        return Response.json({
          items: [
            {
              id: "prod-1",
              name: "Camiseta Azul",
              slug: "camiseta-azul",
              mainCategory: { id: "cat-1", name: "Roupas", slug: "roupas" },
              primaryImage: null,
              minPrice: 89.9,
              maxPrice: 89.9,
              compareAtPrice: null,
              inStock: true,
            },
          ],
          page: 1,
          size: 12,
          totalItems: 13,
          totalPages: 2,
        });
      }
      return new Response("not found", { status: 404 });
    });

    render(
      await SearchPage({
        searchParams: Promise.resolve({
          category: "roupas",
          search: "azul",
          minPrice: "50",
          maxPrice: "150",
          inStock: "true",
          sort: "PRICE_DESC",
          page: "2",
        }),
      }),
    );

    const parsed = new URL(capturedProductsUrl);
    expect(parsed.searchParams.get("category")).toBe("roupas");
    expect(parsed.searchParams.get("search")).toBe("azul");
    expect(parsed.searchParams.get("minPrice")).toBe("50");
    expect(parsed.searchParams.get("maxPrice")).toBe("150");
    expect(parsed.searchParams.get("inStock")).toBe("true");
    expect(parsed.searchParams.get("sort")).toBe("PRICE_DESC");
    expect(parsed.searchParams.get("page")).toBe("1");

    expect(
      screen.getByRole("heading", { level: 1, name: 'Resultados para "azul"' }),
    ).toBeInTheDocument();
    expect(screen.getByText("Camiseta Azul")).toBeInTheDocument();
    expect(screen.getByLabelText("Categoria")).toBeInTheDocument();
  });

  it("renders empty state and catalog metadata", async () => {
    fetchStub.mockImplementation(async (input) => {
      const url = requestUrl(input);
      if (url.endsWith("/api/store/categories")) {
        return Response.json([]);
      }
      return Response.json({
        items: [],
        page: 0,
        size: 12,
        totalItems: 0,
        totalPages: 0,
      });
    });

    render(await SearchPage({ searchParams: Promise.resolve({}) }));

    expect(
      screen.getByRole("heading", { level: 1, name: "Catálogo" }),
    ).toBeInTheDocument();
    expect(screen.getAllByText("Nenhum produto encontrado").length).toBeGreaterThan(0);

    const meta = await generateMetadata({
      searchParams: Promise.resolve({ search: "camiseta" }),
    });
    expect(meta.title).toBe("Busca: camiseta");
    expect(meta.alternates?.canonical).toBe("http://localhost:3000/busca");
  });
});
