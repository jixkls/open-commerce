import type { components } from "@open-commerce/api-client";

export type AdminUser = components["schemas"]["AdminUserResponse"];
export type AdminRole = AdminUser["role"];

export const ROLE_LABELS: Record<AdminRole, string> = {
  OWNER: "Dono",
  ADMIN: "Administrador",
  OPERATOR: "Operador",
};
