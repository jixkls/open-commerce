export type StoreProductSort = "NEWEST" | "PRICE_ASC" | "PRICE_DESC" | "NAME_ASC";

export interface StoreImageUrls {
  thumb: string;
  card: string;
  zoom: string;
}

export interface StoreCategoryBreadcrumb {
  id: string;
  name: string;
  slug: string;
}

export interface StoreCategoryNode {
  id: string;
  name: string;
  slug: string;
  seoTitle?: string | null;
  seoDescription?: string | null;
  children: StoreCategoryNode[];
}

export interface StoreProductImage {
  id: string;
  urls: StoreImageUrls;
  displayOrder: number;
  altText?: string | null;
}

export interface StoreProductVariant {
  id: string;
  sku: string;
  gtin?: string | null;
  optionValues: Record<string, string>;
  price: number;
  compareAtPrice?: number | null;
  // Prior to F2-7 (Stock), all active variants are treated as available (inStock: true).
  inStock: boolean;
}

export interface StoreProductSummary {
  id: string;
  name: string;
  slug: string;
  mainCategory: StoreCategoryBreadcrumb;
  primaryImage?: StoreProductImage | null;
  minPrice: number;
  maxPrice: number;
  compareAtPrice?: number | null;
  // Prior to F2-7 (Stock), all active products with an active variant are treated as available.
  inStock: boolean;
}

export interface StoreProductDetail {
  id: string;
  name: string;
  slug: string;
  descriptionHtml?: string | null;
  seoTitle?: string | null;
  seoDescription?: string | null;
  mainCategory: StoreCategoryBreadcrumb;
  breadcrumbs: StoreCategoryBreadcrumb[];
  images: StoreProductImage[];
  variants: StoreProductVariant[];
  updatedAt?: string;
}

export interface CatalogQueryState {
  category?: string;
  search?: string;
  minPrice?: number;
  maxPrice?: number;
  // Accepted in the contract/UI now; F2-7 will wire it to real stock balances.
  inStock?: boolean;
  sort: StoreProductSort;
  page: number;
}
