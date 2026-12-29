import type { components } from "@open-commerce/api-client";
import { AlertTriangle, ArrowLeft, Bold, Globe, Heading2, Italic, Link as LinkIcon, List, RotateCcw } from "lucide-react";
import { useCallback, useMemo, useRef, useState } from "react";
import type { FormEvent } from "react";
import { EntityHistory } from "../../history/EntityHistory";
import { getApi } from "../../lib/api";
import {
  buildCategoryTree,
  BUTTON,
  extractProblem,
  INPUT,
  ORIGIN_OPTIONS,
  PANEL,
  PRIMARY,
  PRODUCT_ERRORS,
  PRODUCT_FIELD_LABELS,
  REQUIREMENT_LABELS,
  SECONDARY,
  slugFromName,
  STATUS_BADGE_CLASSES,
  STATUS_LABELS,
} from "./productConstants";
import type { Category, Product, ProductStatus } from "./productConstants";
import { ProductImagesSection } from "./ProductImagesSection";
import { ProductVariantsSection } from "./ProductVariantsSection";

interface ProductEditorProps {
  categories: readonly Category[];
  product?: Product;
  onBack: (shouldReload?: boolean) => void;
  onProductUpdated: (product: Product) => void;
}

function formatHistoryValue(
  field: string,
  value: string | null | undefined,
  categoryNames: ReadonlyMap<string, string>,
) {
  if (value == null || value === "") return value;
  if (field === "mainCategoryId") return categoryNames.get(value) ?? value;
  if (field === "extraCategoryIds") {
    const raw = value.replace(/^\[|\]$/g, "").trim();
    if (!raw) return null;
    return raw.split(",").map((part) => {
      const id = part.trim();
      return categoryNames.get(id) ?? id;
    }).join(", ");
  }
  if (field === "originCode") return ORIGIN_OPTIONS.find((opt) => opt.value === value)?.label ?? value;
  if (field === "status") return STATUS_LABELS[value as ProductStatus] ?? value;
  return value;
}

export function ProductEditor({ categories, product, onBack, onProductUpdated }: ProductEditorProps) {
  const descriptionRef = useRef<HTMLTextAreaElement>(null);
  const [name, setName] = useState(product?.name ?? "");
  const [slug, setSlug] = useState(product?.slug);
  const [mainCategoryId, setMainCategoryId] = useState(product?.mainCategoryId ?? "");
  const [extraCategoryIds, setExtraCategoryIds] = useState<string[]>(product?.extraCategoryIds ?? []);
  const [descriptionHtml, setDescriptionHtml] = useState(product?.descriptionHtml ?? "");
  const [seoTitle, setSeoTitle] = useState(product?.seoTitle ?? "");
  const [seoDescription, setSeoDescription] = useState(product?.seoDescription ?? "");
  const [ncm, setNcm] = useState(product?.ncm ?? "");
  const [originCode, setOriginCode] = useState(product?.originCode ?? "");
  const [defaultCfop, setDefaultCfop] = useState(product?.defaultCfop ?? "");
  const [cstCsosn, setCstCsosn] = useState(product?.cstCsosn ?? "");
  const [cClassTrib, setCClassTrib] = useState(product?.cClassTrib ?? "");
  const [formVersion, setFormVersion] = useState<number | undefined>(product?.version);
  const [saving, setSaving] = useState(false);
  const [statusBusy, setStatusBusy] = useState(false);
  const [error, setError] = useState("");
  const [statusError, setStatusError] = useState("");
  const [statusMissing, setStatusMissing] = useState<string[]>([]);
  const [stale, setStale] = useState(false);
  const [refreshCount, setRefreshCount] = useState(0);

  const tree = useMemo(() => buildCategoryTree(categories), [categories]);
  const categoryNames = useMemo(() => new Map(categories.map((c) => [c.id, c.name])), [categories]);

  const effectiveSlug = slug ?? slugFromName(name);
  const previewTitle = seoTitle.trim() || name.trim() || "Nome do produto";
  const previewDescription =
    seoDescription.trim() || "Resumo opcional exibido abaixo do link nos resultados de busca e compartilhamentos.";

  const refreshProduct = useCallback(async (id: string) => {
    const { data } = await getApi().GET("/api/admin/products/{id}", { params: { path: { id } } });
    if (data) {
      onProductUpdated(data);
      setStatusError("");
      setStatusMissing([]);
      setRefreshCount((count) => count + 1);
    }
  }, [onProductUpdated]);

  const loadHistory = useCallback(async (id: string) => {
    const { data } = await getApi().GET("/api/admin/products/{id}/history", { params: { path: { id } } });
    if (!data) throw new Error("Could not load product history");
    return data.map((revision) => ({
      ...revision,
      changes: revision.changes.map((change) => ({
        ...change,
        before: formatHistoryValue(change.field, change.before, categoryNames),
        after: formatHistoryValue(change.field, change.after, categoryNames),
      })),
    }));
  }, [categoryNames]);

  function toggleExtraCategory(categoryId: string) {
    setExtraCategoryIds((current) =>
      current.includes(categoryId)
        ? current.filter((id) => id !== categoryId)
        : [...current, categoryId],
    );
  }

  function wrapSelection(before: string, after: string, fallback: string) {
    const el = descriptionRef.current;
    if (!el) {
      setDescriptionHtml((current) => current + before + fallback + after);
      return;
    }
    const start = el.selectionStart ?? descriptionHtml.length;
    const end = el.selectionEnd ?? descriptionHtml.length;
    const selected = descriptionHtml.slice(start, end) || fallback;
    const next = descriptionHtml.slice(0, start) + before + selected + after + descriptionHtml.slice(end);
    setDescriptionHtml(next);
  }

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const payload: components["schemas"]["CreateProductRequest"] = {
      mainCategoryId,
      extraCategoryIds: extraCategoryIds.filter((id) => id !== mainCategoryId),
      name: name.trim(),
      slug: effectiveSlug,
      descriptionHtml: descriptionHtml.trim() || undefined,
      seoTitle: seoTitle.trim() || undefined,
      seoDescription: seoDescription.trim() || undefined,
      ncm: ncm.trim() || undefined,
      originCode: originCode || undefined,
      defaultCfop: defaultCfop.trim() || undefined,
      cstCsosn: cstCsosn.trim() || undefined,
      cClassTrib: cClassTrib.trim() || undefined,
    };

    setSaving(true);
    setError("");
    try {
      const api = getApi();
      const result = product
        ? await api.PUT("/api/admin/products/{id}", {
          params: { path: { id: product.id } },
          body: { ...payload, version: formVersion ?? product.version },
        })
        : await api.POST("/api/admin/products", { body: payload });

      if (result.data) {
        const saved = result.data;
        setName(saved.name);
        setSlug(saved.slug);
        setMainCategoryId(saved.mainCategoryId);
        setExtraCategoryIds(saved.extraCategoryIds);
        setDescriptionHtml(saved.descriptionHtml ?? "");
        setSeoTitle(saved.seoTitle ?? "");
        setSeoDescription(saved.seoDescription ?? "");
        setNcm(saved.ncm ?? "");
        setOriginCode(saved.originCode ?? "");
        setDefaultCfop(saved.defaultCfop ?? "");
        setCstCsosn(saved.cstCsosn ?? "");
        setCClassTrib(saved.cClassTrib ?? "");
        setFormVersion(saved.version);
        onProductUpdated(saved);
        setRefreshCount((count) => count + 1);
        return;
      }
      const problem = extractProblem(result.error);
      if (problem.code === "product-conflict" || problem.code === "product-not-found") {
        setStale(true);
      }
      setError(PRODUCT_ERRORS[problem.code] ?? "Não foi possível salvar o produto. Tente novamente.");
    } catch {
      setError("Não foi possível salvar o produto. Verifique a conexão e tente novamente.");
    } finally {
      setSaving(false);
    }
  }

  async function changeStatus(targetStatus: ProductStatus) {
    if (!product) return;
    setStatusBusy(true);
    setStatusError("");
    setStatusMissing([]);
    try {
      const { data, error: apiError } = await getApi().PATCH("/api/admin/products/{id}/status", {
        params: { path: { id: product.id } },
        body: { status: targetStatus, version: formVersion ?? product.version },
      });
      if (data) {
        setFormVersion(data.version);
        onProductUpdated(data);
        setRefreshCount((count) => count + 1);
        return;
      }
      const problem = extractProblem(apiError);
      if (problem.code === "product-conflict" || problem.code === "product-not-found") {
        setStale(true);
      }
      setStatusMissing(problem.missingRequirements);
      setStatusError(PRODUCT_ERRORS[problem.code] ?? "Não foi possível alterar o status do produto.");
    } catch {
      setStatusError("Não foi possível alterar o status. Verifique a conexão e tente novamente.");
    } finally {
      setStatusBusy(false);
    }
  }

  const badge = product ? STATUS_BADGE_CLASSES[product.status] : STATUS_BADGE_CLASSES.DRAFT;

  return (
    <div className="space-y-5">
      <div className={PANEL + " space-y-4"}>
        <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
          <div>
            <button
              type="button"
              onClick={() => onBack(stale || refreshCount > 0)}
              className="mb-3 inline-flex min-h-8 items-center gap-1.5 rounded-md px-1.5 text-xs font-medium text-[var(--ink-secondary)] transition-colors hover:bg-[var(--surface-canvas)] hover:text-[var(--ink-primary)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--accent)]"
            >
              <ArrowLeft size={14} aria-hidden="true" />
              Voltar para produtos
            </button>
            <div className="flex flex-wrap items-center gap-2.5">
              <h2 className="text-xl font-semibold tracking-tight text-[var(--ink-primary)]">
                {product ? product.name : "Novo produto"}
              </h2>
              {product && (
                <span className={badge.pill}>
                  <span aria-hidden="true" className={badge.dot} />
                  {STATUS_LABELS[product.status]}
                </span>
              )}
            </div>
            <p className="mt-1 text-sm text-[var(--ink-secondary)]">
              {product
                ? "Atualize os dados do produto, suas variações, imagens e status de venda."
                : "Crie o rascunho primeiro; em seguida adicione variações e imagens para colocar o produto à venda."}
            </p>
          </div>

          {product && (
            <div className="flex flex-wrap items-center gap-2">
              {product.status !== "ACTIVE" && (
                <button
                  type="button"
                  className={PRIMARY}
                  disabled={statusBusy}
                  onClick={() => changeStatus("ACTIVE")}
                >
                  Colocar à venda
                </button>
              )}
              {product.status === "ACTIVE" && (
                <button
                  type="button"
                  className={SECONDARY}
                  disabled={statusBusy}
                  onClick={() => changeStatus("ARCHIVED")}
                >
                  Tirar de venda
                </button>
              )}
              {product.status === "ARCHIVED" && (
                <button
                  type="button"
                  className={SECONDARY}
                  disabled={statusBusy}
                  onClick={() => changeStatus("DRAFT")}
                >
                  Voltar para rascunho
                </button>
              )}
            </div>
          )}
        </div>

        {product && product.status !== "ACTIVE" && product.missingActivationRequirements.length > 0 && (
          <div className="flex gap-3 rounded-lg border border-amber-200 bg-amber-50 p-4 text-sm text-amber-900">
            <AlertTriangle size={18} aria-hidden="true" className="mt-0.5 shrink-0 text-amber-600" />
            <div>
              <p className="font-medium">Falta para colocar à venda:</p>
              <ul className="mt-1 list-disc space-y-0.5 pl-5 text-xs">
                {product.missingActivationRequirements.map((code) => (
                  <li key={code}>{REQUIREMENT_LABELS[code] ?? code}</li>
                ))}
              </ul>
            </div>
          </div>
        )}

        {statusError && (
          <div role="alert" className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
            <p>{statusError}</p>
            {statusMissing.length > 0 && (
              <ul className="mt-1.5 list-disc space-y-0.5 pl-5 text-xs">
                {statusMissing.map((code) => (
                  <li key={code}>{REQUIREMENT_LABELS[code] ?? code}</li>
                ))}
              </ul>
            )}
          </div>
        )}
      </div>

      <form className={PANEL} onSubmit={save}>
        <fieldset disabled={saving} className="min-w-0 space-y-6">
          <div className="grid gap-x-5 gap-y-4 sm:grid-cols-2">
            <div>
              <label htmlFor="product-name" className="block text-sm font-medium text-[var(--ink-primary)]">
                Nome
              </label>
              <input
                id="product-name"
                className={INPUT + " mt-1.5"}
                autoFocus={!product}
                required
                maxLength={255}
                placeholder="Ex.: Camiseta básica de algodão"
                value={name}
                onChange={(e) => setName(e.target.value)}
              />
            </div>

            <div>
              <div className="flex items-center justify-between gap-2">
                <label htmlFor="product-slug" className="text-sm font-medium text-[var(--ink-primary)]">
                  Slug
                </label>
                {product ? (
                  <span className="rounded-full bg-[var(--surface-nav)] px-2 py-0.5 text-[11px] font-medium text-[var(--ink-secondary)]">
                    Preservado ao renomear
                  </span>
                ) : slug === undefined ? (
                  <span className="rounded-full bg-[var(--accent-soft)] px-2 py-0.5 text-[11px] font-medium text-[var(--accent)]">
                    Automático
                  </span>
                ) : (
                  <button
                    type="button"
                    onClick={() => setSlug(undefined)}
                    className="inline-flex items-center gap-1 rounded-md px-1.5 py-0.5 text-[11px] font-medium text-[var(--accent)] transition-colors hover:bg-[var(--accent-soft)]"
                  >
                    <RotateCcw size={12} aria-hidden="true" />
                    Usar do nome
                  </button>
                )}
              </div>
              <input
                id="product-slug"
                className={INPUT + " mt-1.5 font-mono"}
                required
                maxLength={255}
                pattern="[a-z0-9]+(-[a-z0-9]+)*"
                value={effectiveSlug}
                onChange={(e) => setSlug(e.target.value)}
              />
              <p className="mt-1 font-mono text-xs text-[var(--ink-tertiary)]">
                Endereço: /produto/{effectiveSlug || "seu-produto"}
              </p>
            </div>

            <div className="sm:col-span-2">
              <label htmlFor="product-main-category" className="block text-sm font-medium text-[var(--ink-primary)]">
                Categoria principal
              </label>
              <select
                id="product-main-category"
                className={INPUT + " mt-1.5"}
                required
                value={mainCategoryId}
                onChange={(e) => setMainCategoryId(e.target.value)}
              >
                <option value="">Selecione uma categoria</option>
                {tree.map(({ item, path }) => (
                  <option key={item.id} value={item.id}>
                    {path}{item.active ? "" : " (inativa)"}
                  </option>
                ))}
              </select>
            </div>

            {tree.filter(({ item }) => item.id !== mainCategoryId).length > 0 && (
              <div className="sm:col-span-2">
                <span className="block text-sm font-medium text-[var(--ink-primary)]">
                  Categorias extras (opcional)
                </span>
                <div className="mt-2 grid gap-2 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] p-3 sm:grid-cols-2 lg:grid-cols-3">
                  {tree
                    .filter(({ item }) => item.id !== mainCategoryId)
                    .map(({ item, path }) => (
                      <label key={item.id} className="flex items-center gap-2 text-xs text-[var(--ink-primary)]">
                        <input
                          type="checkbox"
                          className="size-4 rounded accent-[var(--accent)]"
                          checked={extraCategoryIds.includes(item.id)}
                          onChange={() => toggleExtraCategory(item.id)}
                        />
                        <span className="truncate">{path}</span>
                      </label>
                    ))}
                </div>
              </div>
            )}

            <div className="sm:col-span-2">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <label htmlFor="product-description" className="text-sm font-medium text-[var(--ink-primary)]">
                  Descrição (opcional)
                </label>
                <div className="flex flex-wrap gap-1" role="toolbar" aria-label="Formatação da descrição">
                  <button
                    type="button"
                    className={BUTTON + " min-h-8 px-2.5 text-xs text-[var(--ink-secondary)] hover:bg-[var(--surface-subtle)]"}
                    title="Negrito"
                    aria-label="Inserir negrito"
                    onClick={() => wrapSelection("<strong>", "</strong>", "texto")}
                  >
                    <Bold size={14} aria-hidden="true" />
                  </button>
                  <button
                    type="button"
                    className={BUTTON + " min-h-8 px-2.5 text-xs text-[var(--ink-secondary)] hover:bg-[var(--surface-subtle)]"}
                    title="Itálico"
                    aria-label="Inserir itálico"
                    onClick={() => wrapSelection("<em>", "</em>", "texto")}
                  >
                    <Italic size={14} aria-hidden="true" />
                  </button>
                  <button
                    type="button"
                    className={BUTTON + " min-h-8 px-2.5 text-xs text-[var(--ink-secondary)] hover:bg-[var(--surface-subtle)]"}
                    title="Subtítulo"
                    aria-label="Inserir subtítulo"
                    onClick={() => wrapSelection("<h3>", "</h3>", "Subtítulo")}
                  >
                    <Heading2 size={14} aria-hidden="true" />
                  </button>
                  <button
                    type="button"
                    className={BUTTON + " min-h-8 px-2.5 text-xs text-[var(--ink-secondary)] hover:bg-[var(--surface-subtle)]"}
                    title="Lista"
                    aria-label="Inserir lista"
                    onClick={() => wrapSelection("<ul>\n  <li>", "</li>\n</ul>", "Item")}
                  >
                    <List size={14} aria-hidden="true" />
                  </button>
                  <button
                    type="button"
                    className={BUTTON + " min-h-8 px-2.5 text-xs text-[var(--ink-secondary)] hover:bg-[var(--surface-subtle)]"}
                    title="Link"
                    aria-label="Inserir link"
                    onClick={() => wrapSelection('<a href="https://">', "</a>", "link")}
                  >
                    <LinkIcon size={14} aria-hidden="true" />
                  </button>
                </div>
              </div>
              <textarea
                ref={descriptionRef}
                id="product-description"
                className={INPUT + " mt-1.5 font-mono text-xs"}
                rows={6}
                maxLength={50000}
                placeholder="<p>Descreva materiais, medidas e diferenciais do produto.</p>"
                value={descriptionHtml}
                onChange={(e) => setDescriptionHtml(e.target.value)}
              />
              <p className="mt-1 text-xs text-[var(--ink-tertiary)]">
                HTML simples é aceito. Scripts, eventos inline e tags inseguras são removidos automaticamente ao salvar.
              </p>
            </div>
          </div>

          <section className="border-t border-[var(--border-hairline)] pt-6" aria-labelledby="product-fiscal-heading">
            <div className="mb-4 flex flex-wrap items-center gap-2">
              <h3 id="product-fiscal-heading" className="text-base font-semibold text-[var(--ink-primary)]">
                Dados fiscais (NF-e)
              </h3>
              <span className="rounded-full bg-[var(--surface-nav)] px-2.5 py-0.5 text-xs font-medium text-[var(--ink-secondary)]">
                Opcional
              </span>
            </div>
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              <div>
                <label htmlFor="product-ncm" className="block text-sm font-medium text-[var(--ink-primary)]">
                  NCM
                </label>
                <input
                  id="product-ncm"
                  className={INPUT + " mt-1.5 font-mono"}
                  maxLength={8}
                  pattern="[0-9]{8}"
                  title="Informe exatamente 8 dígitos numéricos"
                  placeholder="8 dígitos (ex.: 61091000)"
                  value={ncm}
                  onChange={(e) => setNcm(e.target.value)}
                />
              </div>

              <div className="sm:col-span-2 lg:col-span-2">
                <label htmlFor="product-origin" className="block text-sm font-medium text-[var(--ink-primary)]">
                  Origem da mercadoria
                </label>
                <select
                  id="product-origin"
                  className={INPUT + " mt-1.5"}
                  value={originCode}
                  onChange={(e) => setOriginCode(e.target.value)}
                >
                  {ORIGIN_OPTIONS.map((opt) => (
                    <option key={opt.value} value={opt.value}>{opt.label}</option>
                  ))}
                </select>
              </div>

              <div>
                <label htmlFor="product-cfop" className="block text-sm font-medium text-[var(--ink-primary)]">
                  CFOP padrão
                </label>
                <input
                  id="product-cfop"
                  className={INPUT + " mt-1.5 font-mono"}
                  maxLength={4}
                  pattern="[123567][0-9]{3}"
                  title="Informe 4 dígitos iniciando em 1, 2, 3, 5, 6 ou 7"
                  placeholder="Ex.: 5102"
                  value={defaultCfop}
                  onChange={(e) => setDefaultCfop(e.target.value)}
                />
              </div>

              <div>
                <label htmlFor="product-cst" className="block text-sm font-medium text-[var(--ink-primary)]">
                  CST / CSOSN
                </label>
                <input
                  id="product-cst"
                  className={INPUT + " mt-1.5 font-mono"}
                  maxLength={3}
                  pattern="([0-9]{2}|[0-9]{3})"
                  title="Informe 2 ou 3 dígitos numéricos"
                  placeholder="2 ou 3 dígitos (ex.: 102)"
                  value={cstCsosn}
                  onChange={(e) => setCstCsosn(e.target.value)}
                />
              </div>

              <div>
                <label htmlFor="product-cclasstrib" className="block text-sm font-medium text-[var(--ink-primary)]">
                  cClassTrib (IBS/CBS)
                </label>
                <input
                  id="product-cclasstrib"
                  className={INPUT + " mt-1.5 font-mono"}
                  maxLength={6}
                  pattern="[0-9]{6}"
                  title="Informe exatamente 6 dígitos numéricos"
                  placeholder="6 dígitos"
                  value={cClassTrib}
                  onChange={(e) => setCClassTrib(e.target.value)}
                />
              </div>
            </div>
          </section>

          <section className="border-t border-[var(--border-hairline)] pt-6" aria-labelledby="product-seo-heading">
            <div className="mb-4 flex flex-wrap items-center gap-2">
              <h3 id="product-seo-heading" className="text-base font-semibold text-[var(--ink-primary)]">
                SEO e buscadores
              </h3>
              <span className="rounded-full bg-[var(--surface-nav)] px-2.5 py-0.5 text-xs font-medium text-[var(--ink-secondary)]">
                Opcional
              </span>
            </div>

            <div className="mb-4 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] p-4" aria-label="Prévia no Google">
              <div className="mb-2 flex items-center gap-1.5 text-[11px] font-medium text-[var(--ink-tertiary)]">
                <Globe size={13} aria-hidden="true" />
                <span>Prévia no Google</span>
              </div>
              <p className="truncate text-xs text-[var(--ink-tertiary)]">
                sualoja.com.br › produto › {effectiveSlug || "novo-produto"}
              </p>
              <p className="mt-0.5 truncate text-[15px] font-medium text-[var(--accent)]">
                {previewTitle}
              </p>
              <p className="mt-0.5 line-clamp-2 text-xs leading-relaxed text-[var(--ink-secondary)]">
                {previewDescription}
              </p>
            </div>

            <div className="space-y-4">
              <div>
                <label htmlFor="product-seo-title" className="block text-sm font-medium text-[var(--ink-primary)]">
                  Título SEO
                </label>
                <input
                  id="product-seo-title"
                  className={INPUT + " mt-1.5"}
                  maxLength={255}
                  placeholder="Se vazio, usa o nome do produto"
                  value={seoTitle}
                  onChange={(e) => setSeoTitle(e.target.value)}
                />
              </div>

              <div>
                <label htmlFor="product-seo-description" className="block text-sm font-medium text-[var(--ink-primary)]">
                  Descrição SEO
                </label>
                <textarea
                  id="product-seo-description"
                  className={INPUT + " mt-1.5"}
                  rows={3}
                  maxLength={500}
                  placeholder="Resumo curto para aparecer abaixo do link nos buscadores"
                  value={seoDescription}
                  onChange={(e) => setSeoDescription(e.target.value)}
                />
              </div>
            </div>
          </section>
        </fieldset>

        {error && (
          <p role="alert" className="mt-4 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
            {error}
          </p>
        )}

        <div className="mt-6 flex flex-wrap justify-end gap-3 border-t border-[var(--border-hairline)] pt-5">
          <button type="button" className={SECONDARY} disabled={saving} onClick={() => onBack(stale || refreshCount > 0)}>
            Cancelar
          </button>
          <button className={PRIMARY} disabled={saving}>
            {saving ? "Salvando…" : product ? "Salvar alterações" : "Criar rascunho"}
          </button>
        </div>
      </form>

      {product && (
        <>
          <ProductVariantsSection
            productId={product.id}
            variants={product.variants}
            onChanged={() => void refreshProduct(product.id)}
          />
          <ProductImagesSection
            productId={product.id}
            images={product.images}
            onChanged={() => void refreshProduct(product.id)}
          />
          <div className={PANEL + " wrap-anywhere"}>
            <EntityHistory
              key={`${product.id}-${refreshCount}`}
              id={product.id}
              load={loadHistory}
              fieldLabels={PRODUCT_FIELD_LABELS}
            />
          </div>
        </>
      )}
    </div>
  );
}
