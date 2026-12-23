import type { components, paths } from "@open-commerce/api-client";
import { useCallback, useEffect, useState } from "react";
import { getApi } from "../lib/api";
import { FieldChanges } from "./FieldChanges";
import { formatDateTime } from "./format";

export type EntityRevision = components["schemas"]["EntityRevision"];

/** Every API path shaped `/{id}/history` that answers with the shared EntityRevision list. */
export type HistoryEndpoint = {
  [P in keyof paths]: paths[P] extends {
    get: { responses: { 200: { content: { "application/json": EntityRevision[] } } } };
  }
    ? P
    : never;
}[keyof paths];

export interface EntityHistoryProps {
  /** History route of the record type, e.g. "/api/admin/users/{id}/history". */
  endpoint: HistoryEndpoint;
  id: string;
  fieldLabels?: Readonly<Record<string, string>>;
  title?: string;
}

const KIND_LABELS: Record<EntityRevision["kind"], string> = {
  CREATED: "Criado",
  UPDATED: "Alterado",
  DELETED: "Removido",
};

type State =
  | { status: "loading" }
  | { status: "error" }
  | { status: "ready"; revisions: EntityRevision[] };

/** Change history of any audited record: who changed it, when, and each field before and after. */
export function EntityHistory({ endpoint, id, fieldLabels, title = "Histórico de alterações" }: EntityHistoryProps) {
  const [state, setState] = useState<State>({ status: "loading" });
  const [attempt, setAttempt] = useState(0);

  const reload = useCallback(() => {
    setState({ status: "loading" });
    setAttempt((current) => current + 1);
  }, []);

  useEffect(() => {
    let cancelled = false;

    getApi()
      .GET(endpoint, { params: { path: { id } } })
      .then(({ data }) => {
        if (cancelled) return;
        setState(data ? { status: "ready", revisions: data } : { status: "error" });
      })
      .catch(() => {
        if (!cancelled) setState({ status: "error" });
      });

    return () => {
      cancelled = true;
    };
  }, [endpoint, id, attempt]);

  return (
    <section aria-labelledby="entity-history-title" className="flex flex-col gap-3">
      <h3 id="entity-history-title" className="text-base font-semibold text-[var(--ink-primary)]">
        {title}
      </h3>

      {state.status === "loading" && <p className="text-sm text-[var(--ink-secondary)]">Carregando histórico…</p>}

      {state.status === "error" && (
        <div className="flex flex-col items-start gap-2">
          <p role="alert" className="text-sm font-medium text-red-700">
            Não foi possível carregar o histórico.
          </p>
          <button
            type="button"
            onClick={reload}
            className="inline-flex min-h-10 items-center rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3.5 py-2 text-[13px] font-medium text-[var(--ink-primary)] transition-colors hover:bg-[var(--surface-subtle)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]"
          >
            Tentar novamente
          </button>
        </div>
      )}

      {state.status === "ready" && state.revisions.length === 0 && (
        <p role="status" className="text-sm text-[var(--ink-secondary)]">
          Nenhuma alteração registrada.
        </p>
      )}

      {state.status === "ready" && state.revisions.length > 0 && (
        <ol className="flex flex-col gap-3">
          {state.revisions.map((revision) => (
            <li
              key={revision.revision}
              className="rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-card)] p-3"
            >
              <p className="mb-2 text-[13px] text-[var(--ink-secondary)]">
                <span className="font-semibold text-[var(--ink-primary)]">{KIND_LABELS[revision.kind]}</span>
                {" em "}
                <time dateTime={revision.changedAt}>{formatDateTime(revision.changedAt)}</time>
                {" por "}
                <span className="font-medium text-[var(--ink-primary)]">{revision.changedBy}</span>
              </p>
              <FieldChanges changes={revision.changes} fieldLabels={fieldLabels} />
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}
