import type { components } from "@open-commerce/api-client";
import { CornerDownRight, FolderTree, Pencil, Plus } from "lucide-react";
import { useCallback, useEffect, useMemo, useState } from "react";
import type { FormEvent } from "react";
import { EntityHistory } from "../history/EntityHistory";
import { getApi } from "../lib/api";

type Category = components["schemas"]["AdminCategoryResponse"];

const PANEL = "rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 sm:p-6";
const INPUT = "min-h-10 w-full rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3 py-2 text-sm font-normal focus-visible:outline-2 focus-visible:outline-[var(--accent)]";
const FIELD = INPUT + " mt-1";
const BUTTON = "inline-flex min-h-10 items-center justify-center gap-2 rounded-lg px-4 text-sm font-medium focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--accent)] disabled:opacity-50";
const PRIMARY = BUTTON + " bg-[var(--accent)] text-white hover:opacity-90";
const SECONDARY = BUTTON + " border border-[var(--border-strong)] hover:bg-[var(--surface-subtle)]";

const FIELDS = {
  name: "Nome", slug: "Slug", parentId: "Categoria pai", displayOrder: "Ordem",
  seoTitle: "Título SEO", seoDescription: "Descrição SEO", active: "Ativa",
};

const ERRORS: Record<string, string> = {
  "category-slug-duplicate": "Esse slug já está em uso. Escolha outro.",
  "category-cycle": "A categoria não pode ficar abaixo dela mesma ou de uma subcategoria sua.",
  "category-not-found": "Categoria não encontrada. Atualize a página.",
  "category-conflict": "Outra pessoa alterou a categoria. Atualize a página antes de editar.",
  "validation-error": "Confira o nome, o slug e a ordem de exibição.",
};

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
        <button className={SECONDARY} onClick={reload}>Tentar novamente</button>
      </div>
    );
  }
  if (!items) return <p role="status">Carregando categorias…</p>;

  if (editing) {
    return (
      <CategoryForm
        items={items}
        category={editing === "new" ? undefined : editing}
        onCancel={() => setEditing(undefined)}
        onSaved={() => {
          setEditing(undefined);
          setSearch("");
          reload();
        }}
      />
    );
  }

  const term = search.trim().toLowerCase();
  const rows = categoryTree(items).filter(({ item }) =>
    item.name.toLowerCase().includes(term) || item.slug.includes(term),
  );

  return (
    <section className={PANEL} aria-labelledby="categories-title">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex items-center gap-3">
          <span className="rounded-lg bg-[var(--accent-soft)] p-2.5 text-[var(--accent)]">
            <FolderTree size={20} aria-hidden="true" />
          </span>
          <div>
            <p className="text-xs font-medium text-[var(--ink-tertiary)]">Catálogo</p>
            <h2 id="categories-title" className="text-xl font-semibold tracking-tight">Categorias</h2>
          </div>
        </div>
        <button className={PRIMARY} onClick={() => setEditing("new")}>
          <Plus size={16} aria-hidden="true" /> Nova categoria
        </button>
      </div>
      {items.length > 0 && (
        <input type="search" aria-label="Buscar categorias" placeholder="Buscar por nome ou slug"
          className={INPUT + " mt-5 mb-2 sm:max-w-sm"} value={search} onChange={(e) => setSearch(e.target.value)} />
      )}
      {!rows.length && (
        <p role="status" className="py-6 text-sm text-[var(--ink-secondary)]">
          {items.length ? "Nenhuma categoria encontrada." : "Nenhuma categoria cadastrada."}
        </p>
      )}
      <ul className="divide-y divide-[var(--border-hairline)]">
        {rows.map(({ item, depth, path }) => (
          <li key={item.id} className="flex items-center gap-3 py-3">
            <div className="flex min-w-0 flex-1 items-start gap-2" style={{ paddingLeft: term ? 0 : Math.min(depth, 4) * 16 }}>
              {!term && depth > 0 && <CornerDownRight size={16} aria-hidden="true" className="mt-1 shrink-0 text-[var(--ink-muted)]" />}
              <div className="min-w-0 wrap-anywhere">
                <p className="text-sm font-semibold" title={path}>{term ? path : item.name}</p>
                <p className="text-xs text-[var(--ink-tertiary)]">{item.slug}</p>
              </div>
            </div>
            <span className={item.active ? "text-xs font-medium text-emerald-800" : "text-xs text-[var(--ink-tertiary)]"}>
              {item.active ? "Ativa" : "Inativa"}
            </span>
            <button className={BUTTON + " text-[var(--accent)] hover:bg-[var(--accent-soft)]"}
              aria-label={"Editar " + path} onClick={() => setEditing(item)}>
              <Pencil size={16} aria-hidden="true" /><span className="hidden sm:inline">Editar</span>
            </button>
          </li>
        ))}
      </ul>
    </section>
  );
}

interface CategoryFormProps {
  items: Category[];
  category?: Category;
  onCancel: () => void;
  onSaved: () => void;
}

function CategoryForm({ items, category, onCancel, onSaved }: CategoryFormProps) {
  const [name, setName] = useState(category?.name ?? "");
  const [slug, setSlug] = useState(category?.slug);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const parents = categoryTree(items, category?.id);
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
      slug: slug ?? slugFromName(name),
      parentId: form.get("parentId")?.toString() || undefined,
      displayOrder: Number(form.get("displayOrder")),
      seoTitle: form.get("seoTitle")?.toString().trim() || undefined,
      seoDescription: form.get("seoDescription")?.toString().trim() || undefined,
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
        <h2 className="mb-5 text-xl font-semibold tracking-tight">{category ? "Editar categoria" : "Nova categoria"}</h2>
        <fieldset disabled={saving} className="grid min-w-0 gap-4 text-sm font-medium sm:grid-cols-2">
          <label>Nome
            <input className={FIELD} autoFocus required maxLength={255} value={name} onChange={(e) => setName(e.target.value)} />
          </label>
          <div>
            <label htmlFor="category-slug">Slug</label>
            <input id="category-slug" className={FIELD} required maxLength={255} pattern="[a-z0-9]+(-[a-z0-9]+)*"
              aria-describedby="slug-hint" value={slug ?? slugFromName(name)} onChange={(e) => setSlug(e.target.value)} />
            <span id="slug-hint" className="mt-1 block text-xs font-normal text-[var(--ink-tertiary)]">
              Parte do endereço da categoria. Use letras minúsculas sem acentos, números e hífens.
            </span>
          </div>
          <label>Categoria pai
            <select className={FIELD} name="parentId" defaultValue={category?.parentId ?? ""}>
              <option value="">Sem categoria pai</option>
              {parents.map(({ item, path }) => <option key={item.id} value={item.id}>{path}</option>)}
            </select>
          </label>
          <label>Ordem de exibição
            <input className={FIELD} name="displayOrder" type="number" required min={0} max={2147483647}
              defaultValue={category?.displayOrder ?? 0} />
          </label>
          <label className="sm:col-span-2">Título SEO
            <input className={FIELD} name="seoTitle" maxLength={255} defaultValue={category?.seoTitle ?? ""} />
          </label>
          <label className="sm:col-span-2">Descrição SEO
            <textarea className={FIELD} name="seoDescription" rows={3} maxLength={500} defaultValue={category?.seoDescription ?? ""} />
          </label>
          <label className="flex min-h-10 items-center gap-2">
            <input type="checkbox" className="size-4 accent-[var(--accent)]" name="active" defaultChecked={category?.active ?? true} />
            Categoria ativa
          </label>
        </fieldset>
        {error && <p role="alert" className="mt-3 text-sm text-red-700">{error}</p>}
        <div className="mt-5 flex flex-wrap justify-end gap-3">
          <button type="button" className={SECONDARY} disabled={saving} onClick={onCancel}>Cancelar</button>
          <button className={PRIMARY} disabled={saving}>{saving ? "Salvando…" : "Salvar categoria"}</button>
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
