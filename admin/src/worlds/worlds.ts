import { USER_MANAGEMENT_ROLES } from "../auth/roles";
import type { AdminModule, AdminRole, AdminUser } from "../auth/roles";

export type WorldId = "store" | "mercado-livre";

export type NavIconId =
  | "LayoutDashboard"
  | "Package"
  | "FolderTree"
  | "Boxes"
  | "ShoppingBag"
  | "Users"
  | "Ticket"
  | "Image"
  | "FileText"
  | "ArrowRightLeft"
  | "Mail"
  | "History"
  | "UserCog"
  | "Tag"
  | "MessageSquare"
  | "Truck"
  | "Plug";

export interface WorldNavItem {
  id: string;
  label: string;
  /** Route segment relative to the world's basePath. Empty string means the index route. */
  segment: string;
  icon: NavIconId;
  status: "ready" | "soon";
  /** Roles allowed to see this item. Omitted means every role. */
  roles?: readonly AdminRole[];
  /** Module required to see this item. Omitted means no module restriction. */
  module?: AdminModule;
}

export interface WorldNavSection {
  id: string;
  label: string;
  items: readonly WorldNavItem[];
}

export interface WorldDefinition {
  id: WorldId;
  label: string;
  subtitle: string;
  description: string;
  basePath: string;
  enabled: boolean;
  badge?: string;
  navSections: readonly WorldNavSection[];
}

export const DEFAULT_WORLDS: readonly WorldDefinition[] = [
  {
    id: "store",
    label: "Loja",
    subtitle: "Sua loja virtual",
    description: "Gerencie catálogo, vendas, conteúdo e operação da sua loja virtual.",
    basePath: "/store",
    enabled: true,
    navSections: [
      {
        id: "main",
        label: "Principal",
        items: [
          {
            id: "overview",
            label: "Visão geral",
            segment: "",
            icon: "LayoutDashboard",
            status: "ready",
          },
        ],
      },
      {
        id: "catalog",
        label: "Catálogo",
        items: [
          { id: "products", label: "Produtos", segment: "products", icon: "Package", status: "ready", module: "CATALOG" },
          { id: "categories", label: "Categorias", segment: "categories", icon: "FolderTree", status: "ready", module: "CATALOG" },
          { id: "stock", label: "Estoque", segment: "stock", icon: "Boxes", status: "soon", module: "CATALOG" },
        ],
      },
      {
        id: "sales",
        label: "Vendas",
        items: [
          { id: "orders", label: "Pedidos", segment: "orders", icon: "ShoppingBag", status: "soon", module: "ORDERS" },
          { id: "customers", label: "Clientes", segment: "customers", icon: "Users", status: "soon", module: "CUSTOMERS" },
          { id: "coupons", label: "Cupons", segment: "coupons", icon: "Ticket", status: "soon", module: "COUPONS" },
        ],
      },
      {
        id: "content",
        label: "Conteúdo",
        items: [
          { id: "banners", label: "Banners", segment: "banners", icon: "Image", status: "soon", module: "CONTENT" },
          { id: "blog", label: "Blog", segment: "blog", icon: "FileText", status: "soon", module: "CONTENT" },
          { id: "redirects", label: "Redirecionamentos", segment: "redirects", icon: "ArrowRightLeft", status: "ready", module: "CONTENT" },
        ],
      },
      {
        id: "operations",
        label: "Operação",
        items: [
          { id: "emails", label: "E-mails enviados", segment: "emails", icon: "Mail", status: "ready", module: "EMAILS" },
          { id: "audit", label: "Auditoria", segment: "audit", icon: "History", status: "ready", module: "AUDIT" },
          { id: "users", label: "Usuários", segment: "users", icon: "UserCog", status: "ready", roles: USER_MANAGEMENT_ROLES },
        ],
      },
    ],
  },
  {
    id: "mercado-livre",
    label: "Mercado Livre",
    subtitle: "Marketplace integrado",
    description: "Acompanhe anúncios, pedidos, perguntas e envios do Mercado Livre.",
    basePath: "/mercado-livre",
    enabled: false,
    badge: "Em breve",
    navSections: [
      {
        id: "main",
        label: "Principal",
        items: [
          {
            id: "overview",
            label: "Visão geral",
            segment: "",
            icon: "LayoutDashboard",
            status: "ready",
          },
        ],
      },
      {
        id: "channel",
        label: "Canal",
        items: [
          { id: "listings", label: "Anúncios", segment: "listings", icon: "Tag", status: "soon", module: "MERCADO_LIVRE" },
          { id: "ml-orders", label: "Pedidos ML", segment: "orders", icon: "ShoppingBag", status: "soon", module: "MERCADO_LIVRE" },
          { id: "questions", label: "Perguntas", segment: "questions", icon: "MessageSquare", status: "soon", module: "MERCADO_LIVRE" },
          { id: "shipments", label: "Envios", segment: "shipments", icon: "Truck", status: "soon", module: "MERCADO_LIVRE" },
          { id: "connection", label: "Conexão", segment: "connection", icon: "Plug", status: "soon", module: "INTEGRATIONS" },
        ],
      },
    ],
  },
];

export function getDefaultWorld(worlds: readonly WorldDefinition[]): WorldDefinition {
  const firstEnabled = worlds.find((world) => world.enabled);
  if (!firstEnabled) {
    throw new Error("At least one admin world must be enabled.");
  }
  return firstEnabled;
}

export function getWorldItemPath(world: WorldDefinition, item: WorldNavItem): string {
  return item.segment ? `${world.basePath}/${item.segment}` : world.basePath;
}

export function getAllWorldItems(world: WorldDefinition): WorldNavItem[] {
  return world.navSections.flatMap((section) => section.items);
}

export function filterWorldForUser(
  world: WorldDefinition,
  user: Pick<AdminUser, "role" | "modules">,
): WorldDefinition {
  const navSections = world.navSections
    .map((section) => ({
      ...section,
      items: section.items.filter(
        (item) =>
          (!item.roles || item.roles.includes(user.role)) &&
          (!item.module || user.modules.includes(item.module)),
      ),
    }))
    .filter((section) => section.items.length > 0);
  return { ...world, navSections };
}
