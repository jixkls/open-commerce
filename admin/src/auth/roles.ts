import type { components } from "@open-commerce/api-client";

export type AdminUser = components["schemas"]["AdminUserResponse"];
export type AdminRole = AdminUser["role"];
export type AdminModule = AdminUser["modules"][number];

export const ALL_ADMIN_MODULES: readonly AdminModule[] = [
  "CATALOG",
  "ORDERS",
  "CUSTOMERS",
  "COUPONS",
  "CONTENT",
  "EMAILS",
  "AUDIT",
  "INTEGRATIONS",
  "MERCADO_LIVRE",
];

export const USER_MANAGEMENT_ROLES: readonly AdminRole[] = ["OWNER", "ADMIN", "MANAGER"];

export const ROLE_LABELS: Record<AdminRole, string> = {
  OWNER: "Dono",
  ADMIN: "Administrador",
  MANAGER: "Gerente",
  OPERATOR: "Operador",
};
