import { useNavigate } from "react-router";
import { useAuth } from "../auth/AuthProvider";
import { ROLE_LABELS } from "../auth/roles";

export function UserMenu() {
  const { state, logout } = useAuth();
  const navigate = useNavigate();

  if (state.status !== "authenticated") return null;

  async function handleLogout() {
    await logout();
    navigate("/login", { replace: true });
  }

  return (
    <div className="ml-1.5 flex items-center gap-2.5 border-l border-[var(--border-hairline)] pl-4">
      <span className="hidden flex-col text-right leading-tight sm:flex">
        <span className="font-semibold text-[var(--ink-primary)]">{state.user.name}</span>
        <span className="text-xs text-[var(--ink-tertiary)]">{ROLE_LABELS[state.user.role]}</span>
      </span>
      <button
        type="button"
        onClick={handleLogout}
        className="inline-flex min-h-10 items-center rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3.5 py-2 text-[13px] font-medium text-[var(--ink-primary)] transition-colors hover:bg-[var(--surface-subtle)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]"
      >
        Sair
      </button>
    </div>
  );
}
