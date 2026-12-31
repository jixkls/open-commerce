import type { components } from "@open-commerce/api-client";

export type Category = components["schemas"]["AdminCategoryResponse"];
export type Product = components["schemas"]["AdminProductResponse"];
export type ProductSummary = components["schemas"]["AdminProductSummaryResponse"];
export type ProductVariant = components["schemas"]["AdminProductVariantResponse"];
export type ProductImage = components["schemas"]["AdminProductImageResponse"];
export type ProductStatus = Product["status"];

export const PANEL = "rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 sm:p-6";
export const INPUT =
  "min-h-10 w-full rounded-lg border border-[var(--border-strong)] bg-[var(--surface-canvas)] px-3 py-2 text-sm font-normal text-[var(--ink-primary)] placeholder:text-[var(--ink-muted)] transition-colors focus:bg-[var(--surface-card)] focus-visible:outline-2 focus-visible:outline-offset-0 focus-visible:outline-[var(--accent)]";
export const BUTTON =
  "inline-flex min-h-10 items-center justify-center gap-2 rounded-lg px-4 text-sm font-medium transition-[opacity,background-color,transform] duration-150 active:scale-[0.98] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--accent)] disabled:cursor-not-allowed disabled:opacity-50";
export const PRIMARY = BUTTON + " bg-[var(--accent)] text-white hover:opacity-90";
export const SECONDARY =
  BUTTON + " border border-[var(--border-strong)] bg-[var(--surface-card)] text-[var(--ink-primary)] hover:bg-[var(--surface-subtle)]";
export const DANGER =
  BUTTON + " border border-red-200 bg-[var(--surface-card)] text-red-700 hover:bg-red-50";

export const STATUS_LABELS: Record<ProductStatus, string> = {
  DRAFT: "Rascunho",
  ACTIVE: "À venda",
  ARCHIVED: "Arquivado",
};

export const STATUS_BADGE_CLASSES: Record<ProductStatus, { pill: string; dot: string }> = {
  ACTIVE: {
    pill: "inline-flex shrink-0 items-center gap-1.5 rounded-full bg-emerald-50 px-2.5 py-1 text-xs font-medium text-emerald-800",
    dot: "h-1.5 w-1.5 rounded-full bg-emerald-600",
  },
  DRAFT: {
    pill: "inline-flex shrink-0 items-center gap-1.5 rounded-full bg-amber-50 px-2.5 py-1 text-xs font-medium text-amber-800",
    dot: "h-1.5 w-1.5 rounded-full bg-amber-500",
  },
  ARCHIVED: {
    pill: "inline-flex shrink-0 items-center gap-1.5 rounded-full bg-[var(--surface-nav)] px-2.5 py-1 text-xs font-medium text-[var(--ink-tertiary)]",
    dot: "h-1.5 w-1.5 rounded-full bg-[var(--ink-muted)]",
  },
};

export const REQUIREMENT_LABELS: Readonly<Record<string, string>> = {
  INACTIVE_MAIN_CATEGORY: "A categoria principal precisa estar ativa.",
  MISSING_ACTIVE_VARIANT: "Cadastre pelo menos uma variação ativa.",
  MISSING_VARIANT_PRICE: "Informe o preço em todas as variações ativas.",
  MISSING_VARIANT_WEIGHT: "Informe o peso (em gramas) em todas as variações ativas.",
  MISSING_VARIANT_DIMENSIONS: "Informe altura, largura e comprimento (em cm) em todas as variações ativas.",
  MISSING_IMAGE: "Envie pelo menos uma imagem do produto.",
};

export const PRODUCT_ERRORS: Readonly<Record<string, string>> = {
  "product-slug-duplicate": "Esse slug já está em uso por outro produto. Escolha outro.",
  "product-not-found": "Produto não encontrado. Atualize a página.",
  "product-conflict": "Outra pessoa alterou este produto. Atualize a página antes de salvar.",
  "product-activation-requirements": "O produto ainda não cumpre todos os requisitos para entrar à venda.",
  "category-not-found": "Categoria selecionada não encontrada. Atualize a página.",
  "variant-sku-duplicate": "Esse SKU já está em uso por outra variação. Escolha outro.",
  "variant-not-found": "Variação não encontrada. Atualize a página.",
  "variant-conflict": "Outra pessoa alterou esta variação. Atualize a página antes de salvar.",
  "invalid-variant-options": "Confira os nomes e valores das opções da variação.",
  "invalid-image": "Envie uma imagem válida (JPEG, PNG ou WebP) dentro do tamanho permitido.",
  "invalid-image-alt": "O texto alternativo da imagem deve ter no máximo 255 caracteres.",
  "invalid-image-order": "Não foi possível atualizar a ordem das imagens. Atualize a página.",
  "image-not-found": "Imagem não encontrada. Atualize a página.",
  "image-conflict": "Outra pessoa alterou esta imagem. Atualize a página.",
  "validation-error": "Confira os campos informados e tente novamente.",
};

export const ORIGIN_OPTIONS: readonly { value: string; label: string }[] = [
  { value: "", label: "Não informado" },
  { value: "0", label: "0 - Nacional" },
  { value: "1", label: "1 - Estrangeira (importação direta)" },
  { value: "2", label: "2 - Estrangeira (adquirida no mercado interno)" },
  { value: "3", label: "3 - Nacional com conteúdo de importação > 40% e ≤ 70%" },
  { value: "4", label: "4 - Nacional (processos produtivos básicos)" },
  { value: "5", label: "5 - Nacional com conteúdo de importação ≤ 40%" },
  { value: "6", label: "6 - Estrangeira (importação direta, sem similar nacional)" },
  { value: "7", label: "7 - Estrangeira (mercado interno, sem similar nacional)" },
  { value: "8", label: "8 - Nacional com conteúdo de importação > 70%" },
];

export const PRODUCT_FIELD_LABELS: Readonly<Record<string, string>> = {
  name: "Nome",
  slug: "Slug",
  mainCategoryId: "Categoria principal",
  extraCategoryIds: "Categorias extras",
  descriptionHtml: "Descrição",
  status: "Status",
  seoTitle: "Título SEO",
  seoDescription: "Descrição SEO",
  ncm: "NCM",
  originCode: "Origem",
  defaultCfop: "CFOP padrão",
  cstCsosn: "CST/CSOSN",
  cClassTrib: "cClassTrib",
};

export const VARIANT_FIELD_LABELS: Readonly<Record<string, string>> = {
  sku: "SKU",
  gtin: "GTIN/EAN",
  optionValues: "Opções",
  price: "Preço",
  compareAtPrice: "Preço \"de\"",
  weightGrams: "Peso (g)",
  heightCm: "Altura (cm)",
  widthCm: "Largura (cm)",
  lengthCm: "Comprimento (cm)",
  active: "Ativa",
};

const BRL_FORMATTER = new Intl.NumberFormat("pt-BR", {
  style: "currency",
  currency: "BRL",
});

export function formatBrl(value: number | null | undefined): string {
  if (value == null) return "—";
  return BRL_FORMATTER.format(value);
}

export function formatPriceRange(min: number | null | undefined, max: number | null | undefined): string {
  if (min == null && max == null) return "Sem preço";
  if (min != null && max != null && min !== max) return `${formatBrl(min)} – ${formatBrl(max)}`;
  return formatBrl(min ?? max);
}

export function slugFromName(name: string): string {
  return name.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase()
    .replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "");
}

export function buildCategoryTree(items: readonly Category[]) {
  const children = new Map<string, Category[]>();
  for (const item of items) {
    const parent = item.parentId ?? "";
    const siblings = children.get(parent);
    if (siblings) siblings.push(item);
    else children.set(parent, [item]);
  }
  const rows: { item: Category; path: string }[] = [];
  function visit(parent: string, prefix: string) {
    for (const item of children.get(parent) ?? []) {
      const path = prefix + item.name;
      rows.push({ item, path });
      visit(item.id, path + " › ");
    }
  }
  visit("", "");
  return rows;
}

export function extractProblem(error: unknown): { code: string; missingRequirements: string[] } {
  const problem = error as { type?: string; missingRequirements?: unknown } | undefined;
  const code = problem?.type?.split("/").pop() ?? "";
  const missingRequirements = Array.isArray(problem?.missingRequirements)
    ? problem.missingRequirements.filter((item): item is string => typeof item === "string")
    : [];
  return { code, missingRequirements };
}
