import Link from "next/link";
import type { CatalogQueryState, StoreCategoryNode } from "../lib/catalogTypes";
import {
  buildCatalogSearchParams,
  STORE_PRODUCT_SORT_OPTIONS,
} from "../lib/format";

export interface CatalogToolbarProps {
  basePath: string;
  state: CatalogQueryState;
  totalItems: number;
  categories?: StoreCategoryNode[];
  hideCategoryFilter?: boolean;
}

interface FlatCategoryOption {
  slug: string;
  label: string;
}

function flattenCategories(
  nodes: StoreCategoryNode[],
  depth = 0,
): FlatCategoryOption[] {
  const result: FlatCategoryOption[] = [];
  const prefix = depth > 0 ? `${"— ".repeat(depth)}` : "";
  for (const node of nodes) {
    result.push({ slug: node.slug, label: `${prefix}${node.name}` });
    if (node.children.length > 0) {
      result.push(...flattenCategories(node.children, depth + 1));
    }
  }
  return result;
}

function formatTotalLabel(totalItems: number): string {
  if (totalItems === 0) {
    return "Nenhum produto encontrado";
  }
  if (totalItems === 1) {
    return "1 produto";
  }
  return `${totalItems} produtos`;
}

export function CatalogToolbar({
  basePath,
  state,
  totalItems,
  categories = [],
  hideCategoryFilter = false,
}: CatalogToolbarProps) {
  const categoryOptions = flattenCategories(categories);
  const showCategorySelect = !hideCategoryFilter && categoryOptions.length > 0;

  return (
    <section className="rounded-lg border border-zinc-200 bg-zinc-50 p-4">
      <div className="mb-3 flex items-center justify-between gap-4">
        <p className="text-sm font-medium text-zinc-700">
          {formatTotalLabel(totalItems)}
        </p>
        <Link
          href={basePath}
          className="text-sm font-medium text-zinc-600 hover:text-zinc-900 hover:underline"
        >
          Limpar
        </Link>
      </div>

      <form
        key={buildCatalogSearchParams(state).toString()}
        method="get"
        action={basePath}
        className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-6"
      >
        {showCategorySelect && (
          <div className="flex flex-col gap-1">
            <label htmlFor="catalog-category" className="text-xs font-medium text-zinc-700">
              Categoria
            </label>
            <select
              id="catalog-category"
              name="category"
              defaultValue={state.category ?? ""}
              className="rounded-md border border-zinc-300 bg-white px-3 py-2 text-sm text-zinc-900"
            >
              <option value="">Todas as categorias</option>
              {categoryOptions.map((option) => (
                <option key={option.slug} value={option.slug}>
                  {option.label}
                </option>
              ))}
            </select>
          </div>
        )}

        <div className="flex flex-col gap-1">
          <label htmlFor="catalog-search" className="text-xs font-medium text-zinc-700">
            Buscar
          </label>
          <input
            id="catalog-search"
            type="search"
            name="search"
            defaultValue={state.search ?? ""}
            placeholder="Nome do produto"
            className="rounded-md border border-zinc-300 bg-white px-3 py-2 text-sm text-zinc-900"
          />
        </div>

        <div className="flex flex-col gap-1">
          <label htmlFor="catalog-min-price" className="text-xs font-medium text-zinc-700">
            Preço mínimo (R$)
          </label>
          <input
            id="catalog-min-price"
            type="number"
            name="minPrice"
            min="0"
            step="0.01"
            defaultValue={state.minPrice ?? ""}
            placeholder="0,00"
            className="rounded-md border border-zinc-300 bg-white px-3 py-2 text-sm text-zinc-900"
          />
        </div>

        <div className="flex flex-col gap-1">
          <label htmlFor="catalog-max-price" className="text-xs font-medium text-zinc-700">
            Preço máximo (R$)
          </label>
          <input
            id="catalog-max-price"
            type="number"
            name="maxPrice"
            min="0"
            step="0.01"
            defaultValue={state.maxPrice ?? ""}
            placeholder="Sem limite"
            className="rounded-md border border-zinc-300 bg-white px-3 py-2 text-sm text-zinc-900"
          />
        </div>

        <div className="flex flex-col gap-1">
          <label htmlFor="catalog-sort" className="text-xs font-medium text-zinc-700">
            Ordenar por
          </label>
          <select
            id="catalog-sort"
            name="sort"
            defaultValue={state.sort}
            className="rounded-md border border-zinc-300 bg-white px-3 py-2 text-sm text-zinc-900"
          >
            {STORE_PRODUCT_SORT_OPTIONS.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </div>

        <div className="flex flex-col justify-end gap-2">
          {/* Accepted in the UI contract now; F2-7 (Stock) will wire this filter to real inventory balances. */}
          <label className="flex items-center gap-2 text-sm text-zinc-700">
            <input
              type="checkbox"
              name="inStock"
              value="true"
              defaultChecked={state.inStock === true}
              className="h-4 w-4 rounded border-zinc-300 text-zinc-900"
            />
            Apenas com estoque
          </label>
          <button
            type="submit"
            className="rounded-md bg-zinc-900 px-4 py-2 text-sm font-medium text-white hover:bg-zinc-800"
          >
            Aplicar filtros
          </button>
        </div>
      </form>
    </section>
  );
}
