import type { components, paths } from "@open-commerce/api-client";
import { KeyRound, Pencil, Plus, Power, X } from "lucide-react";
import { useCallback, useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { useAuth } from "../auth/AuthProvider";
import { ALL_ADMIN_MODULES, ROLE_LABELS } from "../auth/roles";
import type { AdminModule, AdminRole } from "../auth/roles";
import { formatDateTime } from "../history/format";
import { getApi } from "../lib/api";

type AdminUserDetail = components["schemas"]["AdminUserDetailResponse"];
type AdminUserPage = components["schemas"]["AdminUserPageResponse"];
type AdminUsersQuery = NonNullable<paths["/api/admin/users"]["get"]["parameters"]["query"]>;

const PAGE_SIZE = 20;

const MODULE_LABELS: Readonly<Record<AdminModule, string>> = {
  CATALOG: "Catálogo",
  ORDERS: "Pedidos",
  CUSTOMERS: "Clientes",
  COUPONS: "Cupons",
  CONTENT: "Conteúdo",
  EMAILS: "E-mails",
  AUDIT: "Auditoria",
  INTEGRATIONS: "Integrações",
  MERCADO_LIVRE: "Mercado Livre",
};

const ERROR_MESSAGES: Readonly<Record<string, string>> = {
  "admin-user-email-duplicate": "Já existe um usuário com esse e-mail.",
  "admin-user-not-found": "Usuário não encontrado. Atualize a lista e tente novamente.",
  "last-active-admin": "O último administrador ativo não pode ser desativado nem ter o papel alterado.",
  "cannot-deactivate-self": "Você não pode desativar a própria conta.",
  "cannot-change-own-access": "Você não pode alterar o próprio papel ou os próprios módulos.",
  "cannot-reset-own-2fa": "Você não pode redefinir o próprio 2FA.",
  "two-factor-not-enabled": "Este usuário ainda não ativou o 2FA.",
  "concurrent-modification": "Este usuário foi alterado por outra ação ao mesmo tempo. Atualize a lista e tente novamente.",
  forbidden: "Você não tem permissão para realizar esta ação.",
  "validation-error": "Revise os campos informados. A senha inicial deve ter entre 12 e 200 caracteres.",
};

interface ProblemPayload {
  type?: string;
}

type LoadState =
  | { status: "loading" }
  | { status: "error" }
  | { status: "ready"; result: AdminUserPage };

type ConfirmAction =
  | { kind: "deactivate"; user: AdminUserDetail }
  | { kind: "reset-2fa"; user: AdminUserDetail };

type ActiveFilter = "all" | "active" | "inactive";

const INPUT_CLASS =
  "min-h-10 w-full rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3 py-2 text-sm text-[var(--ink-primary)] placeholder:text-[var(--ink-muted)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--accent)]";
const BUTTON_CLASS =
  "inline-flex min-h-10 items-center rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3.5 py-2 text-[13px] font-medium text-[var(--ink-primary)] transition-colors hover:bg-[var(--surface-subtle)] disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]";

function translateProblem(error: unknown, fallback: string): string {
  if (error && typeof error === "object") {
    const type = (error as ProblemPayload).type;
    if (typeof type === "string") {
      const code = type.split("/").pop() ?? "";
      if (code in ERROR_MESSAGES) return ERROR_MESSAGES[code];
    }
  }
  return fallback;
}

function manageableRolesFor(role: AdminRole): readonly AdminRole[] {
  if (role === "ADMIN") return ["ADMIN", "MANAGER", "OPERATOR"];
  if (role === "MANAGER") return ["OPERATOR"];
  return [];
}

function toQuery(roleFilter: "" | AdminRole, activeFilter: ActiveFilter, page: number): AdminUsersQuery {
  return {
    role: roleFilter || undefined,
    active: activeFilter === "all" ? undefined : activeFilter === "active",
    page,
    size: PAGE_SIZE,
  };
}

export function AdminUsersPage() {
  const { state: authState, reload: reloadAuth } = useAuth();
  const currentUser = authState.status === "authenticated" ? authState.user : undefined;
  const currentRole = currentUser?.role ?? "OPERATOR";
  const manageableRoles = manageableRolesFor(currentRole);
  const actorModules = new Set<AdminModule>(currentUser?.modules ?? []);

  const [roleFilter, setRoleFilter] = useState<"" | AdminRole>("");
  const [activeFilter, setActiveFilter] = useState<ActiveFilter>("all");
  const [page, setPage] = useState(0);
  const [reloadAttempt, setReloadAttempt] = useState(0);
  const [loadState, setLoadState] = useState<LoadState>({ status: "loading" });
  const [actionError, setActionError] = useState<string>();
  const [busyId, setBusyId] = useState<string>();

  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState<AdminUserDetail | null>(null);
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [role, setRole] = useState<AdminRole>("OPERATOR");
  const [selectedModules, setSelectedModules] = useState<Set<AdminModule>>(new Set());
  const [submitting, setSubmitting] = useState(false);
  const [formError, setFormError] = useState<string>();

  const [confirmAction, setConfirmAction] = useState<ConfirmAction | null>(null);
  const [confirming, setConfirming] = useState(false);

  const submittingRef = useRef(false);
  const confirmingRef = useRef(false);
  const busyIdsRef = useRef<Set<string>>(new Set());

  const reloadList = useCallback(() => {
    setLoadState({ status: "loading" });
    setActionError(undefined);
    setReloadAttempt((current) => current + 1);
  }, []);

  useEffect(() => {
    let cancelled = false;

    getApi()
      .GET("/api/admin/users", { params: { query: toQuery(roleFilter, activeFilter, page) } })
      .then(({ data }) => {
        if (cancelled) return;
        setLoadState(data ? { status: "ready", result: data } : { status: "error" });
      })
      .catch(() => {
        if (!cancelled) setLoadState({ status: "error" });
      });

    return () => {
      cancelled = true;
    };
  }, [roleFilter, activeFilter, page, reloadAttempt]);

  useEffect(() => {
    if (!modalOpen && !confirmAction) return;
    function onKeyDown(event: KeyboardEvent) {
      if (event.key !== "Escape") return;
      if (confirmAction && !confirming) {
        setConfirmAction(null);
      } else if (modalOpen && !submitting) {
        setPassword("");
        setModalOpen(false);
      }
    }
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [modalOpen, submitting, confirmAction, confirming]);

  function openCreateModal() {
    setEditing(null);
    setName("");
    setEmail("");
    setPassword("");
    setRole("OPERATOR");
    setSelectedModules(new Set());
    setFormError(undefined);
    setModalOpen(true);
  }

  function openEditModal(target: AdminUserDetail) {
    setEditing(target);
    setName(target.name);
    setEmail(target.email);
    setPassword("");
    setRole(target.role);
    setSelectedModules(target.role === "ADMIN" ? new Set() : new Set(target.modules));
    setFormError(undefined);
    setModalOpen(true);
  }

  function closeModal() {
    if (submitting) return;
    setPassword("");
    setModalOpen(false);
  }

  function toggleModule(module: AdminModule) {
    setSelectedModules((current) => {
      const next = new Set(current);
      if (next.has(module)) next.delete(module);
      else next.add(module);
      return next;
    });
  }

  const editingIsSelf = editing !== null && editing.id === currentUser?.id;
  const foreignModules =
    editing && editing.role !== "ADMIN"
      ? editing.modules.filter((module) => !actorModules.has(module))
      : [];

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submittingRef.current) return;
    submittingRef.current = true;
    setSubmitting(true);
    setFormError(undefined);

    const initialPassword = password;
    if (!editing) {
      setPassword("");
    }

    const payloadModules: AdminModule[] =
      role === "ADMIN"
        ? []
        : Array.from(new Set([...selectedModules, ...foreignModules]));

    try {
      const api = getApi();
      if (editing) {
        const { data, error } = await api.PUT("/api/admin/users/{id}", {
          params: { path: { id: editing.id } },
          body: { name, role, modules: payloadModules },
        });
        if (error || !data) {
          setFormError(translateProblem(error, "Não foi possível salvar o usuário. Tente novamente."));
          return;
        }
        if (editingIsSelf) {
          reloadAuth();
        }
      } else {
        const { data, error } = await api.POST("/api/admin/users", {
          body: { name, email, password: initialPassword, role, modules: payloadModules },
        });
        if (error || !data) {
          setFormError(translateProblem(error, "Não foi possível criar o usuário. Tente novamente."));
          return;
        }
      }

      setModalOpen(false);
      reloadList();
    } catch {
      setFormError("Não foi possível salvar o usuário. Tente novamente.");
    } finally {
      submittingRef.current = false;
      setSubmitting(false);
    }
  }

  async function handleActivate(target: AdminUserDetail) {
    if (busyIdsRef.current.has(target.id)) return;
    busyIdsRef.current.add(target.id);
    setBusyId(target.id);
    setActionError(undefined);
    try {
      const { data, error } = await getApi().POST("/api/admin/users/{id}/activate", {
        params: { path: { id: target.id } },
      });
      if (error || !data) {
        setActionError(translateProblem(error, "Não foi possível reativar o usuário."));
        return;
      }
      reloadList();
    } catch {
      setActionError("Não foi possível reativar o usuário.");
    } finally {
      busyIdsRef.current.delete(target.id);
      setBusyId(undefined);
    }
  }

  async function handleConfirmAction() {
    if (!confirmAction || confirmingRef.current || busyIdsRef.current.has(confirmAction.user.id)) return;
    confirmingRef.current = true;
    busyIdsRef.current.add(confirmAction.user.id);
    setConfirming(true);
    setBusyId(confirmAction.user.id);
    setActionError(undefined);

    try {
      const api = getApi();
      let data: AdminUserDetail | undefined;
      let error: unknown;
      if (confirmAction.kind === "deactivate") {
        const res = await api.POST("/api/admin/users/{id}/deactivate", {
          params: { path: { id: confirmAction.user.id } },
        });
        data = res.data;
        error = res.error;
      } else {
        const res = await api.POST("/api/admin/users/{id}/2fa/reset", {
          params: { path: { id: confirmAction.user.id } },
        });
        data = res.data;
        error = res.error;
      }

      if (error || !data) {
        setActionError(
          translateProblem(
            error,
            confirmAction.kind === "deactivate"
              ? "Não foi possível desativar o usuário."
              : "Não foi possível redefinir o 2FA do usuário.",
          ),
        );
        return;
      }
      setConfirmAction(null);
      reloadList();
    } catch {
      setActionError(
        confirmAction.kind === "deactivate"
          ? "Não foi possível desativar o usuário."
          : "Não foi possível redefinir o 2FA do usuário.",
      );
    } finally {
      confirmingRef.current = false;
      busyIdsRef.current.delete(confirmAction.user.id);
      setConfirming(false);
      setBusyId(undefined);
    }
  }

  const editableModules = ALL_ADMIN_MODULES.filter((module) => actorModules.has(module));

  return (
    <div className="flex flex-col gap-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="text-xl font-semibold tracking-tight text-[var(--ink-primary)]">Usuários</h2>
          <p className="text-sm text-[var(--ink-secondary)]">
            Gerencie quem acessa o painel, papéis, módulos e redefinição de 2FA. Usuários desativados permanecem na
            auditoria.
          </p>
        </div>
        <button
          type="button"
          onClick={openCreateModal}
          className="inline-flex min-h-10 items-center gap-1.5 rounded-lg bg-[var(--accent)] px-4 py-2 text-[13px] font-medium text-[var(--surface-card)] hover:opacity-90 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--accent)]"
        >
          <Plus className="h-4 w-4" aria-hidden="true" />
          Novo usuário
        </button>
      </div>

      <div className="grid gap-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-4 sm:grid-cols-2 lg:grid-cols-4">
        <label className="flex flex-col gap-1 text-[13px] font-medium text-[var(--ink-secondary)]">
          Papel
          <select
            name="roleFilter"
            value={roleFilter}
            onChange={(event) => {
              setRoleFilter(event.target.value as "" | AdminRole);
              setPage(0);
              setLoadState({ status: "loading" });
            }}
            className={INPUT_CLASS}
          >
            <option value="">Todos</option>
            {manageableRoles.map((optionRole) => (
              <option key={optionRole} value={optionRole}>
                {ROLE_LABELS[optionRole]}
              </option>
            ))}
          </select>
        </label>
        <label className="flex flex-col gap-1 text-[13px] font-medium text-[var(--ink-secondary)]">
          Status
          <select
            name="activeFilter"
            value={activeFilter}
            onChange={(event) => {
              setActiveFilter(event.target.value as ActiveFilter);
              setPage(0);
              setLoadState({ status: "loading" });
            }}
            className={INPUT_CLASS}
          >
            <option value="all">Todos</option>
            <option value="active">Ativos</option>
            <option value="inactive">Inativos</option>
          </select>
        </label>
      </div>

      {actionError && (
        <p role="alert" className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-800">
          {actionError}
        </p>
      )}

      {loadState.status === "loading" && <p className="text-sm text-[var(--ink-secondary)]">Carregando usuários…</p>}

      {loadState.status === "error" && (
        <div className="flex flex-col items-start gap-2">
          <p role="alert" className="text-sm font-medium text-red-700">
            Não foi possível carregar os usuários.
          </p>
          <button type="button" onClick={reloadList} className={BUTTON_CLASS}>
            Tentar novamente
          </button>
        </div>
      )}

      {loadState.status === "ready" && loadState.result.items.length === 0 && (
        <p role="status" className="text-sm text-[var(--ink-secondary)]">
          Nenhum usuário encontrado.
        </p>
      )}

      {loadState.status === "ready" && loadState.result.items.length > 0 && (
        <>
          <div className="overflow-x-auto rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)]">
            <table className="w-full min-w-[54rem] text-left text-sm">
              <caption className="sr-only">Usuários do painel admin</caption>
              <thead className="border-b border-[var(--border-hairline)] text-[12px] text-[var(--ink-tertiary)]">
                <tr>
                  <th scope="col" className="px-4 py-3 font-medium">Usuário</th>
                  <th scope="col" className="px-4 py-3 font-medium">Papel</th>
                  <th scope="col" className="px-4 py-3 font-medium">Módulos</th>
                  <th scope="col" className="px-4 py-3 font-medium">Status</th>
                  <th scope="col" className="px-4 py-3 font-medium">2FA</th>
                  <th scope="col" className="px-4 py-3 font-medium">Criado em</th>
                  <th scope="col" className="px-4 py-3 text-right font-medium">Ações</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--border-hairline)] align-top">
                {loadState.result.items.map((entry) => {
                  const isSelf = entry.id === currentUser?.id;
                  const isBusy = busyId === entry.id;
                  return (
                    <tr key={entry.id} className="hover:bg-[var(--surface-canvas)]/60">
                      <td className="px-4 py-3">
                        <span className="flex flex-wrap items-center gap-1.5 font-medium text-[var(--ink-primary)]">
                          {entry.name}
                          {isSelf && (
                            <span className="rounded-full bg-[var(--surface-nav)] px-2 py-0.5 text-[11px] font-medium text-[var(--ink-secondary)]">
                              Você
                            </span>
                          )}
                        </span>
                        <span className="block text-[12px] text-[var(--ink-tertiary)] wrap-anywhere">
                          {entry.email}
                        </span>
                      </td>
                      <td className="px-4 py-3 whitespace-nowrap text-[var(--ink-primary)]">
                        {ROLE_LABELS[entry.role]}
                      </td>
                      <td className="px-4 py-3">
                        {entry.role === "ADMIN" ? (
                          <span className="text-[13px] text-[var(--ink-secondary)]">Todos (implícito)</span>
                        ) : entry.modules.length === 0 ? (
                          <span className="text-[13px] text-[var(--ink-tertiary)]">Nenhum</span>
                        ) : (
                          <div className="flex flex-wrap gap-1">
                            {entry.modules.map((module) => (
                              <span
                                key={module}
                                className="rounded-md bg-[var(--surface-nav)] px-2 py-0.5 text-[11px] font-medium text-[var(--ink-secondary)]"
                              >
                                {MODULE_LABELS[module]}
                              </span>
                            ))}
                          </div>
                        )}
                      </td>
                      <td className="px-4 py-3 whitespace-nowrap">
                        <span
                          className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-[12px] font-medium ${
                            entry.active
                              ? "bg-emerald-50 text-emerald-700"
                              : "bg-[var(--surface-nav)] text-[var(--ink-secondary)]"
                          }`}
                        >
                          {entry.active ? "Ativo" : "Inativo"}
                        </span>
                      </td>
                      <td className="px-4 py-3 whitespace-nowrap">
                        <span
                          className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-[12px] font-medium ${
                            entry.twoFactorEnabled
                              ? "bg-emerald-50 text-emerald-700"
                              : "bg-amber-50 text-amber-800"
                          }`}
                        >
                          {entry.twoFactorEnabled ? "Ativo" : "Pendente"}
                        </span>
                      </td>
                      <td className="px-4 py-3 whitespace-nowrap text-[13px] text-[var(--ink-secondary)]">
                        <time dateTime={entry.createdAt}>{formatDateTime(entry.createdAt)}</time>
                      </td>
                      <td className="px-4 py-3">
                        <div className="flex flex-wrap items-center justify-end gap-1.5">
                          <button
                            type="button"
                            onClick={() => openEditModal(entry)}
                            aria-label={`Editar ${entry.name}`}
                            className="inline-flex min-h-8 items-center gap-1 rounded-md border border-[var(--border-hairline)] bg-[var(--surface-card)] px-2.5 py-1 text-[12px] font-medium text-[var(--ink-primary)] hover:bg-[var(--surface-subtle)]"
                          >
                            <Pencil className="h-3.5 w-3.5" aria-hidden="true" />
                            Editar
                          </button>
                          {entry.active ? (
                            <button
                              type="button"
                              disabled={isSelf || isBusy}
                              onClick={() => setConfirmAction({ kind: "deactivate", user: entry })}
                              aria-label={`Desativar ${entry.name}`}
                              className="inline-flex min-h-8 items-center gap-1 rounded-md border border-[var(--border-hairline)] bg-[var(--surface-card)] px-2.5 py-1 text-[12px] font-medium text-[var(--ink-secondary)] hover:bg-[var(--surface-subtle)] disabled:cursor-not-allowed disabled:opacity-50"
                            >
                              <Power className="h-3.5 w-3.5" aria-hidden="true" />
                              Desativar
                            </button>
                          ) : (
                            <button
                              type="button"
                              disabled={isBusy}
                              onClick={() => void handleActivate(entry)}
                              aria-label={`Reativar ${entry.name}`}
                              className="inline-flex min-h-8 items-center gap-1 rounded-md border border-[var(--border-hairline)] bg-[var(--surface-card)] px-2.5 py-1 text-[12px] font-medium text-[var(--ink-secondary)] hover:bg-[var(--surface-subtle)] disabled:cursor-not-allowed disabled:opacity-50"
                            >
                              <Power className="h-3.5 w-3.5" aria-hidden="true" />
                              Reativar
                            </button>
                          )}
                          <button
                            type="button"
                            disabled={isSelf || !entry.twoFactorEnabled || isBusy}
                            onClick={() => setConfirmAction({ kind: "reset-2fa", user: entry })}
                            aria-label={`Resetar 2FA de ${entry.name}`}
                            className="inline-flex min-h-8 items-center gap-1 rounded-md border border-[var(--border-hairline)] bg-[var(--surface-card)] px-2.5 py-1 text-[12px] font-medium text-[var(--ink-secondary)] hover:bg-[var(--surface-subtle)] disabled:cursor-not-allowed disabled:opacity-50"
                          >
                            <KeyRound className="h-3.5 w-3.5" aria-hidden="true" />
                            Resetar 2FA
                          </button>
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>

          <nav aria-label="Paginação de usuários" className="flex items-center gap-3 text-sm text-[var(--ink-secondary)]">
            <button
              type="button"
              disabled={page === 0}
              onClick={() => {
                setPage((current) => current - 1);
                setLoadState({ status: "loading" });
              }}
              className={BUTTON_CLASS}
            >
              Anterior
            </button>
            <span>
              Página {loadState.result.page + 1} de {Math.max(loadState.result.totalPages, 1)} ·{" "}
              {loadState.result.totalItems} {loadState.result.totalItems === 1 ? "usuário" : "usuários"}
            </span>
            <button
              type="button"
              disabled={page + 1 >= loadState.result.totalPages}
              onClick={() => {
                setPage((current) => current + 1);
                setLoadState({ status: "loading" });
              }}
              className={BUTTON_CLASS}
            >
              Próxima
            </button>
          </nav>
        </>
      )}

      {modalOpen && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-[var(--ink-primary)]/40 p-4"
          onClick={closeModal}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="admin-user-modal-title"
            className="max-h-[90vh] w-full max-w-lg overflow-y-auto rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 shadow-xl"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="mb-4 flex items-center justify-between gap-4">
              <h3 id="admin-user-modal-title" className="text-lg font-semibold text-[var(--ink-primary)]">
                {editing ? "Editar usuário" : "Novo usuário"}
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
                Nome
                <input
                  type="text"
                  required
                  maxLength={100}
                  autoFocus
                  value={name}
                  onChange={(event) => setName(event.target.value)}
                  className={INPUT_CLASS}
                />
              </label>

              <label className="flex flex-col gap-1.5 text-[13px] font-medium text-[var(--ink-primary)]">
                E-mail
                <input
                  type="email"
                  required
                  maxLength={100}
                  disabled={editing !== null}
                  value={email}
                  onChange={(event) => setEmail(event.target.value)}
                  className={`${INPUT_CLASS} disabled:bg-[var(--surface-nav)] disabled:text-[var(--ink-secondary)]`}
                />
              </label>

              {!editing && (
                <label className="flex flex-col gap-1.5 text-[13px] font-medium text-[var(--ink-primary)]">
                  Senha inicial
                  <input
                    type="password"
                    required
                    minLength={12}
                    maxLength={200}
                    autoComplete="new-password"
                    value={password}
                    onChange={(event) => setPassword(event.target.value)}
                    className={INPUT_CLASS}
                  />
                  <span className="text-[12px] font-normal text-[var(--ink-tertiary)]">
                    Entre 12 e 200 caracteres. O usuário cadastrará o 2FA no primeiro login.
                  </span>
                </label>
              )}

              <label className="flex flex-col gap-1.5 text-[13px] font-medium text-[var(--ink-primary)]">
                Papel
                <select
                  value={role}
                  disabled={editingIsSelf || manageableRoles.length <= 1}
                  onChange={(event) => {
                    const nextRole = event.target.value as AdminRole;
                    setRole(nextRole);
                    if (nextRole === "ADMIN") {
                      setSelectedModules(new Set());
                    }
                  }}
                  className={`${INPUT_CLASS} disabled:bg-[var(--surface-nav)] disabled:text-[var(--ink-secondary)]`}
                >
                  {manageableRoles.map((optionRole) => (
                    <option key={optionRole} value={optionRole}>
                      {ROLE_LABELS[optionRole]}
                    </option>
                  ))}
                </select>
                {editingIsSelf && (
                  <span className="text-[12px] font-normal text-[var(--ink-tertiary)]">
                    Você não pode alterar o próprio papel ou módulos.
                  </span>
                )}
              </label>

              {role === "ADMIN" ? (
                <p className="rounded-lg bg-[var(--surface-canvas)] px-3 py-2 text-[13px] text-[var(--ink-secondary)]">
                  Administradores têm acesso implícito a todos os módulos.
                </p>
              ) : (
                <fieldset className="flex flex-col gap-2">
                  <legend className="text-[13px] font-medium text-[var(--ink-primary)]">Módulos</legend>
                  <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
                    {editableModules.map((module) => (
                      <label
                        key={module}
                        className="inline-flex cursor-pointer items-center gap-2 text-sm text-[var(--ink-primary)]"
                      >
                        <input
                          type="checkbox"
                          disabled={editingIsSelf}
                          checked={selectedModules.has(module)}
                          onChange={() => toggleModule(module)}
                          className="h-4 w-4 rounded border-[var(--border-strong)] accent-[var(--accent)]"
                        />
                        {MODULE_LABELS[module]}
                      </label>
                    ))}
                    {foreignModules.map((module) => (
                      <label
                        key={module}
                        className="inline-flex items-center gap-2 text-sm text-[var(--ink-secondary)]"
                      >
                        <input
                          type="checkbox"
                          checked
                          disabled
                          className="h-4 w-4 rounded border-[var(--border-strong)]"
                        />
                        <span>
                          {MODULE_LABELS[module]}{" "}
                          <span className="text-[11px] text-[var(--ink-tertiary)]">(somente leitura)</span>
                        </span>
                      </label>
                    ))}
                  </div>
                </fieldset>
              )}

              {formError && (
                <p role="alert" className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-800">
                  {formError}
                </p>
              )}

              <div className="mt-2 flex items-center justify-end gap-2">
                <button type="button" onClick={closeModal} disabled={submitting} className={BUTTON_CLASS}>
                  Cancelar
                </button>
                <button
                  type="submit"
                  disabled={submitting}
                  className="inline-flex min-h-10 items-center rounded-lg bg-[var(--accent)] px-4 py-2 text-[13px] font-medium text-[var(--surface-card)] hover:opacity-90 disabled:opacity-60"
                >
                  {submitting ? "Salvando…" : editing ? "Salvar alterações" : "Criar usuário"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {confirmAction && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-[var(--ink-primary)]/40 p-4"
          onClick={() => !confirming && setConfirmAction(null)}
        >
          <div
            role="alertdialog"
            aria-modal="true"
            aria-labelledby="confirm-action-title"
            className="w-full max-w-md rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 shadow-xl"
            onClick={(event) => event.stopPropagation()}
          >
            <h3 id="confirm-action-title" className="text-lg font-semibold text-[var(--ink-primary)]">
              {confirmAction.kind === "deactivate" ? "Desativar usuário" : "Resetar 2FA"}
            </h3>
            <p className="mt-2 text-sm text-[var(--ink-secondary)]">
              {confirmAction.kind === "deactivate"
                ? `Desativar ${confirmAction.user.name} (${confirmAction.user.email}) encerra as sessões ativas imediatamente e impede novos logins. O registro permanece na auditoria.`
                : `Redefinir o 2FA de ${confirmAction.user.name} (${confirmAction.user.email}) encerra as sessões ativas e exige novo cadastro do autenticador no próximo login.`}
            </p>
            <div className="mt-5 flex items-center justify-end gap-2">
              <button
                type="button"
                disabled={confirming}
                onClick={() => setConfirmAction(null)}
                className={BUTTON_CLASS}
              >
                Cancelar
              </button>
              <button
                type="button"
                disabled={confirming}
                onClick={() => void handleConfirmAction()}
                className="inline-flex min-h-10 items-center rounded-lg bg-red-700 px-4 py-2 text-[13px] font-medium text-white hover:bg-red-800 disabled:opacity-60"
              >
                {confirming
                  ? "Processando…"
                  : confirmAction.kind === "deactivate"
                    ? "Confirmar desativação"
                    : "Confirmar reset de 2FA"}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
