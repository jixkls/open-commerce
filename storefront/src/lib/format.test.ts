import { describe, expect, it } from "vitest";
import {
  buildCatalogHref,
  buildCatalogSearchParams,
  formatBrl,
  formatPriceRange,
  parseCatalogSearchParams,
} from "./format";

function normalizeSpaces(value: string): string {
  return value.replace(/\s+/g, " ").trim();
}

describe("format helpers", () => {
  it("formats BRL prices and price ranges", () => {
    expect(normalizeSpaces(formatBrl(199.9))).toBe("R$ 199,90");
    expect(normalizeSpaces(formatPriceRange(50, 50))).toBe("R$ 50,00");
    expect(normalizeSpaces(formatPriceRange(50, 89.9))).toBe("A partir de R$ 50,00");
  });

  it("parses valid catalog search params including arrays and comma decimals", () => {
    expect(
      parseCatalogSearchParams({
        category: [" camisetas ", "calcas"],
        search: "  algodao  ",
        minPrice: "10,50",
        maxPrice: "99.90",
        inStock: "true",
        sort: "PRICE_ASC",
        page: "3",
      }),
    ).toEqual({
      category: "camisetas",
      search: "algodao",
      minPrice: 10.5,
      maxPrice: 99.9,
      inStock: true,
      sort: "PRICE_ASC",
      page: 3,
    });
  });

  it("ignores invalid, blank, and negative values and clamps page to 1", () => {
    expect(
      parseCatalogSearchParams({
        category: "   ",
        search: "",
        minPrice: "-5",
        maxPrice: "abc",
        inStock: "false",
        sort: "INVALID",
        page: "0",
      }),
    ).toEqual({
      sort: "NEWEST",
      page: 1,
    });

    expect(parseCatalogSearchParams({ page: "-2" }).page).toBe(1);
    expect(parseCatalogSearchParams({ inStock: "1" }).inStock).toBe(true);
  });

  it("omits default and empty values when building catalog query strings and hrefs", () => {
    expect(
      buildCatalogSearchParams({
        category: "   ",
        search: "",
        inStock: false,
        sort: "NEWEST",
        page: 1,
      }).toString(),
    ).toBe("");

    expect(buildCatalogHref("/busca", { sort: "NEWEST", page: 1 })).toBe("/busca");
    expect(
      buildCatalogHref("/busca", {
        category: "camisetas",
        search: "preta",
        minPrice: 20,
        maxPrice: 150,
        inStock: true,
        sort: "PRICE_DESC",
        page: 2,
      }),
    ).toBe(
      "/busca?category=camisetas&search=preta&minPrice=20&maxPrice=150&inStock=true&sort=PRICE_DESC&page=2",
    );
  });
});
