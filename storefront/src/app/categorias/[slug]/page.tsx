import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { Breadcrumbs } from "../../../components/Breadcrumbs";
import { CatalogToolbar } from "../../../components/CatalogToolbar";
import { JsonLd } from "../../../components/JsonLd";
import { Pagination } from "../../../components/Pagination";
import { ProductGrid } from "../../../components/ProductGrid";
import {
  getStoreCategoryBySlug,
  listStoreProducts,
} from "../../../lib/catalogApi";
import { parseCatalogSearchParams } from "../../../lib/format";
import { buildAbsoluteUrl, buildBreadcrumbJsonLd } from "../../../lib/seo";

export const dynamic = "force-dynamic";

interface CategoryPageProps {
  params: Promise<{ slug: string }>;
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}

export async function generateMetadata({
  params,
}: Pick<CategoryPageProps, "params">): Promise<Metadata> {
  const { slug } = await params;
  const category = await getStoreCategoryBySlug(slug);
  if (!category) {
    return {};
  }
  const title = category.seoTitle ?? category.name;
  const description = category.seoDescription ?? undefined;
  const canonicalUrl = buildAbsoluteUrl(`/categorias/${category.slug}`);
  return {
    title,
    description,
    alternates: { canonical: canonicalUrl },
    openGraph: {
      title,
      description,
      url: canonicalUrl,
      type: "website",
    },
  };
}

export default async function CategoryPage({
  params,
  searchParams,
}: CategoryPageProps) {
  const { slug } = await params;
  const state = parseCatalogSearchParams(await searchParams);

  const category = await getStoreCategoryBySlug(slug);
  if (!category) {
    notFound();
  }

  const productsPage = await listStoreProducts({ ...state, category: slug });
  const basePath = `/categorias/${category.slug}`;

  const breadcrumbItems = [
    { label: "Início", href: "/" },
    ...category.breadcrumbs.map((item, index, list) => ({
      label: item.name,
      href:
        index === list.length - 1 ? undefined : `/categorias/${item.slug}`,
    })),
  ];

  const breadcrumbJsonLd = buildBreadcrumbJsonLd([
    { name: "Início", path: "/" },
    ...category.breadcrumbs.map((item) => ({
      name: item.name,
      path: `/categorias/${item.slug}`,
    })),
  ]);

  return (
    <main className="mx-auto max-w-7xl px-4 py-8 sm:px-6 lg:px-8">
      <JsonLd data={breadcrumbJsonLd} />
      <Breadcrumbs items={breadcrumbItems} />

      <div className="mt-4 mb-6">
        <h1 className="text-3xl font-bold tracking-tight text-zinc-900">
          {category.name}
        </h1>
        {category.seoDescription && (
          <p className="mt-2 max-w-3xl text-sm text-zinc-600">
            {category.seoDescription}
          </p>
        )}
      </div>

      {category.children.length > 0 && (
        <nav aria-label="Subcategorias" className="mb-6">
          <ul className="flex flex-wrap gap-2">
            {category.children.map((child) => (
              <li key={child.id}>
                <Link
                  href={`/categorias/${child.slug}`}
                  className="inline-flex rounded-md border border-zinc-300 bg-white px-3 py-1.5 text-sm font-medium text-zinc-900 hover:border-zinc-500 hover:bg-zinc-50"
                >
                  {child.name}
                </Link>
              </li>
            ))}
          </ul>
        </nav>
      )}

      <div className="mb-8">
        <CatalogToolbar
          basePath={basePath}
          state={state}
          totalItems={productsPage.totalItems}
          hideCategoryFilter
        />
      </div>

      <ProductGrid products={productsPage.items} />

      <Pagination
        basePath={basePath}
        state={state}
        totalPages={productsPage.totalPages}
      />
    </main>
  );
}
