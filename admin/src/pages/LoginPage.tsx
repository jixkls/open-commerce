import { useState } from "react";
import type { FormEvent } from "react";
import { useLocation, useNavigate } from "react-router";
import { useAuth } from "../auth/AuthProvider";
import { safeReturnPath } from "../lib/safeReturnPath";

const INPUT_CLASS =
  "min-h-10 rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3 py-2 text-sm text-[var(--ink-primary)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]";

const ERROR_MESSAGES = {
  invalid: "E-mail ou senha inválidos.",
  failed: "Não foi possível entrar. Tente novamente.",
} as const;

function lockedMessage(retryAfterSeconds: number | undefined): string {
  if (retryAfterSeconds === undefined) return "Muitas tentativas. Tente novamente mais tarde.";
  const minutes = Math.ceil(retryAfterSeconds / 60);
  return `Muitas tentativas. Tente novamente em ${minutes} ${minutes === 1 ? "minuto" : "minutos"}.`;
}

export function LoginPage({ storeName }: { storeName: string }) {
  const { login } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string>();

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitting(true);
    setErrorMessage(undefined);
    const result = await login(email, password);
    const from = (location.state as { from?: unknown } | null)?.from;
    if (result === "ok") {
      navigate(safeReturnPath(from), { replace: true });
    } else if (result === "enrollment_required") {
      navigate("/2fa/setup", { replace: true, state: { from } });
    } else if (result === "verification_required") {
      navigate("/2fa/verify", { replace: true, state: { from } });
    } else {
      setErrorMessage(typeof result === "string" ? ERROR_MESSAGES[result] : lockedMessage(result.retryAfterSeconds));
      setSubmitting(false);
    }
  }

  return (
    <main className="flex min-h-screen items-center justify-center bg-[var(--surface-canvas)] p-6">
      <form
        onSubmit={handleSubmit}
        className="flex w-full max-w-sm flex-col gap-4 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 sm:p-8"
      >
        <div className="flex flex-col gap-1">
          <h1 className="text-xl font-semibold tracking-tight text-[var(--ink-primary)]">{storeName}</h1>
          <p className="text-sm text-[var(--ink-secondary)]">Entrar no painel</p>
        </div>

        <label className="flex flex-col gap-1 text-[13px] font-medium text-[var(--ink-primary)]">
          E-mail
          <input
            type="email"
            autoComplete="username"
            required
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            className={INPUT_CLASS}
          />
        </label>

        <label className="flex flex-col gap-1 text-[13px] font-medium text-[var(--ink-primary)]">
          Senha
          <input
            type="password"
            autoComplete="current-password"
            required
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            className={INPUT_CLASS}
          />
        </label>

        {errorMessage && (
          <p role="alert" className="text-sm font-medium text-red-700">
            {errorMessage}
          </p>
        )}

        <button
          type="submit"
          disabled={submitting}
          className="inline-flex min-h-10 items-center justify-center rounded-lg bg-[var(--accent-store)] px-3.5 py-2 text-[13px] font-medium text-[var(--surface-card)] transition-colors hover:opacity-90 disabled:opacity-60 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]"
        >
          {submitting ? "Entrando…" : "Entrar"}
        </button>
      </form>
    </main>
  );
}
