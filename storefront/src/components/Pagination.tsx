import Link from "next/link";
import type { CatalogQueryState } from "../lib/catalogTypes";
import { buildCatalogHref } from "../lib/format";

export interface PaginationProps {
  basePath: string;
  state: CatalogQueryState;
  totalPages: number;
}

export function Pagination({ basePath, state, totalPages }: PaginationProps) {
  if (totalPages <= 1) {
    return null;
  }

  const currentPage = Math.min(Math.max(state.page, 1), totalPages);
  const pages = Array.from({ length: totalPages }, (_, index) => index + 1);

  return (
    <nav
      aria-label="Paginação"
      className="mt-8 flex flex-wrap items-center justify-center gap-2"
    >
      {currentPage > 1 ? (
        <Link
          href={buildCatalogHref(basePath, { ...state, page: currentPage - 1 })}
          className="rounded-md border border-zinc-300 px-3 py-2 text-sm text-zinc-700 hover:bg-zinc-100"
        >
          Anterior
        </Link>
      ) : (
        <span
          aria-disabled="true"
          className="rounded-md border border-zinc-200 px-3 py-2 text-sm text-zinc-400"
        >
          Anterior
        </span>
      )}

      {pages.map((pageNumber) => {
        const isCurrent = pageNumber === currentPage;
        return (
          <Link
            key={pageNumber}
            href={buildCatalogHref(basePath, { ...state, page: pageNumber })}
            aria-current={isCurrent ? "page" : undefined}
            className={
              isCurrent
                ? "rounded-md bg-zinc-900 px-3 py-2 text-sm font-medium text-white"
                : "rounded-md border border-zinc-300 px-3 py-2 text-sm text-zinc-700 hover:bg-zinc-100"
            }
          >
            {pageNumber}
          </Link>
        );
      })}

      {currentPage < totalPages ? (
        <Link
          href={buildCatalogHref(basePath, { ...state, page: currentPage + 1 })}
          className="rounded-md border border-zinc-300 px-3 py-2 text-sm text-zinc-700 hover:bg-zinc-100"
        >
          Próxima
        </Link>
      ) : (
        <span
          aria-disabled="true"
          className="rounded-md border border-zinc-200 px-3 py-2 text-sm text-zinc-400"
        >
          Próxima
        </span>
      )}
    </nav>
  );
}
