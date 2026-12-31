import { getServerApi } from "./api";
import type {
  CatalogQueryState,
  StoreCategoryDetail,
  StoreCategoryNode,
  StoreMeta,
  StoreProductDetail,
  StoreProductPage,
} from "./catalogTypes";

export const DEFAULT_CATALOG_PAGE_SIZE = 12;

export async function getStoreMeta(): Promise<StoreMeta> {
  const { data, response } = await getServerApi().GET("/api/store/meta");
  if (!data) {
    throw new Error(
      `Failed to load store metadata from /api/store/meta (status ${response.status})`,
    );
  }
  return data;
}

export async function getStoreCategories(): Promise<StoreCategoryNode[]> {
  const { data, response } = await getServerApi().GET("/api/store/categories");
  if (!data) {
    throw new Error(
      `Failed to load categories from /api/store/categories (status ${response.status})`,
    );
  }
  return data;
}

export async function getStoreCategoryBySlug(
  slug: string,
): Promise<StoreCategoryDetail | null> {
  const { data, response } = await getServerApi().GET(
    "/api/store/categories/{slug}",
    {
      params: { path: { slug } },
    },
  );
  if (response.status === 404) {
    return null;
  }
  if (!data) {
    throw new Error(
      `Failed to load category "${slug}" from /api/store/categories/${slug} (status ${response.status})`,
    );
  }
  return data;
}

export async function listStoreProducts(
  query: CatalogQueryState,
  size = DEFAULT_CATALOG_PAGE_SIZE,
): Promise<StoreProductPage> {
  const { data, response } = await getServerApi().GET("/api/store/products", {
    params: {
      query: {
        category: query.category,
        search: query.search,
        minPrice: query.minPrice,
        maxPrice: query.maxPrice,
        inStock: query.inStock,
        sort: query.sort,
        page: Math.max(0, query.page - 1),
        size,
      },
    },
  });
  if (!data) {
    throw new Error(
      `Failed to load products from /api/store/products (status ${response.status})`,
    );
  }
  return data;
}

export async function getStoreProductBySlug(
  slug: string,
): Promise<StoreProductDetail | null> {
  const { data, response } = await getServerApi().GET(
    "/api/store/products/{slug}",
    {
      params: { path: { slug } },
    },
  );
  if (response.status === 404) {
    return null;
  }
  if (!data) {
    throw new Error(
      `Failed to load product "${slug}" from /api/store/products/${slug} (status ${response.status})`,
    );
  }
  return data;
}
