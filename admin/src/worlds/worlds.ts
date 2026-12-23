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
          { id: "products", label: "Produtos", segment: "products", icon: "Package", status: "soon" },
          { id: "categories", label: "Categorias", segment: "categories", icon: "FolderTree", status: "soon" },
          { id: "stock", label: "Estoque", segment: "stock", icon: "Boxes", status: "soon" },
        ],
      },
      {
        id: "sales",
        label: "Vendas",
        items: [
          { id: "orders", label: "Pedidos", segment: "orders", icon: "ShoppingBag", status: "soon" },
          { id: "customers", label: "Clientes", segment: "customers", icon: "Users", status: "soon" },
          { id: "coupons", label: "Cupons", segment: "coupons", icon: "Ticket", status: "soon" },
        ],
      },
      {
        id: "content",
        label: "Conteúdo",
        items: [
          { id: "banners", label: "Banners", segment: "banners", icon: "Image", status: "soon" },
          { id: "blog", label: "Blog", segment: "blog", icon: "FileText", status: "soon" },
          { id: "redirects", label: "Redirecionamentos", segment: "redirects", icon: "ArrowRightLeft", status: "soon" },
        ],
      },
      {
        id: "operations",
        label: "Operação",
        items: [
          { id: "emails", label: "E-mails enviados", segment: "emails", icon: "Mail", status: "ready" },
          { id: "audit", label: "Auditoria", segment: "audit", icon: "History", status: "soon" },
          { id: "users", label: "Usuários", segment: "users", icon: "UserCog", status: "soon" },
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
          { id: "listings", label: "Anúncios", segment: "listings", icon: "Tag", status: "soon" },
          { id: "ml-orders", label: "Pedidos ML", segment: "orders", icon: "ShoppingBag", status: "soon" },
          { id: "questions", label: "Perguntas", segment: "questions", icon: "MessageSquare", status: "soon" },
          { id: "shipments", label: "Envios", segment: "shipments", icon: "Truck", status: "soon" },
          { id: "connection", label: "Conexão", segment: "connection", icon: "Plug", status: "soon" },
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
