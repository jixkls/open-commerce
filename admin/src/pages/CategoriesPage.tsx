import type { components } from "@open-commerce/api-client";
import { ArrowLeft, CornerDownRight, FolderTree, Globe, Pencil, Plus, RotateCcw, Search } from "lucide-react";
import { useCallback, useEffect, useMemo, useState } from "react";
import type { FormEvent } from "react";
import { EntityHistory } from "../history/EntityHistory";
import { getApi } from "../lib/api";

type Category = components["schemas"]["AdminCategoryResponse"];
type StatusFilter = "all" | "active" | "inactive";

const PANEL = "rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 sm:p-6";
const INPUT =
  "min-h-10 w-full rounded-lg border border-[var(--border-strong)] bg-[var(--surface-canvas)] px-3 py-2 text-sm font-normal text-[var(--ink-primary)] placeholder:text-[var(--ink-muted)] transition-colors focus:bg-[var(--surface-card)] focus-visible:outline-2 focus-visible:outline-offset-0 focus-visible:outline-[var(--accent)]";
const BUTTON =
  "inline-flex min-h-10 items-center justify-center gap-2 rounded-lg px-4 text-sm font-medium transition-[opacity,background-color,transform] duration-150 active:scale-[0.98] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--accent)] disabled:cursor-not-allowed disabled:opacity-50";
const PRIMARY = BUTTON + " bg-[var(--accent)] text-white hover:opacity-90";
const SECONDARY =
  BUTTON + " border border-[var(--border-strong)] bg-[var(--surface-card)] text-[var(--ink-primary)] hover:bg-[var(--surface-subtle)]";

const FIELDS = {
  name: "Nome", slug: "Slug", parentId: "Categoria pai", displayOrder: "Ordem",
  seoTitle: "Título SEO", seoDescription: "Descrição SEO", active: "Ativa",
};

const ERRORS: Record<string, string> = {
  "category-slug-duplicate": "Esse slug já está em uso. Escolha outro.",
  "category-cycle": "A categoria não pode ficar abaixo dela mesma ou de uma subcategoria sua.",
  "category-not-found": "Categoria não encontrada. Atualize a página.",
  "category-conflict": "Outra pessoa alterou a categoria. Atualize a página antes de editar.",
  "category-has-active-products":
    "Não é possível inativar esta categoria porque há produtos ativos vinculados a ela ou às suas subcategorias. Mova ou arquive esses produtos antes de inativá-la.",
  "validation-error": "Confira o nome, o slug e a ordem de exibição.",
};

const STATUS_OPTIONS: readonly { value: StatusFilter; label: string }[] = [
  { value: "all", label: "Todas" },
  { value: "active", label: "Ativas" },
  { value: "inactive", label: "Inativas" },
];

function slugFromName(name: string) {
  return name.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase()
    .replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "");
}

function categoryTree(items: Category[], excludeId?: string) {
  const children = new Map<string, Category[]>();
  for (const item of items) {
    const parent = item.parentId ?? "";
    const siblings = children.get(parent);
    if (siblings) siblings.push(item);
    else children.set(parent, [item]);
  }
  const rows: { item: Category; depth: number; path: string }[] = [];
  function visit(parent: string, depth: number, prefix: string) {
    for (const item of children.get(parent) ?? []) {
      if (item.id === excludeId) continue;
      const path = prefix + item.name;
      rows.push({ item, depth, path });
      visit(item.id, depth + 1, path + " › ");
    }
  }
  visit("", 0, "");
  return rows;
}

function formatHistoryValue(
  field: string,
  value: string | null | undefined,
  namesById: ReadonlyMap<string, string>,
) {
  if (value == null || value === "") return value;
  if (field === "parentId") return namesById.get(value) ?? value;
  if (field === "active") return value === "true" ? "Sim" : value === "false" ? "Não" : value;
  return value;
}

async function loadHistory(id: string) {
  const { data } = await getApi().GET("/api/admin/categories/{id}/history", { params: { path: { id } } });
  if (!data) throw new Error("Could not load category history");
  return data;
}

export function CategoriesPage() {
  const [items, setItems] = useState<Category[]>();
  const [failed, setFailed] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const [search, setSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState<StatusFilter>("all");
  const [editing, setEditing] = useState<Category | "new">();

  useEffect(() => {
    const controller = new AbortController();
    getApi().GET("/api/admin/categories", { signal: controller.signal })
      .then(({ data }) => {
        if (controller.signal.aborted) return;
        if (data) setItems(data);
        else setFailed(true);
      })
      .catch(() => {
        if (!controller.signal.aborted) setFailed(true);
      });
    return () => controller.abort();
  }, [attempt]);

  function reload() {
    setItems(undefined);
    setFailed(false);
    setAttempt((previous) => previous + 1);
  }

  if (failed) {
    return (
      <div className={PANEL}>
        <p role="alert" className="mb-3 text-sm text-red-700">Não foi possível carregar as categorias.</p>
        <button type="button" className={SECONDARY} onClick={reload}>Tentar novamente</button>
      </div>
    );
  }
  if (!items) return <p role="status" className="text-sm text-[var(--ink-secondary)]">Carregando categorias…</p>;

  if (editing) {
    return (
      <CategoryForm
        items={items}
        category={editing === "new" ? undefined : editing}
        onCancel={(shouldReload = false) => {
          setEditing(undefined);
          if (shouldReload) reload();
        }}
        onSaved={() => {
          setEditing(undefined);
          setSearch("");
          reload();
        }}
      />
    );
  }

  const term = search.trim().toLowerCase();
  const isFlat = term.length > 0 || statusFilter !== "all";
  const activeCount = items.filter((item) => item.active).length;
  const rows = categoryTree(items).filter(({ item }) => {
    if (statusFilter === "active" && !item.active) return false;
    if (statusFilter === "inactive" && item.active) return false;
    if (!term) return true;
    return item.name.toLowerCase().includes(term) || item.slug.includes(term);
  });

  return (
    <div className="space-y-5">
      <div className="flex flex-col gap-4 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 sm:flex-row sm:items-center sm:justify-between sm:p-6">
        <div className="flex items-start gap-3">
          <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-[var(--accent-soft)] text-[var(--accent)]">
            <FolderTree className="h-5 w-5" aria-hidden="true" />
          </span>
          <div className="flex flex-col gap-0.5">
            <span className="text-[12px] font-medium text-[var(--ink-tertiary)]">Catálogo</span>
            <h2 id="categories-title" className="text-xl font-semibold tracking-tight text-[var(--ink-primary)]">
              Categorias
            </h2>
            <p className="text-sm text-[var(--ink-secondary)]">
              Organize a árvore de navegação da loja e defina como cada categoria aparece nos buscadores.
            </p>
          </div>
        </div>
        <button type="button" className={PRIMARY + " shrink-0"} onClick={() => setEditing("new")}>
          <Plus size={16} aria-hidden="true" /> Nova categoria
        </button>
      </div>

      <section
        aria-labelledby="categories-title"
        className="rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)]"
      >
        {items.length > 0 && (
          <div className="flex flex-col gap-3 border-b border-[var(--border-hairline)] p-4 sm:flex-row sm:items-center sm:justify-between sm:px-5">
            <div className="flex flex-1 flex-col gap-3 sm:flex-row sm:items-center">
              <div className="relative flex flex-1 items-center sm:max-w-sm">
                <Search
                  className="pointer-events-none absolute left-3 h-4 w-4 text-[var(--ink-muted)]"
                  aria-hidden="true"
                />
                <input
                  type="search"
                  aria-label="Buscar categorias"
                  placeholder="Buscar por nome ou slug"
                  className={INPUT + " pl-9"}
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                />
              </div>
              <div
                role="group"
                aria-label="Filtrar por status"
                className="inline-flex w-fit rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] p-0.5"
              >
                {STATUS_OPTIONS.map((option) => {
                  const selected = statusFilter === option.value;
                  return (
                    <button
                      key={option.value}
                      type="button"
                      aria-pressed={selected}
                      onClick={() => setStatusFilter(option.value)}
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
            </div>
            <p className="tabular-nums text-xs text-[var(--ink-tertiary)]">
              {activeCount} de {items.length} {items.length === 1 ? "ativa" : "ativas"}
            </p>
          </div>
        )}

        {!rows.length ? (
          <p role="status" className="px-5 py-10 text-center text-sm text-[var(--ink-secondary)]">
            {items.length ? "Nenhuma categoria encontrada." : "Nenhuma categoria cadastrada."}
          </p>
        ) : (
          <ul className="divide-y divide-[var(--border-hairline)]">
            {rows.map(({ item, depth, path }) => (
              <li
                key={item.id}
                className="flex items-center gap-3 px-4 py-3 transition-colors hover:bg-[var(--surface-canvas)]/70 sm:px-5"
              >
                <div
                  className="flex min-w-0 flex-1 items-start gap-2"
                  style={{ paddingLeft: isFlat ? 0 : Math.min(depth, 4) * 20 }}
                >
                  {!isFlat && depth > 0 && (
                    <CornerDownRight
                      size={16}
                      aria-hidden="true"
                      className="mt-0.5 shrink-0 text-[var(--ink-muted)]"
                    />
                  )}
                  <div className="min-w-0 wrap-anywhere">
                    <p className="text-sm font-semibold text-[var(--ink-primary)]" title={path}>
                      {isFlat ? path : item.name}
                    </p>
                    <p className="mt-0.5 flex flex-wrap items-center gap-x-2.5 gap-y-0.5 text-xs text-[var(--ink-tertiary)]">
                      <span className="font-mono">/{item.slug}</span>
                      <span className="tabular-nums text-[var(--ink-muted)]">Ordem {item.displayOrder}</span>
                    </p>
                  </div>
                </div>
                <span
                  className={
                    item.active
                      ? "inline-flex shrink-0 items-center gap-1.5 rounded-full bg-emerald-50 px-2.5 py-1 text-xs font-medium text-emerald-800"
                      : "inline-flex shrink-0 items-center gap-1.5 rounded-full bg-[var(--surface-nav)] px-2.5 py-1 text-xs font-medium text-[var(--ink-tertiary)]"
                  }
                >
                  <span
                    aria-hidden="true"
                    className={
                      item.active
                        ? "h-1.5 w-1.5 rounded-full bg-emerald-600"
                        : "h-1.5 w-1.5 rounded-full bg-[var(--ink-muted)]"
                    }
                  />
                  {item.active ? "Ativa" : "Inativa"}
                </span>
                <button
                  type="button"
                  className={BUTTON + " shrink-0 px-3 text-[var(--accent)] hover:bg-[var(--accent-soft)]"}
                  aria-label={"Editar " + path}
                  onClick={() => setEditing(item)}
                >
                  <Pencil size={15} aria-hidden="true" />
                  <span className="hidden sm:inline">Editar</span>
                </button>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}

interface CategoryFormProps {
  items: Category[];
  category?: Category;
  onCancel: (shouldReload?: boolean) => void;
  onSaved: () => void;
}

function CategoryForm({ items, category, onCancel, onSaved }: CategoryFormProps) {
  const [name, setName] = useState(category?.name ?? "");
  const [slug, setSlug] = useState(category?.slug);
  const [seoTitle, setSeoTitle] = useState(category?.seoTitle ?? "");
  const [seoDescription, setSeoDescription] = useState(category?.seoDescription ?? "");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [stale, setStale] = useState(false);
  const parents = categoryTree(items, category?.id);
  const effectiveSlug = slug ?? slugFromName(name);
  const previewTitle = seoTitle.trim() || name.trim() || "Nome da categoria";
  const previewDescription =
    seoDescription.trim() || "Resumo opcional exibido abaixo do link nos resultados de busca e compartilhamentos.";

  const namesById = useMemo(() => new Map(items.map((item) => [item.id, item.name])), [items]);
  const loadCategoryHistory = useCallback(async (id: string) => {
    const revisions = await loadHistory(id);
    return revisions.map((revision) => ({
      ...revision,
      changes: revision.changes.map((change) => ({
        ...change,
        before: formatHistoryValue(change.field, change.before, namesById),
        after: formatHistoryValue(change.field, change.after, namesById),
      })),
    }));
  }, [namesById]);

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const payload: components["schemas"]["CreateCategoryRequest"] = {
      name: name.trim(),
      slug: effectiveSlug,
      parentId: form.get("parentId")?.toString() || undefined,
      displayOrder: Number(form.get("displayOrder")),
      seoTitle: seoTitle.trim() || undefined,
      seoDescription: seoDescription.trim() || undefined,
      active: form.has("active"),
    };
    setSaving(true);
    setError("");
    try {
      const api = getApi();
      const result = category
        ? await api.PUT("/api/admin/categories/{id}", {
          params: { path: { id: category.id } },
          body: { ...payload, version: category.version },
        })
        : await api.POST("/api/admin/categories", { body: payload });
      if (result.data) {
        onSaved();
        return;
      }
      const problem = result.error as { type?: string } | undefined;
      const code = problem?.type?.split("/").pop() ?? "";
      if (code === "category-conflict" || code === "category-not-found") {
        setStale(true);
      }
      setError(ERRORS[code] ?? "Não foi possível salvar a categoria. Tente novamente.");
    } catch {
      setError("Não foi possível salvar a categoria. Verifique a conexão e tente novamente.");
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="space-y-5">
      <form className={PANEL} onSubmit={save}>
        <div className="mb-6">
          <button
            type="button"
            onClick={() => onCancel(stale)}
            className="mb-3 inline-flex min-h-8 items-center gap-1.5 rounded-md px-1.5 text-xs font-medium text-[var(--ink-secondary)] transition-colors hover:bg-[var(--surface-canvas)] hover:text-[var(--ink-primary)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--accent)]"
          >
            <ArrowLeft size={14} aria-hidden="true" />
            Voltar para categorias
          </button>
          <h2 className="text-xl font-semibold tracking-tight text-[var(--ink-primary)]">
            {category ? "Editar categoria" : "Nova categoria"}
          </h2>
          <p className="mt-1 text-sm text-[var(--ink-secondary)]">
            {category
              ? "Ajuste a posição, os dados de exibição e as informações para buscadores."
              : "Defina o nome e o lugar na árvore; o slug e os campos de SEO ficam fáceis de ajustar abaixo."}
          </p>
        </div>

        <fieldset disabled={saving} className="min-w-0">
          <div className="grid gap-x-5 gap-y-4 sm:grid-cols-2">
            <div>
              <label htmlFor="category-name" className="block text-sm font-medium text-[var(--ink-primary)]">
                Nome
              </label>
              <input
                id="category-name"
                className={INPUT + " mt-1.5"}
                autoFocus
                required
                maxLength={255}
                placeholder="Ex.: Camisetas manga longa"
                value={name}
                onChange={(e) => setName(e.target.value)}
              />
            </div>

            <div>
              <div className="flex items-center justify-between gap-2">
                <label htmlFor="category-slug" className="text-sm font-medium text-[var(--ink-primary)]">
                  Slug
                </label>
                {category ? (
                  <span className="rounded-full bg-[var(--surface-nav)] px-2 py-0.5 text-[11px] font-medium text-[var(--ink-secondary)]">
                    Preservado ao renomear
                  </span>
                ) : slug === undefined ? (
                  <span className="rounded-full bg-[var(--accent-soft)] px-2 py-0.5 text-[11px] font-medium text-[var(--accent)]">
                    Automático
                  </span>
                ) : (
                  <button
                    type="button"
                    onClick={() => setSlug(undefined)}
                    className="inline-flex items-center gap-1 rounded-md px-1.5 py-0.5 text-[11px] font-medium text-[var(--accent)] transition-colors hover:bg-[var(--accent-soft)] focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-[var(--accent)]"
                  >
                    <RotateCcw size={12} aria-hidden="true" />
                    Usar do nome
                  </button>
                )}
              </div>
              <input
                id="category-slug"
                className={INPUT + " mt-1.5 font-mono"}
                required
                maxLength={255}
                pattern="[a-z0-9]+(-[a-z0-9]+)*"
                placeholder="Gerado automaticamente pelo nome"
                aria-describedby="slug-hint"
                value={effectiveSlug}
                onChange={(e) => setSlug(e.target.value)}
              />
              <p id="slug-hint" className="mt-1.5 space-y-0.5 text-xs leading-relaxed text-[var(--ink-tertiary)]">
                <span className="block font-mono text-[var(--ink-secondary)]">
                  Endereço: /categoria/{effectiveSlug || "sua-categoria"}
                </span>
                <span className="block">
                  {category
                    ? "Renomear a categoria não muda o slug para evitar links quebrados nos buscadores."
                    : "Gerado automaticamente a partir do nome. Edite apenas se quiser outra URL (minúsculas, números e hífens)."}
                </span>
              </p>
            </div>

            <div>
              <label htmlFor="category-parent" className="block text-sm font-medium text-[var(--ink-primary)]">
                Categoria pai
              </label>
              <select
                id="category-parent"
                className={INPUT + " mt-1.5"}
                name="parentId"
                defaultValue={category?.parentId ?? ""}
              >
                <option value="">Sem categoria pai</option>
                {parents.map(({ item, path }) => (
                  <option key={item.id} value={item.id}>{path}</option>
                ))}
              </select>
            </div>

            <div>
              <label htmlFor="category-order" className="block text-sm font-medium text-[var(--ink-primary)]">
                Ordem de exibição
              </label>
              <input
                id="category-order"
                className={INPUT + " mt-1.5 tabular-nums"}
                name="displayOrder"
                type="number"
                required
                min={0}
                max={2147483647}
                aria-describedby="order-hint"
                defaultValue={category?.displayOrder ?? 0}
              />
              <p id="order-hint" className="mt-1.5 text-xs text-[var(--ink-tertiary)]">
                Menor número aparece primeiro entre categorias do mesmo nível.
              </p>
            </div>

            <div className="sm:col-span-2 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] px-3.5 py-3">
              <label className="inline-flex min-h-6 items-center gap-2.5 text-sm font-medium text-[var(--ink-primary)]">
                <input
                  type="checkbox"
                  className="size-4 rounded accent-[var(--accent)]"
                  name="active"
                  aria-describedby="active-hint"
                  defaultChecked={category?.active ?? true}
                />
                Categoria ativa
              </label>
              <p id="active-hint" className="mt-1 pl-6.5 text-xs text-[var(--ink-tertiary)]">
                Categorias inativas não aparecem na loja, mas continuam no painel e no histórico. Para inativar, mova ou arquive antes os produtos ativos vinculados a ela ou às suas subcategorias.
              </p>
            </div>
          </div>

          <section className="mt-6 border-t border-[var(--border-hairline)] pt-6" aria-labelledby="category-seo-heading">
            <div className="mb-4">
              <div className="flex flex-wrap items-center gap-2">
                <h3 id="category-seo-heading" className="text-base font-semibold text-[var(--ink-primary)]">
                  SEO e buscadores
                </h3>
                <span className="rounded-full bg-[var(--surface-nav)] px-2.5 py-0.5 text-xs font-medium text-[var(--ink-secondary)]">
                  Opcional
                </span>
              </div>
              <p className="mt-1 text-xs leading-relaxed text-[var(--ink-secondary)]">
                Define como esta categoria aparece no Google e ao compartilhar o link. Se ficar em branco, a loja usa o nome da categoria.
              </p>
            </div>

            <div className="mb-4 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] p-4" aria-label="Prévia no Google">
              <div className="mb-2 flex items-center gap-1.5 text-[11px] font-medium text-[var(--ink-tertiary)]">
                <Globe size={13} aria-hidden="true" />
                <span>Prévia no Google</span>
              </div>
              <p className="truncate text-xs text-[var(--ink-tertiary)]">
                sualoja.com.br › categoria › {effectiveSlug || "nova-categoria"}
              </p>
              <p className="mt-0.5 truncate text-[15px] font-medium text-[var(--accent)]">
                {previewTitle}
              </p>
              <p className="mt-0.5 line-clamp-2 text-xs leading-relaxed text-[var(--ink-secondary)]">
                {previewDescription}
              </p>
            </div>

            <div className="space-y-4">
              <div>
                <div className="flex flex-wrap items-baseline justify-between gap-2">
                  <label htmlFor="category-seo-title" className="text-sm font-medium text-[var(--ink-primary)]">
                    Título SEO
                  </label>
                  <span className="tabular-nums text-[11px] text-[var(--ink-muted)]">
                    {seoTitle.length}/255 · ideal até 60
                  </span>
                </div>
                <input
                  id="category-seo-title"
                  className={INPUT + " mt-1.5"}
                  name="seoTitle"
                  maxLength={255}
                  placeholder="Se vazio, usa o nome da categoria"
                  value={seoTitle}
                  onChange={(e) => setSeoTitle(e.target.value)}
                />
              </div>

              <div>
                <div className="flex flex-wrap items-baseline justify-between gap-2">
                  <label htmlFor="category-seo-description" className="text-sm font-medium text-[var(--ink-primary)]">
                    Descrição SEO
                  </label>
                  <span className="tabular-nums text-[11px] text-[var(--ink-muted)]">
                    {seoDescription.length}/500 · ideal até 160
                  </span>
                </div>
                <textarea
                  id="category-seo-description"
                  className={INPUT + " mt-1.5"}
                  name="seoDescription"
                  rows={3}
                  maxLength={500}
                  placeholder="Resumo curto para aparecer abaixo do link no Google e no WhatsApp"
                  value={seoDescription}
                  onChange={(e) => setSeoDescription(e.target.value)}
                />
              </div>
            </div>
          </section>
        </fieldset>

        {error && (
          <p
            role="alert"
            className="mt-4 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
          >
            {error}
          </p>
        )}

        <div className="mt-6 flex flex-wrap justify-end gap-3 border-t border-[var(--border-hairline)] pt-5">
          <button type="button" className={SECONDARY} disabled={saving} onClick={() => onCancel(stale)}>
            Cancelar
          </button>
          <button className={PRIMARY} disabled={saving}>
            {saving ? "Salvando…" : "Salvar categoria"}
          </button>
        </div>
      </form>
      {category && (
        <div className={PANEL + " wrap-anywhere"}>
          <EntityHistory id={category.id} load={loadCategoryHistory} fieldLabels={FIELDS} />
        </div>
      )}
    </div>
  );
}
