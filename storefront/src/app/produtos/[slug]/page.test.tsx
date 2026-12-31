import { createApiClient } from "@open-commerce/api-client";
import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import ProductPage, { generateMetadata } from "./page";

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

const sampleProduct = {
  id: "prod-1",
  name: "Camiseta Premium",
  slug: "camiseta-premium",
  descriptionHtml: "<p>Algodão egípcio 100%.</p>",
  seoTitle: "Camiseta Premium SEO",
  seoDescription: "A melhor camiseta",
  mainCategory: { id: "cat-2", name: "Camisetas", slug: "camisetas" },
  breadcrumbs: [
    { id: "cat-1", name: "Roupas", slug: "roupas" },
    { id: "cat-2", name: "Camisetas", slug: "camisetas" },
  ],
  images: [
    {
      id: "img-1",
      urls: {
        thumb: "/media/p/thumb.webp",
        card: "/media/p/card.webp",
        zoom: "/media/p/zoom.webp",
      },
      displayOrder: 0,
      altText: "Frente",
    },
  ],
  variants: [
    {
      id: "var-1",
      sku: "CAM-PREM-M",
      gtin: "7891234567890",
      optionValues: { Tamanho: "M" },
      price: 129.9,
      compareAtPrice: 159.9,
      inStock: true,
    },
  ],
  updatedAt: "2026-12-30T12:00:00Z",
};

describe("Product page", () => {
  beforeEach(() => {
    fetchStub.mockReset();
    notFoundMock.mockClear();
  });

  it("renders gallery, variant selector, breadcrumbs, description and JSON-LD scripts", async () => {
    fetchStub.mockResolvedValue(Response.json(sampleProduct));

    const { container } = render(
      await ProductPage({ params: Promise.resolve({ slug: "camiseta-premium" }) }),
    );

    expect(
      screen.getByRole("heading", { level: 1, name: "Camiseta Premium" }),
    ).toBeInTheDocument();
    expect(screen.getByText("SKU: CAM-PREM-M")).toBeInTheDocument();
    expect(screen.getByText("Algodão egípcio 100%.")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Roupas" })).toHaveAttribute(
      "href",
      "/categorias/roupas",
    );

    const jsonLdScripts = Array.from(
      container.querySelectorAll('script[type="application/ld+json"]'),
    ).map((el) => JSON.parse(el.textContent ?? "{}"));
    expect(jsonLdScripts).toHaveLength(2);
    expect(jsonLdScripts[0]["@type"]).toBe("BreadcrumbList");
    expect(jsonLdScripts[1]["@type"]).toBe("Product");
    expect(jsonLdScripts[1].name).toBe("Camiseta Premium");
  });

  it("calls notFound when the product returns 404", async () => {
    fetchStub.mockResolvedValue(new Response("not found", { status: 404 }));

    await expect(
      ProductPage({ params: Promise.resolve({ slug: "rascunho" }) }),
    ).rejects.toThrow("NEXT_NOT_FOUND");
    expect(notFoundMock).toHaveBeenCalledOnce();
  });

  it("returns empty metadata on 404 and SEO/OpenGraph metadata when found", async () => {
    fetchStub.mockResolvedValueOnce(new Response("not found", { status: 404 }));
    expect(
      await generateMetadata({ params: Promise.resolve({ slug: "rascunho" }) }),
    ).toEqual({});

    fetchStub.mockResolvedValueOnce(Response.json(sampleProduct));
    const meta = await generateMetadata({
      params: Promise.resolve({ slug: "camiseta-premium" }),
    });
    expect(meta.title).toBe("Camiseta Premium SEO");
    expect(meta.description).toBe("A melhor camiseta");
    expect(meta.alternates?.canonical).toBe(
      "http://localhost:3000/produtos/camiseta-premium",
    );
    expect(meta.openGraph?.images).toEqual([
      {
        url: "http://localhost:3000/media/p/zoom.webp",
        alt: "Frente",
      },
    ]);
  });
});
