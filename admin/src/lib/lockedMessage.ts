export function lockedMessage(retryAfterSeconds: number | undefined): string {
  if (retryAfterSeconds === undefined) return "Muitas tentativas. Tente novamente mais tarde.";
  const minutes = Math.ceil(retryAfterSeconds / 60);
  return `Muitas tentativas. Tente novamente em ${minutes} ${minutes === 1 ? "minuto" : "minutos"}.`;
}
