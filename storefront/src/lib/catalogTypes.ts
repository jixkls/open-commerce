import type { components, paths } from "@open-commerce/api-client";

export type StoreProductSort = NonNullable<
  NonNullable<paths["/api/store/products"]["get"]["parameters"]["query"]>["sort"]
>;

export type StoreMeta = components["schemas"]["StoreMetaResponse"];

export type StoreImageUrls = components["schemas"]["ImageUrls"];

export type StoreCategoryBreadcrumb =
  components["schemas"]["StoreCategoryBreadcrumbResponse"];

export type StoreCategoryNode =
  components["schemas"]["StoreCategoryNodeResponse"];

export type StoreCategoryDetail =
  components["schemas"]["StoreCategoryDetailResponse"];

export type StoreProductImage =
  components["schemas"]["StoreProductImageResponse"];

export type StoreProductVariant =
  components["schemas"]["StoreProductVariantResponse"];

export type StoreProductSummary = Omit<
  components["schemas"]["StoreProductSummaryResponse"],
  "primaryImage"
> & {
  primaryImage?: StoreProductImage | null;
};

export type StoreProductPage = Omit<
  components["schemas"]["StoreProductPageResponse"],
  "items"
> & {
  items: StoreProductSummary[];
};

export type StoreProductDetail =
  components["schemas"]["StoreProductDetailResponse"];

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
