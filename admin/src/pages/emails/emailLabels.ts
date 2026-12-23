export const EMAIL_STATUS_LABELS = {
  QUEUED: "Na fila",
  SENT: "Enviado",
  DELIVERED: "Entregue",
  BOUNCED: "Devolvido",
  COMPLAINED: "Marcado como spam",
  FAILED: "Falhou",
} as const;

export type EmailStatus = keyof typeof EMAIL_STATUS_LABELS;

const TEMPLATE_LABELS: Record<string, string> = {
  TEST: "E-mail de teste",
};

export function templateLabel(code: string): string {
  return TEMPLATE_LABELS[code] ?? code;
}
