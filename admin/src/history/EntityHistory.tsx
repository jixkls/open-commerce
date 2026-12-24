import { useCallback, useEffect, useId, useRef, useState } from "react";
import { FieldChanges } from "./FieldChanges";
import type { FieldChange } from "./FieldChanges";
import { formatDateTime } from "./format";

export interface EntityRevision {
  revision: number;
  changedAt: string;
  changedBy: string;
  kind: "CREATED" | "UPDATED" | "DELETED";
  changes: FieldChange[];
}

export interface EntityHistoryProps {
  id: string;
  load: (id: string) => Promise<EntityRevision[]>;
  fieldLabels?: Readonly<Record<string, string>>;
  title?: string;
}

const KIND_LABELS: Record<EntityRevision["kind"], string> = {
  CREATED: "Criado",
  UPDATED: "Alterado",
  DELETED: "Removido",
};

type State = { id: string } & (
  | { status: "loading" }
  | { status: "error" }
  | { status: "ready"; revisions: EntityRevision[] }
);

export function EntityHistory({ id, load, fieldLabels, title = "Histórico de alterações" }: EntityHistoryProps) {
  const titleId = useId();
  const [loaded, setLoaded] = useState<State>({ id, status: "loading" });
  const [attempt, setAttempt] = useState(0);
  const loadRef = useRef(load);

  useEffect(() => {
    loadRef.current = load;
  });

  const state: State = loaded.id === id ? loaded : { id, status: "loading" };

  const reload = useCallback(() => {
    setLoaded({ id, status: "loading" });
    setAttempt((current) => current + 1);
  }, [id]);

  useEffect(() => {
    let cancelled = false;

    loadRef
      .current(id)
      .then((revisions) => {
        if (!cancelled) setLoaded({ id, status: "ready", revisions });
      })
      .catch(() => {
        if (!cancelled) setLoaded({ id, status: "error" });
      });

    return () => {
      cancelled = true;
    };
  }, [id, attempt]);

  return (
    <section aria-labelledby={titleId} className="flex flex-col gap-3">
      <h3 id={titleId} className="text-base font-semibold text-[var(--ink-primary)]">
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
