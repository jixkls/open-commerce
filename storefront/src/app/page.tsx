import type { Metadata } from "next";
import Link from "next/link";
import { ProductGrid } from "../components/ProductGrid";
import {
  getStoreCategories,
  getStoreMeta,
  listStoreProducts,
} from "../lib/catalogApi";
import { buildAbsoluteUrl } from "../lib/seo";

export const dynamic = "force-dynamic";

export async function generateMetadata(): Promise<Metadata> {
  const meta = await getStoreMeta();
  const canonicalUrl = buildAbsoluteUrl("/");
  return {
    title: { absolute: meta.name },
    alternates: { canonical: canonicalUrl },
    openGraph: {
      title: meta.name,
      url: canonicalUrl,
      type: "website",
    },
  };
}

export default async function Home() {
  const [meta, categories, productsPage] = await Promise.all([
    getStoreMeta(),
    getStoreCategories(),
    listStoreProducts({ sort: "NEWEST", page: 1 }, 12),
  ]);

  return (
    <main className="mx-auto max-w-7xl px-4 py-8 sm:px-6 lg:px-8">
      <section className="mb-10 rounded-lg border border-zinc-200 bg-zinc-50 px-6 py-10">
        <h1 className="text-3xl font-bold tracking-tight text-zinc-900">
          {meta.name}
        </h1>
        <p className="mt-2 max-w-2xl text-base text-zinc-600">
          Confira os lançamentos e navegue pelas categorias disponíveis.
        </p>
        <div className="mt-5">
          <Link
            href="/busca"
            className="inline-flex rounded-md bg-zinc-900 px-4 py-2 text-sm font-medium text-white hover:bg-zinc-800"
          >
            Ver catálogo completo
          </Link>
        </div>
      </section>

      {categories.length > 0 && (
        <section aria-labelledby="home-categories-heading" className="mb-10">
          <h2
            id="home-categories-heading"
            className="mb-4 text-xl font-semibold text-zinc-900"
          >
            Categorias
          </h2>
          <ul className="flex flex-wrap gap-3">
            {categories.map((category) => (
              <li key={category.id}>
                <Link
                  href={`/categorias/${category.slug}`}
                  className="inline-flex rounded-md border border-zinc-300 bg-white px-4 py-2 text-sm font-medium text-zinc-900 hover:border-zinc-500 hover:bg-zinc-50"
                >
                  {category.name}
                </Link>
              </li>
            ))}
          </ul>
        </section>
      )}

      <section aria-labelledby="home-products-heading">
        <div className="mb-4 flex items-center justify-between gap-4">
          <h2
            id="home-products-heading"
            className="text-xl font-semibold text-zinc-900"
          >
            Lançamentos
          </h2>
          <Link
            href="/busca"
            className="text-sm font-medium text-zinc-600 hover:text-zinc-900 hover:underline"
          >
            Ver todos
          </Link>
        </div>
        <ProductGrid
          products={productsPage.items}
          emptyTitle="Nenhum produto disponível no momento"
          emptyDescription="Volte em breve para conferir novidades."
        />
      </section>
    </main>
  );
}
