import Link from "next/link";
import type { StoreCategoryNode } from "../lib/catalogTypes";

export interface StoreHeaderProps {
  storeName: string;
  categories?: StoreCategoryNode[];
  initialSearch?: string;
}

export function StoreHeader({
  storeName,
  categories = [],
  initialSearch = "",
}: StoreHeaderProps) {
  return (
    <header className="border-b border-zinc-200 bg-white">
      <div className="mx-auto max-w-7xl px-4 py-4 sm:px-6 lg:px-8">
        <div className="flex flex-col gap-4 md:flex-row md:items-center md:justify-between">
          <Link
            href="/"
            className="text-xl font-bold tracking-tight text-zinc-900 hover:text-zinc-700"
          >
            {storeName}
          </Link>

          <form
            method="get"
            action="/busca"
            role="search"
            className="flex w-full max-w-md gap-2"
          >
            <label htmlFor="store-header-search" className="sr-only">
              Buscar produtos
            </label>
            <input
              id="store-header-search"
              type="search"
              name="search"
              defaultValue={initialSearch}
              placeholder="Buscar produtos..."
              className="w-full rounded-md border border-zinc-300 px-3 py-2 text-sm text-zinc-900 placeholder:text-zinc-500 focus:border-zinc-900 focus:outline-none focus:ring-1 focus:ring-zinc-900"
            />
            <button
              type="submit"
              className="shrink-0 rounded-md bg-zinc-900 px-4 py-2 text-sm font-medium text-white hover:bg-zinc-800 focus:outline-none focus:ring-2 focus:ring-zinc-900 focus:ring-offset-2"
            >
              Buscar
            </button>
          </form>
        </div>

        <nav
          aria-label="Categorias"
          className="mt-4 flex flex-wrap items-center gap-x-6 gap-y-2 border-t border-zinc-100 pt-3 text-sm"
        >
          <Link
            href="/busca"
            className="font-medium text-zinc-900 hover:text-zinc-600"
          >
            Todos os produtos
          </Link>
          {categories.map((category) => (
            <Link
              key={category.id}
              href={`/categorias/${category.slug}`}
              className="text-zinc-600 hover:text-zinc-900"
            >
              {category.name}
            </Link>
          ))}
        </nav>
      </div>
    </header>
  );
}
