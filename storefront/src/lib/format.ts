import type { CatalogQueryState, StoreProductSort } from "./catalogTypes";

const BRL_FORMATTER = new Intl.NumberFormat("pt-BR", {
  style: "currency",
  currency: "BRL",
});

export const STORE_PRODUCT_SORT_OPTIONS: ReadonlyArray<{
  value: StoreProductSort;
  label: string;
}> = [
  { value: "NEWEST", label: "Mais novos" },
  { value: "PRICE_ASC", label: "Menor preço" },
  { value: "PRICE_DESC", label: "Maior preço" },
  { value: "NAME_ASC", label: "Nome (A–Z)" },
];

const VALID_SORTS = new Set<StoreProductSort>(
  STORE_PRODUCT_SORT_OPTIONS.map((option) => option.value),
);

export function formatBrl(amount: number): string {
  return BRL_FORMATTER.format(amount);
}

export function formatPriceRange(minPrice: number, maxPrice: number): string {
  if (maxPrice > minPrice) {
    return `A partir de ${formatBrl(minPrice)}`;
  }
  return formatBrl(minPrice);
}

function firstValue(value: string | string[] | undefined): string | undefined {
  if (Array.isArray(value)) {
    return value[0];
  }
  return value;
}

function parseTrimmedString(value: string | string[] | undefined): string | undefined {
  const raw = firstValue(value);
  if (!raw) {
    return undefined;
  }
  const trimmed = raw.trim();
  return trimmed.length > 0 ? trimmed : undefined;
}

function parseNonNegativePrice(value: string | string[] | undefined): number | undefined {
  const raw = parseTrimmedString(value);
  if (!raw) {
    return undefined;
  }
  const normalized = raw.replace(",", ".");
  if (!/^\d+(\.\d+)?$/.test(normalized)) {
    return undefined;
  }
  const parsed = Number.parseFloat(normalized);
  if (!Number.isFinite(parsed) || parsed < 0) {
    return undefined;
  }
  return parsed;
}

function parsePositivePage(value: string | string[] | undefined): number {
  const raw = parseTrimmedString(value);
  if (!raw || !/^\d+$/.test(raw)) {
    return 1;
  }
  const parsed = Number.parseInt(raw, 10);
  return Number.isFinite(parsed) && parsed >= 1 ? parsed : 1;
}

function parseSort(value: string | string[] | undefined): StoreProductSort {
  const raw = parseTrimmedString(value);
  if (raw && VALID_SORTS.has(raw as StoreProductSort)) {
    return raw as StoreProductSort;
  }
  return "NEWEST";
}

function parseInStock(value: string | string[] | undefined): boolean | undefined {
  // Prior to F2-7 (Stock), this flag is parsed and preserved in URLs while active variants default to available.
  const raw = parseTrimmedString(value)?.toLowerCase();
  if (raw === "true" || raw === "1") {
    return true;
  }
  return undefined;
}

export function parseCatalogSearchParams(
  params: Record<string, string | string[] | undefined>,
): CatalogQueryState {
  const state: CatalogQueryState = {
    sort: parseSort(params.sort),
    page: parsePositivePage(params.page),
  };

  const category = parseTrimmedString(params.category);
  if (category) {
    state.category = category;
  }

  const search = parseTrimmedString(params.search);
  if (search) {
    state.search = search;
  }

  const minPrice = parseNonNegativePrice(params.minPrice);
  if (minPrice !== undefined) {
    state.minPrice = minPrice;
  }

  const maxPrice = parseNonNegativePrice(params.maxPrice);
  if (maxPrice !== undefined) {
    state.maxPrice = maxPrice;
  }

  const inStock = parseInStock(params.inStock);
  if (inStock === true) {
    state.inStock = true;
  }

  return state;
}

export function buildCatalogSearchParams(state: Partial<CatalogQueryState>): URLSearchParams {
  const searchParams = new URLSearchParams();

  if (state.category && state.category.trim().length > 0) {
    searchParams.set("category", state.category.trim());
  }
  if (state.search && state.search.trim().length > 0) {
    searchParams.set("search", state.search.trim());
  }
  if (
    state.minPrice !== undefined &&
    Number.isFinite(state.minPrice) &&
    state.minPrice >= 0
  ) {
    searchParams.set("minPrice", String(state.minPrice));
  }
  if (
    state.maxPrice !== undefined &&
    Number.isFinite(state.maxPrice) &&
    state.maxPrice >= 0
  ) {
    searchParams.set("maxPrice", String(state.maxPrice));
  }
  if (state.inStock === true) {
    searchParams.set("inStock", "true");
  }
  if (state.sort && state.sort !== "NEWEST") {
    searchParams.set("sort", state.sort);
  }
  if (state.page !== undefined && Number.isInteger(state.page) && state.page > 1) {
    searchParams.set("page", String(state.page));
  }

  return searchParams;
}

export function buildCatalogHref(basePath: string, state: Partial<CatalogQueryState>): string {
  const query = buildCatalogSearchParams(state).toString();
  return query.length > 0 ? `${basePath}?${query}` : basePath;
}
