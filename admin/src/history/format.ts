const DATE_TIME = new Intl.DateTimeFormat("pt-BR", { dateStyle: "short", timeStyle: "medium" });

export function formatDateTime(iso: string): string {
  return DATE_TIME.format(new Date(iso));
}

export const ACTION_LABELS: Readonly<Record<string, string>> = {
  ADMIN_LOGIN: "Login no painel",
  ADMIN_LOGOUT: "Logout do painel",
};

export const ENTITY_LABELS: Readonly<Record<string, string>> = {
  AdminUser: "Usuário do admin",
};

export const ADMIN_USER_FIELD_LABELS: Readonly<Record<string, string>> = {
  name: "Nome",
  email: "E-mail",
  role: "Papel",
  active: "Ativo",
};
