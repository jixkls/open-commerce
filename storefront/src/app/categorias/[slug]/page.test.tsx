import { createApiClient } from "@open-commerce/api-client";
import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import CategoryPage, { generateMetadata } from "./page";

const fetchStub = vi.fn<typeof fetch>();
const notFoundMock = vi.fn(() => {
  throw new Error("NEXT_NOT_FOUND");
});

vi.mock("../../../lib/api", () => ({
  getServerApi: () => createApiClient("http://test", { fetch: fetchStub }),
}));

vi.mock("next/navigation", () => ({
  notFound: () => notFoundMock(),
}));

function requestUrl(input: Parameters<typeof fetch>[0]): string {
  if (typeof input === "string") return input;
  if (input instanceof URL) return input.toString();
  return input.url;
}

describe("Category page", () => {
  beforeEach(() => {
    fetchStub.mockReset();
    notFoundMock.mockClear();
  });

  it("renders breadcrumbs, subcategories, toolbar, products, pagination and JSON-LD", async () => {
    fetchStub.mockImplementation(async (input) => {
      const url = requestUrl(input);
      if (url.endsWith("/api/store/categories/roupas")) {
        return Response.json({
          id: "cat-1",
          name: "Roupas",
          slug: "roupas",
          seoTitle: "Roupas SEO",
          seoDescription: "Todas as roupas",
          breadcrumbs: [{ id: "cat-1", name: "Roupas", slug: "roupas" }],
          children: [
            { id: "cat-2", name: "Camisetas", slug: "camisetas", children: [] },
          ],
        });
      }
      if (url.includes("/api/store/products")) {
        expect(url).toContain("category=roupas");
        expect(url).toContain("page=1");
        expect(url).toContain("sort=PRICE_ASC");
        return Response.json({
          items: [
            {
              id: "prod-1",
              name: "Jaqueta Jeans",
              slug: "jaqueta-jeans",
              mainCategory: { id: "cat-1", name: "Roupas", slug: "roupas" },
              primaryImage: null,
              minPrice: 199.9,
              maxPrice: 199.9,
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

    const { container } = render(
      await CategoryPage({
        params: Promise.resolve({ slug: "roupas" }),
        searchParams: Promise.resolve({ page: "2", sort: "PRICE_ASC" }),
      }),
    );

    expect(
      screen.getByRole("heading", { level: 1, name: "Roupas" }),
    ).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Camisetas" })).toHaveAttribute(
      "href",
      "/categorias/camisetas",
    );
    expect(screen.getByText("Jaqueta Jeans")).toBeInTheDocument();
    expect(screen.getByText("13 produtos")).toBeInTheDocument();
    expect(container.querySelector('script[type="application/ld+json"]')).not.toBeNull();
  });

  it("calls notFound when the category returns 404", async () => {
    fetchStub.mockResolvedValue(new Response("not found", { status: 404 }));

    await expect(
      CategoryPage({
        params: Promise.resolve({ slug: "inexistente" }),
        searchParams: Promise.resolve({}),
      }),
    ).rejects.toThrow("NEXT_NOT_FOUND");
    expect(notFoundMock).toHaveBeenCalledOnce();
  });

  it("returns empty metadata on 404 and SEO metadata when found", async () => {
    fetchStub.mockResolvedValueOnce(new Response("not found", { status: 404 }));
    expect(
      await generateMetadata({ params: Promise.resolve({ slug: "inexistente" }) }),
    ).toEqual({});

    fetchStub.mockResolvedValueOnce(
      Response.json({
        id: "cat-1",
        name: "Roupas",
        slug: "roupas",
        seoTitle: "Roupas SEO",
        seoDescription: "Moda casual",
        breadcrumbs: [],
        children: [],
      }),
    );
    const meta = await generateMetadata({
      params: Promise.resolve({ slug: "roupas" }),
    });
    expect(meta.title).toBe("Roupas SEO");
    expect(meta.description).toBe("Moda casual");
    expect(meta.alternates?.canonical).toBe("http://localhost:3000/categorias/roupas");
  });
});
