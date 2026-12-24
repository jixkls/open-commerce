import type { components, paths } from "@open-commerce/api-client";
import { useEffect, useId, useState } from "react";
import type { FormEvent } from "react";
import { FieldChanges } from "../history/FieldChanges";
import { ACTION_LABELS, ENTITY_LABELS, formatDateTime } from "../history/format";
import { getApi } from "../lib/api";

type AuditLogPage = components["schemas"]["AuditLogPageResponse"];
type AuditQuery = NonNullable<paths["/api/admin/audit"]["get"]["parameters"]["query"]>;

const PAGE_SIZE = 20;

interface Filters {
  author: string;
  entityType: string;
  action: string;
  from: string;
  to: string;
}

const EMPTY_FILTERS: Filters = { author: "", entityType: "", action: "", from: "", to: "" };

type State =
  | { status: "loading" }
  | { status: "error" }
  | { status: "ready"; result: AuditLogPage };

function toInstant(localDateTime: string): string | undefined {
  return localDateTime ? new Date(localDateTime).toISOString() : undefined;
}

function toEndOfMinute(localDateTime: string): string | undefined {
  if (!localDateTime) return undefined;
  const end = new Date(localDateTime);
  end.setSeconds(0, 0);
  end.setMinutes(end.getMinutes() + 1);
  return end.toISOString();
}

function isRangeInverted(filters: Filters): boolean {
  return filters.from !== "" && filters.to !== "" && new Date(filters.from) > new Date(filters.to);
}

function toQuery(filters: Filters, page: number): AuditQuery {
  return {
    author: filters.author.trim() || undefined,
    entityType: filters.entityType.trim() || undefined,
    action: filters.action.trim().toUpperCase() || undefined,
    from: toInstant(filters.from),
    to: toEndOfMinute(filters.to),
    page,
    size: PAGE_SIZE,
  };
}

const INPUT_CLASS =
  "min-h-10 w-full rounded-md border border-[var(--border-strong)] bg-[var(--surface-card)] px-3 text-sm text-[var(--ink-primary)] focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-[var(--accent)]";
const BUTTON_CLASS =
  "inline-flex min-h-10 items-center rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3.5 py-2 text-[13px] font-medium text-[var(--ink-primary)] transition-colors hover:bg-[var(--surface-subtle)] disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]";

export function AuditLogPage() {
  const rangeErrorId = useId();
  const [draft, setDraft] = useState<Filters>(EMPTY_FILTERS);
  const [rangeInverted, setRangeInverted] = useState(false);
  const [request, setRequest] = useState({ filters: EMPTY_FILTERS, page: 0 });
  const [state, setState] = useState<State>({ status: "loading" });
  const page = request.page;

  useEffect(() => {
    let cancelled = false;

    getApi()
      .GET("/api/admin/audit", { params: { query: toQuery(request.filters, request.page) } })
      .then(({ data }) => {
        if (cancelled) return;
        setState(data ? { status: "ready", result: data } : { status: "error" });
      })
      .catch(() => {
        if (!cancelled) setState({ status: "error" });
      });

    return () => {
      cancelled = true;
    };
  }, [request]);

  function load(filters: Filters, nextPage: number) {
    setState({ status: "loading" });
    setRequest({ filters, page: nextPage });
  }

  function applyFilters(event: FormEvent) {
    event.preventDefault();
    const inverted = isRangeInverted(draft);
    setRangeInverted(inverted);
    if (!inverted) load(draft, 0);
  }

  function clearFilters() {
    setDraft(EMPTY_FILTERS);
    setRangeInverted(false);
    load(EMPTY_FILTERS, 0);
  }

  function field(name: keyof Filters, label: string, type = "text") {
    const invalid = rangeInverted && (name === "from" || name === "to");
    return (
      <label className="flex flex-col gap-1 text-[13px] font-medium text-[var(--ink-secondary)]">
        {label}
        <input
          type={type}
          name={name}
          value={draft[name]}
          onChange={(event) => setDraft((current) => ({ ...current, [name]: event.target.value }))}
          aria-invalid={invalid || undefined}
          aria-describedby={invalid ? rangeErrorId : undefined}
          className={INPUT_CLASS}
        />
      </label>
    );
  }

  return (
    <div className="flex flex-col gap-5">
      <div>
        <h2 className="text-xl font-semibold tracking-tight text-[var(--ink-primary)]">Auditoria</h2>
        <p className="text-sm text-[var(--ink-secondary)]">
          Quem fez o quê no painel, quando, e o valor antes e depois. Os registros não podem ser alterados.
        </p>
      </div>

      <form
        role="search"
        aria-label="Filtros da auditoria"
        onSubmit={applyFilters}
        className="grid gap-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-4 sm:grid-cols-2 lg:grid-cols-5"
      >
        {field("author", "Autor (nome ou e-mail)")}
        {field("entityType", "Tipo de registro")}
        {field("action", "Ação")}
        {field("from", "De", "datetime-local")}
        {field("to", "Até", "datetime-local")}
        {rangeInverted && (
          <p id={rangeErrorId} role="alert" className="text-sm font-medium text-red-700 sm:col-span-2 lg:col-span-5">
            A data inicial deve ser anterior ou igual à data final.
          </p>
        )}
        <div className="flex gap-2 sm:col-span-2 lg:col-span-5">
          <button type="submit" className={BUTTON_CLASS}>
            Filtrar
          </button>
          <button type="button" onClick={clearFilters} className={BUTTON_CLASS}>
            Limpar filtros
          </button>
        </div>
      </form>

      {state.status === "loading" && <p className="text-sm text-[var(--ink-secondary)]">Carregando auditoria…</p>}

      {state.status === "error" && (
        <div className="flex flex-col items-start gap-2">
          <p role="alert" className="text-sm font-medium text-red-700">
            Não foi possível carregar a auditoria.
          </p>
          <button type="button" onClick={() => load(request.filters, page)} className={BUTTON_CLASS}>
            Tentar novamente
          </button>
        </div>
      )}

      {state.status === "ready" && state.result.items.length === 0 && (
        <p role="status" className="text-sm text-[var(--ink-secondary)]">
          Nenhum registro encontrado.
        </p>
      )}

      {state.status === "ready" && state.result.items.length > 0 && (
        <>
          <div className="overflow-x-auto rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)]">
            <table className="w-full min-w-[48rem] text-left text-sm">
              <caption className="sr-only">Registros de auditoria</caption>
              <thead className="border-b border-[var(--border-hairline)] text-[12px] text-[var(--ink-tertiary)]">
                <tr>
                  <th scope="col" className="px-3 py-2 font-medium">Data</th>
                  <th scope="col" className="px-3 py-2 font-medium">Autor</th>
                  <th scope="col" className="px-3 py-2 font-medium">Ação</th>
                  <th scope="col" className="px-3 py-2 font-medium">Registro</th>
                  <th scope="col" className="w-2/5 px-3 py-2 font-medium">Antes e depois</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--border-hairline)] align-top">
                {state.result.items.map((entry) => (
                  <tr key={entry.id}>
                    <td className="px-3 py-2 whitespace-nowrap text-[var(--ink-secondary)]">
                      <time dateTime={entry.occurredAt}>{formatDateTime(entry.occurredAt)}</time>
                    </td>
                    <td className="px-3 py-2">
                      <span className="block font-medium text-[var(--ink-primary)]">{entry.authorName}</span>
                      <span className="block text-[12px] text-[var(--ink-tertiary)] wrap-anywhere">{entry.authorEmail}</span>
                    </td>
                    <td className="px-3 py-2 text-[var(--ink-primary)]">
                      {ACTION_LABELS[entry.action] ?? entry.action}
                    </td>
                    <td className="px-3 py-2 text-[var(--ink-secondary)]">
                      <span className="block">{ENTITY_LABELS[entry.entityType] ?? entry.entityType}</span>
                      {entry.entityId && (
                        <span className="block font-mono text-[11px] text-[var(--ink-tertiary)] wrap-anywhere">
                          {entry.entityId}
                        </span>
                      )}
                    </td>
                    <td className="px-3 py-2">
                      <FieldChanges changes={entry.changes} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <nav aria-label="Paginação da auditoria" className="flex items-center gap-3 text-sm text-[var(--ink-secondary)]">
            <button
              type="button"
              disabled={page === 0}
              onClick={() => load(request.filters, page - 1)}
              className={BUTTON_CLASS}
            >
              Anterior
            </button>
            <span>
              Página {state.result.page + 1} de {Math.max(state.result.totalPages, 1)} · {state.result.totalItems}{" "}
              {state.result.totalItems === 1 ? "registro" : "registros"}
            </span>
            <button
              type="button"
              disabled={page + 1 >= state.result.totalPages}
              onClick={() => load(request.filters, page + 1)}
              className={BUTTON_CLASS}
            >
              Próxima
            </button>
          </nav>
        </>
      )}
    </div>
  );
}
