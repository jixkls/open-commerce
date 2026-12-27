import { useState } from "react";
import type { FormEvent } from "react";
import { useLocation, useNavigate } from "react-router";
import { useAuth } from "../auth/AuthProvider";
import { safeReturnPath } from "../lib/safeReturnPath";

const INPUT_CLASS =
  "min-h-10 rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3 py-2 text-sm tabular-nums tracking-widest text-[var(--ink-primary)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]";

const PRIMARY_BUTTON_CLASS =
  "inline-flex min-h-10 items-center justify-center rounded-lg bg-[var(--accent-store)] px-3.5 py-2 text-[13px] font-medium text-[var(--surface-card)] transition-colors hover:opacity-90 disabled:opacity-60 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]";

const SECONDARY_BUTTON_CLASS =
  "inline-flex min-h-10 items-center justify-center rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3.5 py-2 text-[13px] font-medium text-[var(--ink-primary)] transition-colors hover:bg-[var(--surface-subtle)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]";

function lockedMessage(retryAfterSeconds: number | undefined): string {
  if (retryAfterSeconds === undefined) return "Muitas tentativas. Tente novamente mais tarde.";
  const minutes = Math.ceil(retryAfterSeconds / 60);
  return `Muitas tentativas. Tente novamente em ${minutes} ${minutes === 1 ? "minuto" : "minutos"}.`;
}

export function TwoFactorVerifyPage({ storeName }: { storeName: string }) {
  const { state, verifyTwoFactor, logout } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [useRecovery, setUseRecovery] = useState(false);
  const [code, setCode] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string>();

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitting(true);
    setErrorMessage(undefined);
    const result = await verifyTwoFactor(code);
    if (result === "ok") {
      const from = (location.state as { from?: unknown } | null)?.from;
      navigate(safeReturnPath(from), { replace: true });
    } else if (result === "invalid") {
      setErrorMessage("Código inválido ou expirado.");
      setSubmitting(false);
    } else if (result === "failed") {
      setErrorMessage("Não foi possível verificar o código. Tente novamente.");
      setSubmitting(false);
    } else {
      setErrorMessage(lockedMessage(result.retryAfterSeconds));
      setSubmitting(false);
    }
  }

  async function handleLogout() {
    await logout();
    navigate("/login", { replace: true });
  }

  function toggleMode() {
    setUseRecovery((current) => !current);
    setCode("");
    setErrorMessage(undefined);
  }

  return (
    <main className="flex min-h-screen items-center justify-center bg-[var(--surface-canvas)] p-6">
      <form
        onSubmit={handleSubmit}
        className="flex w-full max-w-sm flex-col gap-4 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 sm:p-8"
      >
        <div className="flex flex-col gap-1">
          <h1 className="text-xl font-semibold tracking-tight text-[var(--ink-primary)]">{storeName}</h1>
          <h2 className="text-sm font-medium text-[var(--ink-primary)]">Verificação em duas etapas</h2>
          <p className="text-sm text-[var(--ink-secondary)]">
            {useRecovery
              ? "Informe um dos seus códigos de recuperação de uso único."
              : "Informe o código de 6 dígitos gerado pelo seu aplicativo autenticador."}
          </p>
          {state.status === "two_factor_verification" && state.email && (
            <p className="text-xs text-[var(--ink-secondary)]">{state.email}</p>
          )}
        </div>

        <label className="flex flex-col gap-1 text-[13px] font-medium text-[var(--ink-primary)]">
          {useRecovery ? "Código de recuperação" : "Código de 6 dígitos"}
          <input
            type="text"
            inputMode={useRecovery ? "text" : "numeric"}
            autoComplete={useRecovery ? "off" : "one-time-code"}
            required
            placeholder={useRecovery ? "XXXXX-XXXXX" : "000000"}
            value={code}
            onChange={(event) => setCode(event.target.value)}
            className={INPUT_CLASS}
          />
        </label>

        {errorMessage && (
          <p role="alert" className="text-sm font-medium text-red-700">
            {errorMessage}
          </p>
        )}

        <button type="submit" disabled={submitting} className={PRIMARY_BUTTON_CLASS}>
          {submitting ? "Verificando…" : "Verificar"}
        </button>

        <button
          type="button"
          onClick={toggleMode}
          className="text-center text-[13px] font-medium text-[var(--accent-store)] hover:underline"
        >
          {useRecovery ? "Usar código do autenticador" : "Usar código de recuperação"}
        </button>

        <button type="button" onClick={handleLogout} className={SECONDARY_BUTTON_CLASS}>
          Sair
        </button>
      </form>
    </main>
  );
}
