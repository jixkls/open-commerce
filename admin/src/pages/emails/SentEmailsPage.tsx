import { Mail, X } from "lucide-react";
import { useEffect, useState } from "react";
import type { ChangeEvent, FormEvent, KeyboardEvent } from "react";
import type { components } from "@open-commerce/api-client";
import { useAuth } from "../../auth/AuthProvider";
import { formatDateTime } from "../../history/format";
import { getApi } from "../../lib/api";
import { EMAIL_STATUS_LABELS, templateLabel } from "./emailLabels";
import type { EmailStatus } from "./emailLabels";

type EmailLogView = components["schemas"]["EmailLogView"];

const PAGE_SIZE = 20;
const EMPTY_VALUE = "—";

const buttonClassName =
  "inline-flex min-h-10 items-center rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3.5 py-2 text-[13px] font-medium text-[var(--ink-primary)] transition-colors hover:bg-[var(--surface-subtle)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)] disabled:cursor-not-allowed disabled:opacity-50";
const inputClassName =
  "min-h-10 rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3 py-2 text-sm text-[var(--ink-primary)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]";

type ListState =
  | { status: "loading" }
  | { status: "error" }
  | { status: "ready"; items: EmailLogView[]; totalElements: number };

export function SentEmailsPage() {
  const { state: authState } = useAuth();
  const canSendTestEmail = authState.status === "authenticated" && authState.user.role === "ADMIN";

  const [statusFilter, setStatusFilter] = useState<EmailStatus | "">("");
  const [recipientDraft, setRecipientDraft] = useState("");
  const [recipientFilter, setRecipientFilter] = useState("");
  const [pageIndex, setPageIndex] = useState(0);
  const [reloadCount, setReloadCount] = useState(0);
  const [listState, setListState] = useState<ListState>({ status: "loading" });

  const [testModalOpen, setTestModalOpen] = useState(false);
  const [testRecipient, setTestRecipient] = useState("");
  const [testSending, setTestSending] = useState(false);
  const [testErrorMessage, setTestErrorMessage] = useState<string | null>(null);

  const [resendingId, setResendingId] = useState<string | null>(null);
  const [resendErrorMessage, setResendErrorMessage] = useState<string | null>(null);
  const [confirmationMessage, setConfirmationMessage] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;

    getApi()
      .GET("/api/admin/emails", {
        params: {
          query: {
            status: statusFilter || undefined,
            recipient: recipientFilter || undefined,
            page: pageIndex,
            size: PAGE_SIZE,
          },
        },
      })
      .then(({ data }) => {
        if (cancelled) return;
        setListState(
          data
            ? { status: "ready", items: data.items, totalElements: data.totalElements }
            : { status: "error" },
        );
      })
      .catch(() => {
        if (!cancelled) setListState({ status: "error" });
      });

    return () => {
      cancelled = true;
    };
  }, [statusFilter, recipientFilter, pageIndex, reloadCount]);

  useEffect(() => {
    if (!testModalOpen) return;
    function onKeyDown(event: globalThis.KeyboardEvent) {
      if (event.key === "Escape" && !testSending) {
        setTestModalOpen(false);
      }
    }
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [testModalOpen, testSending]);

  function openTestModal() {
    setTestRecipient("");
    setTestErrorMessage(null);
    setTestModalOpen(true);
  }

  function closeTestModal() {
    if (testSending) return;
    setTestModalOpen(false);
  }

  function reloadList() {
    setListState({ status: "loading" });
    setReloadCount((current) => current + 1);
  }

  // The new record is the newest one, so it is listed at the top of the first page.
  function showNewestRecords() {
    setPageIndex(0);
    reloadList();
  }

  function changeStatusFilter(value: string) {
    setListState({ status: "loading" });
    setStatusFilter(value as EmailStatus | "");
    setPageIndex(0);
  }

  function changeRecipientDraft(event: ChangeEvent<HTMLInputElement>) {
    const draft = event.target.value;
    setRecipientDraft(draft);
    if (draft === "" && recipientFilter !== "") {
      setListState({ status: "loading" });
      setRecipientFilter("");
      setPageIndex(0);
    }
  }

  function applyRecipientFilter(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key !== "Enter") return;
    const trimmedRecipient = recipientDraft.trim();
    // Same filter: the list effect does not rerun, so showing the loading state would never clear.
    if (trimmedRecipient === recipientFilter && pageIndex === 0) return;
    setListState({ status: "loading" });
    setRecipientFilter(trimmedRecipient);
    setPageIndex(0);
  }

  function changePage(offset: number) {
    setListState({ status: "loading" });
    setPageIndex((current) => current + offset);
  }

  async function sendTestEmail(event: FormEvent) {
    event.preventDefault();
    setTestSending(true);
    setTestErrorMessage(null);
    setConfirmationMessage(null);
    try {
      const { data, response } = await getApi().POST("/api/admin/emails/test", {
        body: { recipient: testRecipient },
      });
      if (response.status === 400) {
        setTestErrorMessage("Informe um e-mail válido.");
      } else if (!response.ok) {
        setTestErrorMessage("Não foi possível enviar o e-mail de teste.");
      } else {
        setTestModalOpen(false);
        setTestRecipient("");
        if (data) {
          setConfirmationMessage(`E-mail de teste registrado: ${EMAIL_STATUS_LABELS[data.status]}.`);
        }
        showNewestRecords();
      }
    } catch {
      setTestErrorMessage("Não foi possível enviar o e-mail de teste.");
    } finally {
      setTestSending(false);
    }
  }

  async function resendEmail(emailLogId: string) {
    setResendingId(emailLogId);
    setResendErrorMessage(null);
    setConfirmationMessage(null);
    try {
      const { data, response } = await getApi().POST("/api/admin/emails/{id}/resend", {
        params: { path: { id: emailLogId } },
      });
      if (response.ok) {
        if (data) {
          setConfirmationMessage(`Reenvio registrado: ${EMAIL_STATUS_LABELS[data.status]}.`);
        }
        showNewestRecords();
      } else {
        setResendErrorMessage("Não foi possível reenviar o e-mail.");
      }
    } catch {
      setResendErrorMessage("Não foi possível reenviar o e-mail.");
    } finally {
      setResendingId(null);
    }
  }

  const totalPages =
    listState.status === "ready" ? Math.max(1, Math.ceil(listState.totalElements / PAGE_SIZE)) : 1;

  return (
    <div className="flex flex-col gap-6">
      <div className="flex flex-col gap-4 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 sm:flex-row sm:items-center sm:justify-between sm:p-6">
        <div className="flex items-start gap-3">
          <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-[var(--accent-soft)] text-[var(--accent)]">
            <Mail className="h-5 w-5" aria-hidden="true" />
          </span>
          <div className="flex flex-col gap-0.5">
            <span className="text-[12px] font-medium text-[var(--ink-tertiary)]">Operação</span>
            <h2 className="text-xl font-semibold tracking-tight text-[var(--ink-primary)]">E-mails enviados</h2>
            <p className="text-sm text-[var(--ink-secondary)]">
              Acompanhe os e-mails transacionais da loja e reenvie quando precisar.
            </p>
          </div>
        </div>

        {canSendTestEmail && (
          <button
            type="button"
            onClick={openTestModal}
            className="inline-flex min-h-10 shrink-0 items-center justify-center gap-2 rounded-lg bg-[var(--accent)] px-4 py-2 text-[13px] font-medium text-[var(--surface-card)] transition-opacity hover:opacity-90 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]"
          >
            Enviar e-mail de teste
          </button>
        )}
      </div>

      <div className="flex flex-wrap items-end gap-3">
        <label className="flex flex-col gap-1 text-[12px] font-medium text-[var(--ink-tertiary)]">
          Status
          <select
            value={statusFilter}
            onChange={(event) => changeStatusFilter(event.target.value)}
            className={inputClassName}
          >
            <option value="">Todos</option>
            {Object.entries(EMAIL_STATUS_LABELS).map(([code, label]) => (
              <option key={code} value={code}>
                {label}
              </option>
            ))}
          </select>
        </label>
        <label className="flex flex-col gap-1 text-[12px] font-medium text-[var(--ink-tertiary)]">
          Buscar destinatário
          <input
            type="search"
            value={recipientDraft}
            onChange={changeRecipientDraft}
            onKeyDown={applyRecipientFilter}
            className={inputClassName}
          />
        </label>
      </div>

      {confirmationMessage && (
        <p role="status" className="text-sm font-medium text-[var(--ink-primary)]">
          {confirmationMessage}
        </p>
      )}

      {resendErrorMessage && (
        <p role="alert" className="text-sm font-medium text-red-700">
          {resendErrorMessage}
        </p>
      )}

      {listState.status === "loading" && (
        <p className="text-sm text-[var(--ink-secondary)]">Carregando…</p>
      )}

      {listState.status === "error" && (
        <div className="flex flex-col items-start gap-3">
          <p role="alert" className="text-sm font-medium text-red-700">
            Não foi possível carregar os e-mails.
          </p>
          <button type="button" onClick={reloadList} className={buttonClassName}>
            Tentar novamente
          </button>
        </div>
      )}

      {listState.status === "ready" && listState.items.length === 0 && (
        <p className="text-sm text-[var(--ink-secondary)]">
          {statusFilter || recipientFilter
            ? "Nenhum e-mail encontrado para os filtros aplicados."
            : "Nenhum e-mail enviado ainda."}
        </p>
      )}

      {listState.status === "ready" && listState.items.length > 0 && (
        <div className="overflow-x-auto rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)]">
          <table className="w-full min-w-[68rem] table-fixed text-left text-sm">
            <thead className="text-[12px] font-medium text-[var(--ink-tertiary)]">
              <tr>
                <th className="w-44 px-3 py-2">Data/hora</th>
                <th className="w-48 px-3 py-2">Destinatário</th>
                <th className="px-3 py-2">Assunto</th>
                <th className="w-32 px-3 py-2">Modelo</th>
                <th className="w-28 px-3 py-2">Status</th>
                <th className="w-44 px-3 py-2">Erro</th>
                <th className="w-28 px-3 py-2" />
              </tr>
            </thead>
            <tbody className="text-[var(--ink-primary)]">
              {listState.items.map((emailLog) => (
                <tr key={emailLog.id} className="border-t border-[var(--border-hairline)]">
                  <td className="px-3 py-2">
                    <time dateTime={emailLog.createdAt}>{formatDateTime(emailLog.createdAt)}</time>
                  </td>
                  <td className="truncate px-3 py-2" title={emailLog.recipient}>
                    {emailLog.recipient}
                  </td>
                  <td className="truncate px-3 py-2" title={emailLog.subject ?? undefined}>
                    {emailLog.subject ?? EMPTY_VALUE}
                  </td>
                  <td className="px-3 py-2">{templateLabel(emailLog.template)}</td>
                  <td className="px-3 py-2">{EMAIL_STATUS_LABELS[emailLog.status]}</td>
                  <td
                    className="truncate px-3 py-2"
                    title={emailLog.errorMessage ?? undefined}
                  >
                    {emailLog.errorMessage ?? EMPTY_VALUE}
                  </td>
                  <td className="px-3 py-2">
                    <button
                      type="button"
                      disabled={resendingId !== null}
                      onClick={() => resendEmail(emailLog.id)}
                      className={buttonClassName}
                    >
                      Reenviar
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {listState.status === "ready" && (listState.items.length > 0 || pageIndex > 0) && (
        <div className="flex items-center gap-3">
          <button
            type="button"
            disabled={pageIndex === 0}
            onClick={() => changePage(-1)}
            className={buttonClassName}
          >
            Anterior
          </button>
          <span className="text-sm text-[var(--ink-secondary)]">
            Página {pageIndex + 1} de {totalPages}
          </span>
          <button
            type="button"
            disabled={pageIndex + 1 >= totalPages}
            onClick={() => changePage(1)}
            className={buttonClassName}
          >
            Próxima
          </button>
        </div>
      )}

      {testModalOpen && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-[var(--ink-primary)]/40 p-4"
          onClick={closeTestModal}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="test-email-modal-title"
            className="w-full max-w-lg rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 shadow-xl"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="mb-4 flex items-center justify-between gap-4">
              <h3 id="test-email-modal-title" className="text-lg font-semibold text-[var(--ink-primary)]">
                Enviar e-mail de teste
              </h3>
              <button
                type="button"
                aria-label="Fechar"
                onClick={closeTestModal}
                className="rounded-md p-1 text-[var(--ink-secondary)] hover:bg-[var(--surface-subtle)]"
              >
                <X className="h-5 w-5" aria-hidden="true" />
              </button>
            </div>

            <form onSubmit={(event) => void sendTestEmail(event)} className="flex flex-col gap-4">
              <label className="flex flex-col gap-1.5 text-[13px] font-medium text-[var(--ink-primary)]">
                Destinatário
                <input
                  type="text"
                  autoFocus
                  value={testRecipient}
                  onChange={(event) => setTestRecipient(event.target.value)}
                  className={inputClassName}
                />
              </label>

              {testErrorMessage && (
                <p
                  role="alert"
                  className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-800"
                >
                  {testErrorMessage}
                </p>
              )}

              <div className="mt-2 flex items-center justify-end gap-2">
                <button
                  type="button"
                  onClick={closeTestModal}
                  disabled={testSending}
                  className="inline-flex min-h-10 items-center rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-4 py-2 text-[13px] font-medium text-[var(--ink-primary)] hover:bg-[var(--surface-subtle)] disabled:opacity-60"
                >
                  Cancelar
                </button>
                <button
                  type="submit"
                  disabled={testSending}
                  className="inline-flex min-h-10 items-center rounded-lg bg-[var(--accent)] px-4 py-2 text-[13px] font-medium text-[var(--surface-card)] hover:opacity-90 disabled:opacity-60"
                >
                  Enviar
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
