import type { Metadata } from "next";
import { CatalogToolbar } from "../../components/CatalogToolbar";
import { Pagination } from "../../components/Pagination";
import { ProductGrid } from "../../components/ProductGrid";
import { getStoreCategories, listStoreProducts } from "../../lib/catalogApi";
import { parseCatalogSearchParams } from "../../lib/format";
import { buildAbsoluteUrl } from "../../lib/seo";

export const dynamic = "force-dynamic";

interface SearchPageProps {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}

export async function generateMetadata({
  searchParams,
}: SearchPageProps): Promise<Metadata> {
  const state = parseCatalogSearchParams(await searchParams);
  const title = state.search ? `Busca: ${state.search}` : "Catálogo";
  const canonicalUrl = buildAbsoluteUrl("/busca");
  return {
    title,
    alternates: { canonical: canonicalUrl },
    openGraph: {
      title,
      url: canonicalUrl,
      type: "website",
    },
  };
}

export default async function SearchPage({ searchParams }: SearchPageProps) {
  const state = parseCatalogSearchParams(await searchParams);
  const [categories, productsPage] = await Promise.all([
    getStoreCategories(),
    listStoreProducts(state),
  ]);

  return (
    <main className="mx-auto max-w-7xl px-4 py-8 sm:px-6 lg:px-8">
      <div className="mb-6">
        <h1 className="text-3xl font-bold tracking-tight text-zinc-900">
          {state.search ? `Resultados para "${state.search}"` : "Catálogo"}
        </h1>
      </div>

      <div className="mb-8">
        <CatalogToolbar
          basePath="/busca"
          state={state}
          totalItems={productsPage.totalItems}
          categories={categories}
        />
      </div>

      <ProductGrid products={productsPage.items} />

      <Pagination
        basePath="/busca"
        state={state}
        totalPages={productsPage.totalPages}
      />
    </main>
  );
}
