import { afterEach, describe, expect, it, vi } from "vitest";
import type { StoreProductDetail } from "./catalogTypes";
import {
  buildAbsoluteUrl,
  buildBreadcrumbJsonLd,
  buildProductJsonLd,
  getSiteUrl,
  serializeJsonLd,
  stripHtml,
} from "./seo";

function makeProduct(overrides: Partial<StoreProductDetail> = {}): StoreProductDetail {
  return {
    id: "prod-1",
    name: "Camiseta Básica",
    slug: "camiseta-basica",
    descriptionHtml: "<p>Algodão <strong>100%</strong> &amp; confortável.</p>",
    seoTitle: null,
    seoDescription: null,
    mainCategory: { id: "cat-1", name: "Camisetas", slug: "camisetas" },
    breadcrumbs: [{ id: "cat-1", name: "Camisetas", slug: "camisetas" }],
    images: [
      {
        id: "img-1",
        urls: {
          thumb: "/media/products/1/a_thumb.jpg",
          card: "/media/products/1/a_card.jpg",
          zoom: "/media/products/1/a_zoom.jpg",
        },
        displayOrder: 0,
        altText: "Frente",
      },
    ],
    variants: [
      {
        id: "var-1",
        sku: "CAM-BAS-P",
        gtin: "7891234567890",
        optionValues: { Tamanho: "P" },
        price: 79.9,
        compareAtPrice: 99.9,
        inStock: true,
      },
    ],
    updatedAt: "2026-12-30T12:00:00Z",
    ...overrides,
  };
}

describe("seo helpers", () => {
  afterEach(() => {
    vi.unstubAllEnvs();
  });

  it("resolves getSiteUrl from SITE_URL, NEXT_PUBLIC_SITE_URL, or localhost fallback", () => {
    vi.stubEnv("SITE_URL", "https://loja.example///");
    expect(getSiteUrl()).toBe("https://loja.example");

    vi.stubEnv("SITE_URL", undefined);
    vi.stubEnv("NEXT_PUBLIC_SITE_URL", "https://public.example/");
    expect(getSiteUrl()).toBe("https://public.example");

    vi.stubEnv("NEXT_PUBLIC_SITE_URL", undefined);
    expect(getSiteUrl()).toBe("http://localhost:3000");
  });

  it("builds absolute URLs for relative paths and preserves already absolute URLs", () => {
    expect(buildAbsoluteUrl("/produtos/teste", "https://loja.example/")).toBe(
      "https://loja.example/produtos/teste",
    );
    expect(buildAbsoluteUrl("produtos/teste", "https://loja.example")).toBe(
      "https://loja.example/produtos/teste",
    );
    expect(buildAbsoluteUrl("https://cdn.example/img.jpg", "https://loja.example")).toBe(
      "https://cdn.example/img.jpg",
    );
  });

  it("strips HTML tags, removes scripts, decodes entities, and truncates at word boundary", () => {
    expect(
      stripHtml("<script>alert(1)</script><p>Camiseta &amp; Calça&nbsp;<b>Premium</b></p>"),
    ).toBe("Camiseta & Calça Premium");
    expect(stripHtml("<p>Uma descrição bem longa para testar truncamento</p>", 20)).toBe(
      "Uma descrição bem…",
    );
    expect(stripHtml(null)).toBe("");
  });

  it("escapes < characters when serializing JSON-LD", () => {
    const serialized = serializeJsonLd({ name: "</script><script>alert(1)</script>" });
    expect(serialized).not.toContain("<");
    expect(serialized).toContain("\\u003c/script>");
  });

  it("builds BreadcrumbList JSON-LD with 1-based positions and absolute URLs", () => {
    expect(
      buildBreadcrumbJsonLd(
        [
          { name: "Início", path: "/" },
          { name: "Camisetas", path: "/categorias/camisetas" },
        ],
        "https://loja.example",
      ),
    ).toEqual({
      "@context": "https://schema.org",
      "@type": "BreadcrumbList",
      itemListElement: [
        {
          "@type": "ListItem",
          position: 1,
          name: "Início",
          item: "https://loja.example/",
        },
        {
          "@type": "ListItem",
          position: 2,
          name: "Camisetas",
          item: "https://loja.example/categorias/camisetas",
        },
      ],
    });
  });

  it("builds Product JSON-LD with Offer for a single variant and omits aggregateRating when absent", () => {
    const jsonLd = buildProductJsonLd(makeProduct(), {
      siteUrl: "https://loja.example",
    });

    expect(jsonLd).toEqual({
      "@context": "https://schema.org",
      "@type": "Product",
      name: "Camiseta Básica",
      url: "https://loja.example/produtos/camiseta-basica",
      description: "Algodão 100% & confortável.",
      image: ["https://loja.example/media/products/1/a_zoom.jpg"],
      sku: "CAM-BAS-P",
      gtin: "7891234567890",
      offers: {
        "@type": "Offer",
        priceCurrency: "BRL",
        price: "79.90",
        availability: "https://schema.org/InStock",
        url: "https://loja.example/produtos/camiseta-basica",
        sku: "CAM-BAS-P",
        gtin: "7891234567890",
      },
    });
    expect(jsonLd).not.toHaveProperty("aggregateRating");
  });

  it("builds Product JSON-LD with AggregateOffer, OutOfStock availability, and optional aggregateRating", () => {
    const product = makeProduct({
      seoDescription: "Resumo SEO",
      variants: [
        {
          id: "var-1",
          sku: "CAM-P",
          optionValues: { Tamanho: "P" },
          price: 59.9,
          inStock: false,
        },
        {
          id: "var-2",
          sku: "CAM-G",
          optionValues: { Tamanho: "G" },
          price: 89.9,
          inStock: true,
        },
      ],
    });

    const withoutReviews = buildProductJsonLd(product, {
      siteUrl: "https://loja.example",
      aggregateRating: { ratingValue: 5, reviewCount: 0 },
    });
    expect(withoutReviews).not.toHaveProperty("aggregateRating");

    const withReviews = buildProductJsonLd(product, {
      siteUrl: "https://loja.example",
      aggregateRating: { ratingValue: 4.8, reviewCount: 12 },
    });
    expect(withReviews.description).toBe("Resumo SEO");
    expect(withReviews.offers).toEqual({
      "@type": "AggregateOffer",
      priceCurrency: "BRL",
      lowPrice: "59.90",
      highPrice: "89.90",
      offerCount: 2,
      offers: [
        {
          "@type": "Offer",
          priceCurrency: "BRL",
          price: "59.90",
          availability: "https://schema.org/OutOfStock",
          url: "https://loja.example/produtos/camiseta-basica",
          sku: "CAM-P",
        },
        {
          "@type": "Offer",
          priceCurrency: "BRL",
          price: "89.90",
          availability: "https://schema.org/InStock",
          url: "https://loja.example/produtos/camiseta-basica",
          sku: "CAM-G",
        },
      ],
    });
    expect(withReviews.aggregateRating).toEqual({
      "@type": "AggregateRating",
      ratingValue: 4.8,
      reviewCount: 12,
    });
  });
});
