import QRCode from "qrcode";
import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { useLocation, useNavigate } from "react-router";
import { useAuth } from "../auth/AuthProvider";
import type { TwoFactorSetupData } from "../auth/AuthProvider";
import type { AdminUser } from "../auth/roles";
import { safeReturnPath } from "../lib/safeReturnPath";

const INPUT_CLASS =
  "min-h-10 rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3 py-2 text-sm tabular-nums tracking-widest text-[var(--ink-primary)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]";

const SECONDARY_BUTTON_CLASS =
  "inline-flex min-h-10 items-center justify-center rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3.5 py-2 text-[13px] font-medium text-[var(--ink-primary)] transition-colors hover:bg-[var(--surface-subtle)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]";

const PRIMARY_BUTTON_CLASS =
  "inline-flex min-h-10 items-center justify-center rounded-lg bg-[var(--accent-store)] px-3.5 py-2 text-[13px] font-medium text-[var(--surface-card)] transition-colors hover:opacity-90 disabled:opacity-60 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]";

function formatSecret(secret: string): string {
  return secret.replace(/(.{4})(?=.)/g, "$1 ");
}

export function TwoFactorSetupPage({ storeName }: { storeName: string }) {
  const { startTwoFactorSetup, enrollTwoFactor, completeEnrollment, logout } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [setup, setSetup] = useState<TwoFactorSetupData>();
  const [qrSvg, setQrSvg] = useState<string>();
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(false);
  const [code, setCode] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string>();
  const [copiedKey, setCopiedKey] = useState(false);
  const [copiedCodes, setCopiedCodes] = useState(false);
  const [enrolledResult, setEnrolledResult] = useState<{ user: AdminUser; recoveryCodes: string[] }>();
  const [confirmedSaved, setConfirmedSaved] = useState(false);

  const [setupAttempt, setSetupAttempt] = useState(0);

  function retrySetup() {
    setLoading(true);
    setLoadError(false);
    setErrorMessage(undefined);
    setSetupAttempt((current) => current + 1);
  }

  useEffect(() => {
    let cancelled = false;
    startTwoFactorSetup()
      .then(async (result) => {
        if (cancelled) return;
        if (result.status !== "ok") {
          setLoadError(true);
          setLoading(false);
          return;
        }
        setSetup(result.setup);
        try {
          const svg = await QRCode.toString(result.setup.otpauthUri, {
            type: "svg",
            margin: 1,
            width: 192,
          });
          if (!cancelled) setQrSvg(svg);
        } catch {
          if (!cancelled) setQrSvg(undefined);
        }
        if (!cancelled) setLoading(false);
      })
      .catch(() => {
        if (!cancelled) {
          setLoadError(true);
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [startTwoFactorSetup, setupAttempt]);

  async function handleEnroll(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitting(true);
    setErrorMessage(undefined);
    const result = await enrollTwoFactor(code);
    setSubmitting(false);
    if (result.status === "ok") {
      setEnrolledResult({ user: result.user, recoveryCodes: result.recoveryCodes });
    } else if (result.status === "invalid") {
      setErrorMessage("Código inválido ou expirado. Tente novamente.");
    } else if (result.status === "setup_required") {
      setErrorMessage("A configuração expirou. Gere um novo código QR.");
      retrySetup();
    } else {
      setErrorMessage("Não foi possível ativar o 2FA. Tente novamente.");
    }
  }

  async function handleCopy(text: string, onDone: (value: boolean) => void) {
    try {
      await navigator.clipboard.writeText(text);
      onDone(true);
      window.setTimeout(() => onDone(false), 2000);
    } catch {
      onDone(false);
    }
  }

  async function handleLogout() {
    await logout();
    navigate("/login", { replace: true });
  }

  function handleContinue() {
    if (!enrolledResult) return;
    const from = (location.state as { from?: unknown } | null)?.from;
    completeEnrollment(enrolledResult.user);
    navigate(safeReturnPath(from), { replace: true });
  }

  if (enrolledResult) {
    return (
      <main className="flex min-h-screen items-center justify-center bg-[var(--surface-canvas)] p-6">
        <div className="flex w-full max-w-md flex-col gap-4 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 sm:p-8">
          <div className="flex flex-col gap-1">
            <h1 className="text-xl font-semibold tracking-tight text-[var(--ink-primary)]">
              Guarde seus códigos de recuperação
            </h1>
            <p className="text-sm text-[var(--ink-secondary)]">
              Cada código pode ser usado uma única vez caso você perca acesso ao aplicativo autenticador. Eles não serão
              exibidos novamente.
            </p>
          </div>

          <ul
            data-testid="recovery-codes"
            className="grid grid-cols-2 gap-2 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] p-4 font-mono text-sm tabular-nums text-[var(--ink-primary)]"
          >
            {enrolledResult.recoveryCodes.map((recoveryCode) => (
              <li key={recoveryCode} className="text-center tracking-wider">
                {recoveryCode}
              </li>
            ))}
          </ul>

          <button
            type="button"
            onClick={() => handleCopy(enrolledResult.recoveryCodes.join("\n"), setCopiedCodes)}
            className={SECONDARY_BUTTON_CLASS}
          >
            {copiedCodes ? "Códigos copiados" : "Copiar códigos"}
          </button>

          <label className="flex items-start gap-2 text-[13px] text-[var(--ink-primary)]">
            <input
              type="checkbox"
              checked={confirmedSaved}
              onChange={(event) => setConfirmedSaved(event.target.checked)}
              className="mt-0.5 h-4 w-4 accent-[var(--accent-store)]"
            />
            <span>Guardei meus códigos de recuperação em local seguro</span>
          </label>

          <button
            type="button"
            disabled={!confirmedSaved}
            onClick={handleContinue}
            className={PRIMARY_BUTTON_CLASS}
          >
            Continuar para o painel
          </button>
        </div>
      </main>
    );
  }

  return (
    <main className="flex min-h-screen items-center justify-center bg-[var(--surface-canvas)] p-6">
      <div className="flex w-full max-w-md flex-col gap-4 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 sm:p-8">
        <div className="flex flex-col gap-1">
          <h1 className="text-xl font-semibold tracking-tight text-[var(--ink-primary)]">{storeName}</h1>
          <h2 className="text-sm font-medium text-[var(--ink-primary)]">Ativar verificação em duas etapas (2FA)</h2>
          <p className="text-sm text-[var(--ink-secondary)]">
            Escaneie o QR code com qualquer aplicativo autenticador (Google Authenticator, Microsoft Authenticator,
            1Password, Bitwarden, Authy) ou insira a chave manualmente.
          </p>
        </div>

        {loading && <p className="text-sm text-[var(--ink-secondary)]">Gerando chave…</p>}

        {loadError && (
          <div className="flex flex-col gap-3">
            <p role="alert" className="text-sm font-medium text-red-700">
              Não foi possível iniciar a configuração do 2FA.
            </p>
            <button type="button" onClick={retrySetup} className={SECONDARY_BUTTON_CLASS}>
              Tentar novamente
            </button>
          </div>
        )}

        {!loading && !loadError && setup && (
          <form onSubmit={handleEnroll} className="flex flex-col gap-4">
            {qrSvg && (
              <div
                aria-label="QR code do autenticador"
                className="mx-auto rounded-lg border border-[var(--border-hairline)] bg-white p-3"
                dangerouslySetInnerHTML={{ __html: qrSvg }}
              />
            )}

            <div className="flex flex-col gap-2 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] p-3">
              <span className="text-xs font-medium text-[var(--ink-secondary)]">Chave manual</span>
              <code
                data-testid="totp-manual-key"
                data-secret={setup.secret}
                className="break-all font-mono text-xs font-medium tracking-wider text-[var(--ink-primary)]"
              >
                {formatSecret(setup.secret)}
              </code>
              <button
                type="button"
                onClick={() => handleCopy(setup.secret, setCopiedKey)}
                className={SECONDARY_BUTTON_CLASS}
              >
                {copiedKey ? "Chave copiada" : "Copiar chave"}
              </button>
            </div>

            <label className="flex flex-col gap-1 text-[13px] font-medium text-[var(--ink-primary)]">
              Código de 6 dígitos
              <input
                type="text"
                inputMode="numeric"
                autoComplete="one-time-code"
                required
                placeholder="000000"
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
              {submitting ? "Ativando…" : "Ativar 2FA"}
            </button>
          </form>
        )}

        <button type="button" onClick={handleLogout} className={SECONDARY_BUTTON_CLASS}>
          Sair
        </button>
      </div>
    </main>
  );
}
