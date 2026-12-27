import { ArrowRight, ArrowRightLeft, Pencil, Plus, Power, Search, X } from "lucide-react";
import { useCallback, useEffect, useState } from "react";
import type { FormEvent } from "react";
import { getApi } from "../lib/api";

interface RedirectItem {
  id: string;
  sourcePath: string;
  targetPath: string;
  hitCount: number;
  active: boolean;
  createdAt?: string;
  updatedAt?: string;
}

type StatusFilter = "all" | "active" | "inactive";

interface ProblemPayload {
  type?: string;
  detail?: string;
  title?: string;
}

const INPUT_CLASS =
  "min-h-10 w-full rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3 py-2 text-sm text-[var(--ink-primary)] placeholder:text-[var(--ink-muted)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--accent)]";

const NUMBER_FORMATTER = new Intl.NumberFormat("pt-BR");

const ERROR_MESSAGES: Record<string, string> = {
  "invalid-redirect-path":
    "Caminho inválido. Use apenas caminhos internos começando com '/', sem '//', host, esquema, fragmentos ou espaços.",
  "redirect-source-duplicate": "Já existe um redirecionamento cadastrado para esse caminho antigo.",
  "redirect-loop": "Essa regra criaria um loop de redirecionamento (ex.: A → A ou A → B → A).",
  "redirect-chain": "Essa regra criaria uma cadeia de redirecionamentos (ex.: A → B e B → C).",
  "redirect-not-found": "Redirecionamento não encontrado. Atualize a lista e tente novamente.",
  "validation-error": "Preencha o caminho antigo e o caminho de destino corretamente.",
};

function translateProblem(error: unknown, fallback: string): string {
  if (error && typeof error === "object") {
    const problem = error as ProblemPayload;
    if (typeof problem.type === "string") {
      const code = problem.type.split("/").pop() ?? "";
      if (code in ERROR_MESSAGES) {
        return ERROR_MESSAGES[code];
      }
    }
  }
  return fallback;
}

function toRedirectItem(raw: {
  id?: string;
  sourcePath?: string;
  targetPath?: string;
  hitCount?: number;
  active?: boolean;
  createdAt?: string;
  updatedAt?: string;
}): RedirectItem | null {
  if (!raw.id || !raw.sourcePath || !raw.targetPath) return null;
  return {
    id: raw.id,
    sourcePath: raw.sourcePath,
    targetPath: raw.targetPath,
    hitCount: raw.hitCount ?? 0,
    active: raw.active ?? true,
    createdAt: raw.createdAt,
    updatedAt: raw.updatedAt,
  };
}

export function RedirectsPage() {
  const [items, setItems] = useState<RedirectItem[]>([]);
  const [loadState, setLoadState] = useState<"loading" | "ready" | "error">("loading");
  const [reloadAttempt, setReloadAttempt] = useState(0);
  const [search, setSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState<StatusFilter>("all");
  const [actionError, setActionError] = useState<string>();
  const [togglingId, setTogglingId] = useState<string>();

  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState<RedirectItem | null>(null);
  const [sourcePath, setSourcePath] = useState("");
  const [targetPath, setTargetPath] = useState("");
  const [active, setActive] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [formError, setFormError] = useState<string>();

  const reloadRedirects = useCallback(() => {
    setLoadState("loading");
    setActionError(undefined);
    setReloadAttempt((current) => current + 1);
  }, []);

  useEffect(() => {
    let cancelled = false;

    getApi()
      .GET("/api/admin/redirects")
      .then(({ data, error }) => {
        if (cancelled) return;
        if (error || !data) {
          setLoadState("error");
          return;
        }
        setItems(data.map(toRedirectItem).filter((item): item is RedirectItem => item !== null));
        setLoadState("ready");
      })
      .catch(() => {
        if (!cancelled) setLoadState("error");
      });

    return () => {
      cancelled = true;
    };
  }, [reloadAttempt]);

  useEffect(() => {
    if (!modalOpen) return;
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        setModalOpen(false);
      }
    }
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [modalOpen]);

  function openCreateModal() {
    setEditing(null);
    setSourcePath("");
    setTargetPath("");
    setActive(true);
    setFormError(undefined);
    setModalOpen(true);
  }

  function openEditModal(item: RedirectItem) {
    setEditing(item);
    setSourcePath(item.sourcePath);
    setTargetPath(item.targetPath);
    setActive(item.active);
    setFormError(undefined);
    setModalOpen(true);
  }

  function closeModal() {
    if (submitting) return;
    setModalOpen(false);
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitting(true);
    setFormError(undefined);

    try {
      const api = getApi();
      let savedData:
        | {
            id?: string;
            sourcePath?: string;
            targetPath?: string;
            hitCount?: number;
            active?: boolean;
            createdAt?: string;
            updatedAt?: string;
          }
        | undefined;
      let requestError: unknown;

      if (editing) {
        const res = await api.PUT("/api/admin/redirects/{id}", {
          params: { path: { id: editing.id } },
          body: { sourcePath, targetPath, active },
        });
        savedData = res.data;
        requestError = res.error;
      } else {
        const res = await api.POST("/api/admin/redirects", {
          body: { sourcePath, targetPath, active },
        });
        savedData = res.data;
        requestError = res.error;
      }

      if (requestError || !savedData) {
        setFormError(
          translateProblem(
            requestError,
            "Não foi possível salvar o redirecionamento. Tente novamente.",
          ),
        );
        setSubmitting(false);
        return;
      }

      const saved = toRedirectItem(savedData);
      if (saved) {
        setItems((current) =>
          editing
            ? current.map((entry) => (entry.id === saved.id ? saved : entry))
            : [saved, ...current],
        );
      } else {
        reloadRedirects();
      }
      setSubmitting(false);
      setModalOpen(false);
    } catch {
      setFormError("Não foi possível salvar o redirecionamento. Tente novamente.");
      setSubmitting(false);
    }
  }

  async function handleToggleStatus(item: RedirectItem) {
    setTogglingId(item.id);
    setActionError(undefined);

    try {
      const { data, error } = await getApi().PATCH("/api/admin/redirects/{id}/status", {
        params: { path: { id: item.id } },
        body: { active: !item.active },
      });

      if (error || !data) {
        setActionError(
          translateProblem(
            error,
            "Não foi possível alterar o status do redirecionamento.",
          ),
        );
        return;
      }

      const updated = toRedirectItem(data);
      if (updated) {
        setItems((current) =>
          current.map((entry) => (entry.id === updated.id ? updated : entry)),
        );
      }
    } catch {
      setActionError("Não foi possível alterar o status do redirecionamento.");
    } finally {
      setTogglingId(undefined);
    }
  }

  const normalizedTerm = search.trim().toLowerCase();
  const filteredItems = items.filter((item) => {
    if (statusFilter === "active" && !item.active) return false;
    if (statusFilter === "inactive" && item.active) return false;
    if (!normalizedTerm) return true;
    return (
      item.sourcePath.toLowerCase().includes(normalizedTerm) ||
      item.targetPath.toLowerCase().includes(normalizedTerm)
    );
  });

  const activeCount = items.filter((item) => item.active).length;

  return (
    <div className="space-y-5">
      <div className="flex flex-col gap-4 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 sm:flex-row sm:items-center sm:justify-between sm:p-6">
        <div className="flex items-start gap-3">
          <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-[var(--accent-soft)] text-[var(--accent)]">
            <ArrowRightLeft className="h-5 w-5" aria-hidden="true" />
          </span>
          <div className="flex flex-col gap-0.5">
            <span className="text-[12px] font-medium text-[var(--ink-tertiary)]">Conteúdo</span>
            <h2 className="text-xl font-semibold tracking-tight text-[var(--ink-primary)]">
              Redirecionamentos 301
            </h2>
            <p className="text-sm text-[var(--ink-secondary)]">
              Mapeie URLs antigas para novos caminhos internos sem perder o posicionamento nos buscadores.
            </p>
          </div>
        </div>

        <button
          type="button"
          onClick={openCreateModal}
          className="inline-flex min-h-10 shrink-0 items-center justify-center gap-2 rounded-lg bg-[var(--accent)] px-4 py-2 text-[13px] font-medium text-[var(--surface-card)] transition-opacity hover:opacity-90 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]"
        >
          <Plus className="h-4 w-4" aria-hidden="true" />
          Novo redirecionamento
        </button>
      </div>

      {actionError && (
        <div
          role="alert"
          className="flex items-start justify-between gap-3 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
        >
          <span>{actionError}</span>
          <button
            type="button"
            aria-label="Fechar aviso"
            onClick={() => setActionError(undefined)}
            className="shrink-0 rounded p-0.5 text-red-700 hover:bg-red-100"
          >
            <X className="h-4 w-4" aria-hidden="true" />
          </button>
        </div>
      )}

      <div className="rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)]">
        <div className="flex flex-col gap-3 border-b border-[var(--border-hairline)] p-4 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex flex-1 flex-col gap-3 sm:flex-row sm:items-center">
            <label className="relative flex min-h-10 flex-1 items-center sm:max-w-sm">
              <Search
                className="pointer-events-none absolute left-3 h-4 w-4 text-[var(--ink-muted)]"
                aria-hidden="true"
              />
              <input
                type="search"
                aria-label="Buscar redirecionamentos"
                placeholder="Buscar por caminho antigo ou destino"
                value={search}
                onChange={(event) => setSearch(event.target.value)}
                className="min-h-10 w-full rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] py-2 pl-9 pr-3 text-sm text-[var(--ink-primary)] placeholder:text-[var(--ink-muted)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--accent)]"
              />
            </label>

            <div role="group" aria-label="Filtrar por status" className="inline-flex rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] p-0.5">
              {(
                [
                  { id: "all", label: "Todos" },
                  { id: "active", label: "Ativos" },
                  { id: "inactive", label: "Inativos" },
                ] as const
              ).map((option) => {
                const selected = statusFilter === option.id;
                return (
                  <button
                    key={option.id}
                    type="button"
                    aria-pressed={selected}
                    onClick={() => setStatusFilter(option.id)}
                    className={`rounded-md px-3 py-1.5 text-[13px] font-medium transition-colors ${
                      selected
                        ? "bg-[var(--surface-card)] text-[var(--ink-primary)] shadow-xs"
                        : "text-[var(--ink-secondary)] hover:text-[var(--ink-primary)]"
                    }`}
                  >
                    {option.label}
                  </button>
                );
              })}
            </div>
          </div>

          {loadState === "ready" && (
            <p className="text-[13px] text-[var(--ink-tertiary)] tabular-nums">
              {activeCount} {activeCount === 1 ? "ativo" : "ativos"} de {items.length}
            </p>
          )}
        </div>

        {loadState === "loading" && (
          <div className="p-8 text-center text-sm text-[var(--ink-secondary)]">
            Carregando redirecionamentos…
          </div>
        )}

        {loadState === "error" && (
          <div className="flex flex-col items-center gap-3 p-8 text-center">
            <p role="alert" className="text-sm font-medium text-red-700">
              Não foi possível carregar os redirecionamentos.
            </p>
            <button
              type="button"
              onClick={reloadRedirects}
              className="inline-flex min-h-10 items-center rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3.5 py-2 text-[13px] font-medium text-[var(--ink-primary)] transition-colors hover:bg-[var(--surface-subtle)]"
            >
              Tentar novamente
            </button>
          </div>
        )}

        {loadState === "ready" && items.length === 0 && (
          <div className="flex flex-col items-center gap-3 px-6 py-12 text-center">
            <span className="flex h-11 w-11 items-center justify-center rounded-full bg-[var(--surface-nav)] text-[var(--ink-secondary)]">
              <ArrowRightLeft className="h-5 w-5" aria-hidden="true" />
            </span>
            <div className="space-y-1">
              <h3 className="text-base font-semibold text-[var(--ink-primary)]">
                Nenhum redirecionamento cadastrado
              </h3>
              <p className="max-w-md text-sm text-[var(--ink-secondary)]">
                Adicione regras de redirecionamento 301 para enviar visitantes e buscadores das URLs antigas às novas.
              </p>
            </div>
            <button
              type="button"
              onClick={openCreateModal}
              className="mt-1 inline-flex min-h-10 items-center gap-2 rounded-lg bg-[var(--accent)] px-4 py-2 text-[13px] font-medium text-[var(--surface-card)] transition-opacity hover:opacity-90"
            >
              <Plus className="h-4 w-4" aria-hidden="true" />
              Criar primeiro redirecionamento
            </button>
          </div>
        )}

        {loadState === "ready" && items.length > 0 && filteredItems.length === 0 && (
          <p role="status" className="p-8 text-center text-sm text-[var(--ink-secondary)]">
            Nenhum redirecionamento encontrado para os filtros aplicados.
          </p>
        )}

        {loadState === "ready" && filteredItems.length > 0 && (
          <div className="overflow-x-auto">
            <table className="w-full border-collapse text-left text-sm">
              <thead>
                <tr className="border-b border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-[12px] font-medium text-[var(--ink-tertiary)]">
                  <th scope="col" className="px-4 py-3">Caminho antigo</th>
                  <th scope="col" className="px-4 py-3">Destino (301)</th>
                  <th scope="col" className="px-4 py-3 text-right">Acessos</th>
                  <th scope="col" className="px-4 py-3">Status</th>
                  <th scope="col" className="px-4 py-3 text-right">Ações</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--border-hairline)]">
                {filteredItems.map((item) => (
                  <tr key={item.id} className="hover:bg-[var(--surface-canvas)]/60">
                    <td className="max-w-xs px-4 py-3 font-mono text-[13px] text-[var(--ink-primary)] break-all">
                      {item.sourcePath}
                    </td>
                    <td className="max-w-xs px-4 py-3 font-mono text-[13px] text-[var(--ink-secondary)] break-all">
                      <span className="inline-flex items-center gap-1.5">
                        <ArrowRight className="h-3.5 w-3.5 shrink-0 text-[var(--ink-muted)]" aria-hidden="true" />
                        <span>{item.targetPath}</span>
                      </span>
                    </td>
                    <td className="px-4 py-3 text-right text-[13px] font-medium text-[var(--ink-primary)] tabular-nums">
                      {NUMBER_FORMATTER.format(item.hitCount)}
                    </td>
                    <td className="px-4 py-3">
                      <span
                        className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-[12px] font-medium ${
                          item.active
                            ? "bg-emerald-50 text-emerald-700"
                            : "bg-[var(--surface-nav)] text-[var(--ink-secondary)]"
                        }`}
                      >
                        {item.active ? "Ativo" : "Inativo"}
                      </span>
                    </td>
                    <td className="px-4 py-3">
                      <div className="flex items-center justify-end gap-1.5">
                        <button
                          type="button"
                          onClick={() => openEditModal(item)}
                          aria-label={`Editar ${item.sourcePath}`}
                          className="inline-flex min-h-8 items-center gap-1 rounded-md border border-[var(--border-hairline)] bg-[var(--surface-card)] px-2.5 py-1 text-[12px] font-medium text-[var(--ink-primary)] hover:bg-[var(--surface-subtle)]"
                        >
                          <Pencil className="h-3.5 w-3.5" aria-hidden="true" />
                          Editar
                        </button>
                        <button
                          type="button"
                          disabled={togglingId === item.id}
                          onClick={() => void handleToggleStatus(item)}
                          aria-label={`${item.active ? "Desativar" : "Ativar"} ${item.sourcePath}`}
                          className="inline-flex min-h-8 items-center gap-1 rounded-md border border-[var(--border-hairline)] bg-[var(--surface-card)] px-2.5 py-1 text-[12px] font-medium text-[var(--ink-secondary)] hover:bg-[var(--surface-subtle)] disabled:opacity-60"
                        >
                          <Power className="h-3.5 w-3.5" aria-hidden="true" />
                          {item.active ? "Desativar" : "Ativar"}
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {modalOpen && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-[var(--ink-primary)]/40 p-4"
          onClick={closeModal}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="redirect-modal-title"
            className="w-full max-w-lg rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 shadow-xl"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="mb-4 flex items-center justify-between gap-4">
              <h3
                id="redirect-modal-title"
                className="text-lg font-semibold text-[var(--ink-primary)]"
              >
                {editing ? "Editar redirecionamento" : "Novo redirecionamento"}
              </h3>
              <button
                type="button"
                aria-label="Fechar"
                onClick={closeModal}
                className="rounded-md p-1 text-[var(--ink-secondary)] hover:bg-[var(--surface-subtle)]"
              >
                <X className="h-5 w-5" aria-hidden="true" />
              </button>
            </div>

            <form onSubmit={(event) => void handleSubmit(event)} className="flex flex-col gap-4">
              <label className="flex flex-col gap-1.5 text-[13px] font-medium text-[var(--ink-primary)]">
                Caminho antigo
                <input
                  type="text"
                  required
                  autoFocus
                  placeholder="/produto-antigo"
                  value={sourcePath}
                  onChange={(event) => setSourcePath(event.target.value)}
                  className={`${INPUT_CLASS} font-mono`}
                />
                <span className="text-[12px] font-normal text-[var(--ink-tertiary)]">
                  Caminho interno sem query string. Ex.: /camiseta-preta-p
                </span>
              </label>

              <label className="flex flex-col gap-1.5 text-[13px] font-medium text-[var(--ink-primary)]">
                Caminho de destino
                <input
                  type="text"
                  required
                  placeholder="/produtos/camiseta-preta"
                  value={targetPath}
                  onChange={(event) => setTargetPath(event.target.value)}
                  className={`${INPUT_CLASS} font-mono`}
                />
                <span className="text-[12px] font-normal text-[var(--ink-tertiary)]">
                  Deve começar com / (nunca // nem URL externa). Não pode criar loop ou cadeia.
                </span>
              </label>

              <label className="inline-flex cursor-pointer items-center gap-2 text-sm text-[var(--ink-primary)]">
                <input
                  type="checkbox"
                  checked={active}
                  onChange={(event) => setActive(event.target.checked)}
                  className="h-4 w-4 rounded border-[var(--border-strong)] accent-[var(--accent)]"
                />
                Regra ativa
              </label>

              {formError && (
                <p
                  role="alert"
                  className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-800"
                >
                  {formError}
                </p>
              )}

              <div className="mt-2 flex items-center justify-end gap-2">
                <button
                  type="button"
                  onClick={closeModal}
                  disabled={submitting}
                  className="inline-flex min-h-10 items-center rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-4 py-2 text-[13px] font-medium text-[var(--ink-primary)] hover:bg-[var(--surface-subtle)] disabled:opacity-60"
                >
                  Cancelar
                </button>
                <button
                  type="submit"
                  disabled={submitting}
                  className="inline-flex min-h-10 items-center rounded-lg bg-[var(--accent)] px-4 py-2 text-[13px] font-medium text-[var(--surface-card)] hover:opacity-90 disabled:opacity-60"
                >
                  {submitting ? "Salvando…" : editing ? "Salvar alterações" : "Criar redirecionamento"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
