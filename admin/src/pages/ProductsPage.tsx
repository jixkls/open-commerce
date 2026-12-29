import type { components } from "@open-commerce/api-client";
import { Package, Pencil, Plus, Search } from "lucide-react";
import { useEffect, useMemo, useState } from "react";
import { getApi } from "../lib/api";
import { ProductEditor } from "./products/ProductEditor";
import {
  buildCategoryTree,
  BUTTON,
  formatPriceRange,
  INPUT,
  PANEL,
  PRIMARY,
  SECONDARY,
  STATUS_BADGE_CLASSES,
  STATUS_LABELS,
} from "./products/productConstants";
import type { Category, Product, ProductStatus } from "./products/productConstants";

type ProductPage = components["schemas"]["AdminProductPageResponse"];
type StatusFilter = "ALL" | ProductStatus;

const PAGE_SIZE = 20;

const STATUS_FILTERS: readonly { value: StatusFilter; label: string }[] = [
  { value: "ALL", label: "Todos" },
  { value: "ACTIVE", label: "À venda" },
  { value: "DRAFT", label: "Rascunhos" },
  { value: "ARCHIVED", label: "Arquivados" },
];

export function ProductsPage() {
  const [categories, setCategories] = useState<Category[]>();
  const [pageData, setPageData] = useState<ProductPage>();
  const [failed, setFailed] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const [search, setSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState<StatusFilter>("ALL");
  const [categoryFilter, setCategoryFilter] = useState("");
  const [page, setPage] = useState(0);
  const [editing, setEditing] = useState<Product | "new">();
  const [listDirty, setListDirty] = useState(false);
  const [loadingDetail, setLoadingDetail] = useState(false);
  const [detailError, setDetailError] = useState("");

  useEffect(() => {
    const controller = new AbortController();
    getApi().GET("/api/admin/categories", { signal: controller.signal })
      .then((catsRes) => {
        if (controller.signal.aborted) return;
        if (catsRes.data) setCategories(catsRes.data);
        else setFailed(true);
      })
      .catch(() => {
        if (!controller.signal.aborted) setFailed(true);
      });
    return () => controller.abort();
  }, [attempt]);

  useEffect(() => {
    const controller = new AbortController();
    getApi().GET("/api/admin/products", {
      signal: controller.signal,
      params: {
        query: {
          search: search.trim() || undefined,
          status: statusFilter === "ALL" ? undefined : statusFilter,
          categoryId: categoryFilter || undefined,
          page,
          size: PAGE_SIZE,
        },
      },
    })
      .then((productsRes) => {
        if (controller.signal.aborted) return;
        if (productsRes.data) {
          const lastValidPage = Math.max(0, productsRes.data.totalPages - 1);
          if (page > lastValidPage) {
            setPage(lastValidPage);
            return;
          }
          setPageData(productsRes.data);
        } else {
          setFailed(true);
        }
      })
      .catch(() => {
        if (!controller.signal.aborted) setFailed(true);
      });
    return () => controller.abort();
  }, [attempt, search, statusFilter, categoryFilter, page]);

  const categoryOptions = useMemo(() => buildCategoryTree(categories ?? []), [categories]);

  function reload() {
    setPageData(undefined);
    setFailed(false);
    setAttempt((previous) => previous + 1);
  }

  async function openProduct(id: string) {
    setLoadingDetail(true);
    setDetailError("");
    try {
      const { data } = await getApi().GET("/api/admin/products/{id}", { params: { path: { id } } });
      if (data) setEditing(data);
      else setDetailError("Não foi possível carregar os detalhes do produto.");
    } catch {
      setDetailError("Não foi possível carregar os detalhes do produto.");
    } finally {
      setLoadingDetail(false);
    }
  }

  if (failed) {
    return (
      <div className={PANEL}>
        <p role="alert" className="mb-3 text-sm text-red-700">Não foi possível carregar os produtos.</p>
        <button type="button" className={SECONDARY} onClick={reload}>Tentar novamente</button>
      </div>
    );
  }

  if (!categories || !pageData) {
    return <p role="status" className="text-sm text-[var(--ink-secondary)]">Carregando produtos…</p>;
  }

  if (editing) {
    return (
      <ProductEditor
        key={editing === "new" ? "new" : editing.id}
        categories={categories}
        product={editing === "new" ? undefined : editing}
        onBack={(shouldReload = false) => {
          setEditing(undefined);
          if (shouldReload || listDirty) reload();
          setListDirty(false);
        }}
        onProductUpdated={(updated) => {
          setListDirty(true);
          setEditing(updated);
        }}
      />
    );
  }

  const hasFilters = search.trim().length > 0 || statusFilter !== "ALL" || categoryFilter !== "";

  return (
    <div className="space-y-5">
      <div className="flex flex-col gap-4 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 sm:flex-row sm:items-center sm:justify-between sm:p-6">
        <div className="flex items-start gap-3">
          <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-[var(--accent-soft)] text-[var(--accent)]">
            <Package className="h-5 w-5" aria-hidden="true" />
          </span>
          <div className="flex flex-col gap-0.5">
            <span className="text-[12px] font-medium text-[var(--ink-tertiary)]">Catálogo</span>
            <h2 id="products-title" className="text-xl font-semibold tracking-tight text-[var(--ink-primary)]">
              Produtos
            </h2>
            <p className="text-sm text-[var(--ink-secondary)]">
              Cadastre produtos, variações, imagens e dados fiscais e controle o que está à venda na loja.
            </p>
          </div>
        </div>
        <button type="button" className={PRIMARY + " shrink-0"} onClick={() => setEditing("new")}>
          <Plus size={16} aria-hidden="true" /> Novo produto
        </button>
      </div>

      {detailError && (
        <p role="alert" className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
          {detailError}
        </p>
      )}

      <section
        aria-labelledby="products-title"
        className="rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)]"
      >
        <div className="flex flex-col gap-3 border-b border-[var(--border-hairline)] p-4 lg:flex-row lg:items-center lg:justify-between lg:px-5">
          <div className="flex flex-1 flex-col gap-3 sm:flex-row sm:flex-wrap sm:items-center">
            <div className="relative flex flex-1 items-center sm:min-w-56 sm:max-w-sm">
              <Search
                className="pointer-events-none absolute left-3 h-4 w-4 text-[var(--ink-muted)]"
                aria-hidden="true"
              />
              <input
                type="search"
                aria-label="Buscar produtos"
                placeholder="Buscar por nome, slug ou SKU"
                className={INPUT + " pl-9"}
                value={search}
                onChange={(e) => {
                  setSearch(e.target.value);
                  setPage(0);
                }}
              />
            </div>
            <div
              role="group"
              aria-label="Filtrar por status"
              className="inline-flex w-fit flex-wrap rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] p-0.5"
            >
              {STATUS_FILTERS.map((option) => {
                const selected = statusFilter === option.value;
                return (
                  <button
                    key={option.value}
                    type="button"
                    aria-pressed={selected}
                    onClick={() => {
                      setStatusFilter(option.value);
                      setPage(0);
                    }}
                    className={
                      "min-h-8 rounded-md px-3 text-xs font-medium transition-colors focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-[var(--accent)] " +
                      (selected
                        ? "bg-[var(--surface-card)] text-[var(--ink-primary)] shadow-xs"
                        : "text-[var(--ink-secondary)] hover:text-[var(--ink-primary)]")
                    }
                  >
                    {option.label}
                  </button>
                );
              })}
            </div>
            <select
              aria-label="Filtrar por categoria"
              className={INPUT + " sm:w-56"}
              value={categoryFilter}
              onChange={(e) => {
                setCategoryFilter(e.target.value);
                setPage(0);
              }}
            >
              <option value="">Todas as categorias</option>
              {categoryOptions.map(({ item, path }) => (
                <option key={item.id} value={item.id}>{path}</option>
              ))}
            </select>
          </div>
          <p className="tabular-nums text-xs text-[var(--ink-tertiary)]">
            {pageData.totalItems} {pageData.totalItems === 1 ? "produto" : "produtos"}
          </p>
        </div>

        {pageData.items.length === 0 ? (
          <p role="status" className="px-5 py-10 text-center text-sm text-[var(--ink-secondary)]">
            {hasFilters ? "Nenhum produto encontrado." : "Nenhum produto cadastrado."}
          </p>
        ) : (
          <ul className="divide-y divide-[var(--border-hairline)]">
            {pageData.items.map((item) => {
              const badge = STATUS_BADGE_CLASSES[item.status];
              return (
                <li
                  key={item.id}
                  className="flex items-center gap-3 px-4 py-3 transition-colors hover:bg-[var(--surface-canvas)]/70 sm:px-5"
                >
                  <div className="flex h-12 w-12 shrink-0 items-center justify-center overflow-hidden rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-[var(--ink-muted)]">
                    {item.coverImageUrls ? (
                      <img src={item.coverImageUrls.thumb} alt="" className="h-full w-full object-cover" />
                    ) : (
                      <Package size={18} aria-hidden="true" />
                    )}
                  </div>
                  <div className="min-w-0 flex-1 wrap-anywhere">
                    <p className="text-sm font-semibold text-[var(--ink-primary)]">{item.name}</p>
                    <p className="mt-0.5 flex flex-wrap items-center gap-x-2.5 gap-y-0.5 text-xs text-[var(--ink-tertiary)]">
                      <span className="font-mono">/{item.slug}</span>
                      <span>{item.mainCategoryName}</span>
                      <span className="tabular-nums">
                        {item.activeVariantCount} {item.activeVariantCount === 1 ? "variação ativa" : "variações ativas"}
                      </span>
                      <span className="tabular-nums text-[var(--ink-secondary)]">
                        {formatPriceRange(item.minPrice, item.maxPrice)}
                      </span>
                    </p>
                  </div>
                  <span className={badge.pill}>
                    <span aria-hidden="true" className={badge.dot} />
                    {STATUS_LABELS[item.status]}
                  </span>
                  <button
                    type="button"
                    disabled={loadingDetail}
                    className={BUTTON + " shrink-0 px-3 text-[var(--accent)] hover:bg-[var(--accent-soft)]"}
                    aria-label={`Editar ${item.name}`}
                    onClick={() => void openProduct(item.id)}
                  >
                    <Pencil size={15} aria-hidden="true" />
                    <span className="hidden sm:inline">Editar</span>
                  </button>
                </li>
              );
            })}
          </ul>
        )}

        {(pageData.totalPages > 1 || page > 0) && (
          <nav
            aria-label="Paginação de produtos"
            className="flex items-center justify-between gap-3 border-t border-[var(--border-hairline)] px-4 py-3 text-sm text-[var(--ink-secondary)] sm:px-5"
          >
            <button
              type="button"
              className={SECONDARY}
              disabled={page === 0}
              onClick={() => setPage((current) => Math.min(Math.max(0, current - 1), Math.max(0, pageData.totalPages - 1)))}
            >
              Anterior
            </button>
            <span className="tabular-nums text-xs">
              Página {pageData.page + 1} de {Math.max(1, pageData.totalPages)}
            </span>
            <button
              type="button"
              className={SECONDARY}
              disabled={page + 1 >= pageData.totalPages}
              onClick={() => setPage((current) => current + 1)}
            >
              Próxima
            </button>
          </nav>
        )}
      </section>
    </div>
  );
}
