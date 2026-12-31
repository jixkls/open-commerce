import type { components } from "@open-commerce/api-client";
import { History, Pencil, Plus, Trash2 } from "lucide-react";
import { useState } from "react";
import type { FormEvent } from "react";
import { EntityHistory } from "../../history/EntityHistory";
import { getApi } from "../../lib/api";
import {
  BUTTON,
  extractProblem,
  formatBrl,
  INPUT,
  PANEL,
  PRIMARY,
  PRODUCT_ERRORS,
  REQUIREMENT_LABELS,
  SECONDARY,
  VARIANT_FIELD_LABELS,
} from "./productConstants";
import type { ProductVariant } from "./productConstants";

interface ProductVariantsSectionProps {
  productId: string;
  variants: readonly ProductVariant[];
  onChanged: () => void;
}

interface OptionRow {
  key: string;
  value: string;
}

function formatVariantHistoryValue(field: string, value: string | null | undefined) {
  if (value == null || value === "") return value;
  if (field === "active") return value === "true" ? "Sim" : value === "false" ? "Não" : value;
  return value;
}

function parseOptionalNumber(raw: string): number | undefined {
  const trimmed = raw.trim();
  if (!trimmed) return undefined;
  const parsed = Number(trimmed);
  return Number.isFinite(parsed) ? parsed : undefined;
}

export function ProductVariantsSection({ productId, variants, onChanged }: ProductVariantsSectionProps) {
  const [editing, setEditing] = useState<ProductVariant | "new">();
  const [historyVariantId, setHistoryVariantId] = useState<string>();

  return (
    <section aria-labelledby="product-variants-heading" className={PANEL + " space-y-4"}>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h3 id="product-variants-heading" className="text-base font-semibold text-[var(--ink-primary)]">
            Variações (SKU)
          </h3>
          <p className="mt-1 text-xs leading-relaxed text-[var(--ink-secondary)]">
            Cadastre cada versão comprável com SKU, preço, peso e dimensões para frete. Variações não são apagadas: inative quando necessário.
          </p>
        </div>
        {!editing && (
          <button type="button" className={PRIMARY + " shrink-0"} onClick={() => setEditing("new")}>
            <Plus size={16} aria-hidden="true" /> Nova variação
          </button>
        )}
      </div>

      {editing && (
        <VariantForm
          key={editing === "new" ? "new" : editing.id}
          productId={productId}
          variant={editing === "new" ? undefined : editing}
          onCancel={(shouldReload = false) => {
            setEditing(undefined);
            if (shouldReload) onChanged();
          }}
          onSaved={() => {
            setEditing(undefined);
            onChanged();
          }}
        />
      )}

      {variants.length === 0 ? (
        <p role="status" className="rounded-lg border border-dashed border-[var(--border-strong)] px-4 py-6 text-center text-sm text-[var(--ink-secondary)]">
          Nenhuma variação cadastrada ainda.
        </p>
      ) : (
        <ul className="divide-y divide-[var(--border-hairline)] rounded-lg border border-[var(--border-hairline)]">
          {variants.map((variant) => {
            const optionEntries = Object.entries(variant.optionValues);
            const hasDimensions = variant.heightCm != null && variant.widthCm != null && variant.lengthCm != null;
            const showingHistory = historyVariantId === variant.id;
            return (
              <li key={variant.id} className="space-y-3 p-4">
                <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
                  <div className="min-w-0 space-y-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-mono text-sm font-semibold text-[var(--ink-primary)]">{variant.sku}</span>
                      <span
                        className={
                          variant.active
                            ? "inline-flex items-center rounded-full bg-emerald-50 px-2 py-0.5 text-[11px] font-medium text-emerald-800"
                            : "inline-flex items-center rounded-full bg-[var(--surface-nav)] px-2 py-0.5 text-[11px] font-medium text-[var(--ink-tertiary)]"
                        }
                      >
                        {variant.active ? "Ativa" : "Inativa"}
                      </span>
                      {optionEntries.map(([key, value]) => (
                        <span
                          key={key}
                          className="rounded-md bg-[var(--surface-nav)] px-2 py-0.5 text-[11px] text-[var(--ink-secondary)]"
                        >
                          {key}: {value}
                        </span>
                      ))}
                    </div>
                    <p className="flex flex-wrap gap-x-3 gap-y-0.5 text-xs text-[var(--ink-secondary)] tabular-nums">
                      <span>Preço: <strong className="font-medium text-[var(--ink-primary)]">{formatBrl(variant.price)}</strong></span>
                      {variant.compareAtPrice != null && (
                        <span>De: {formatBrl(variant.compareAtPrice)}</span>
                      )}
                      <span>Peso: {variant.weightGrams != null ? `${variant.weightGrams} g` : "—"}</span>
                      <span>
                        Dimensões: {hasDimensions ? `${variant.heightCm}×${variant.widthCm}×${variant.lengthCm} cm` : "—"}
                      </span>
                      {variant.gtin && <span className="font-mono">GTIN: {variant.gtin}</span>}
                    </p>
                  </div>
                  <div className="flex shrink-0 items-center gap-2">
                    <button
                      type="button"
                      className={BUTTON + " px-3 text-[var(--ink-secondary)] hover:bg-[var(--surface-subtle)] hover:text-[var(--ink-primary)]"}
                      aria-expanded={showingHistory}
                      aria-label={`Histórico da variação ${variant.sku}`}
                      onClick={() => setHistoryVariantId(showingHistory ? undefined : variant.id)}
                    >
                      <History size={15} aria-hidden="true" />
                      <span>Histórico</span>
                    </button>
                    <button
                      type="button"
                      className={BUTTON + " px-3 text-[var(--accent)] hover:bg-[var(--accent-soft)]"}
                      aria-label={`Editar variação ${variant.sku}`}
                      onClick={() => setEditing(variant)}
                    >
                      <Pencil size={15} aria-hidden="true" />
                      <span>Editar</span>
                    </button>
                  </div>
                </div>
                {showingHistory && (
                  <div className="rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] p-3 wrap-anywhere">
                    <EntityHistory
                      key={`${variant.id}-${variant.version}`}
                      id={variant.id}
                      title={`Histórico de ${variant.sku}`}
                      fieldLabels={VARIANT_FIELD_LABELS}
                      load={async (variantId) => {
                        const { data } = await getApi().GET("/api/admin/products/{productId}/variants/{variantId}/history", {
                          params: { path: { productId, variantId } },
                        });
                        if (!data) throw new Error("Could not load variant history");
                        return data.map((revision) => ({
                          ...revision,
                          changes: revision.changes.map((change) => ({
                            ...change,
                            before: formatVariantHistoryValue(change.field, change.before),
                            after: formatVariantHistoryValue(change.field, change.after),
                          })),
                        }));
                      }}
                    />
                  </div>
                )}
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}

interface VariantFormProps {
  productId: string;
  variant?: ProductVariant;
  onCancel: (shouldReload?: boolean) => void;
  onSaved: () => void;
}

function VariantForm({ productId, variant, onCancel, onSaved }: VariantFormProps) {
  const [sku, setSku] = useState(variant?.sku ?? "");
  const [gtin, setGtin] = useState(variant?.gtin ?? "");
  const [price, setPrice] = useState(variant?.price != null ? String(variant.price) : "");
  const [compareAtPrice, setCompareAtPrice] = useState(variant?.compareAtPrice != null ? String(variant.compareAtPrice) : "");
  const [weightGrams, setWeightGrams] = useState(variant?.weightGrams != null ? String(variant.weightGrams) : "");
  const [heightCm, setHeightCm] = useState(variant?.heightCm != null ? String(variant.heightCm) : "");
  const [widthCm, setWidthCm] = useState(variant?.widthCm != null ? String(variant.widthCm) : "");
  const [lengthCm, setLengthCm] = useState(variant?.lengthCm != null ? String(variant.lengthCm) : "");
  const [active, setActive] = useState(variant?.active ?? true);
  const [options, setOptions] = useState<OptionRow[]>(() =>
    variant
      ? Object.entries(variant.optionValues).map(([key, value]) => ({ key, value }))
      : [],
  );
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [missing, setMissing] = useState<string[]>([]);
  const [stale, setStale] = useState(false);

  function updateOption(index: number, field: keyof OptionRow, value: string) {
    setOptions((current) => current.map((row, i) => (i === index ? { ...row, [field]: value } : row)));
  }

  function removeOption(index: number) {
    setOptions((current) => current.filter((_, i) => i !== index));
  }

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const optionValues: Record<string, string> = {};
    for (const row of options) {
      const k = row.key.trim();
      const v = row.value.trim();
      if (!k && !v) continue;
      if (!k || !v) {
        setError("Preencha nome e valor em todas as opções da variação.");
        return;
      }
      if (Object.prototype.hasOwnProperty.call(optionValues, k)) {
        setError(`A opção "${k}" foi informada mais de uma vez.`);
        return;
      }
      optionValues[k] = v;
    }

    const payload: components["schemas"]["CreateProductVariantRequest"] = {
      sku: sku.trim(),
      gtin: gtin.trim() || undefined,
      optionValues,
      price: parseOptionalNumber(price),
      compareAtPrice: parseOptionalNumber(compareAtPrice),
      weightGrams: parseOptionalNumber(weightGrams),
      heightCm: parseOptionalNumber(heightCm),
      widthCm: parseOptionalNumber(widthCm),
      lengthCm: parseOptionalNumber(lengthCm),
      active,
    };

    setSaving(true);
    setError("");
    setMissing([]);
    try {
      const api = getApi();
      const result = variant
        ? await api.PUT("/api/admin/products/{productId}/variants/{variantId}", {
          params: { path: { productId, variantId: variant.id } },
          body: { ...payload, version: variant.version },
        })
        : await api.POST("/api/admin/products/{productId}/variants", {
          params: { path: { productId } },
          body: payload,
        });

      if (result.data) {
        onSaved();
        return;
      }
      const problem = extractProblem(result.error);
      if (problem.code === "variant-conflict" || problem.code === "variant-not-found") {
        setStale(true);
      }
      setMissing(problem.missingRequirements);
      setError(PRODUCT_ERRORS[problem.code] ?? "Não foi possível salvar a variação. Tente novamente.");
    } catch {
      setError("Não foi possível salvar a variação. Verifique a conexão e tente novamente.");
    } finally {
      setSaving(false);
    }
  }

  return (
    <form onSubmit={save} className="rounded-lg border border-[var(--border-strong)] bg-[var(--surface-canvas)] p-4">
      <h4 className="mb-4 text-sm font-semibold text-[var(--ink-primary)]">
        {variant ? `Editar variação ${variant.sku}` : "Nova variação"}
      </h4>
      <fieldset disabled={saving} className="space-y-4">
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <div className="sm:col-span-2">
            <label htmlFor="variant-sku" className="block text-sm font-medium text-[var(--ink-primary)]">
              SKU
            </label>
            <input
              id="variant-sku"
              className={INPUT + " mt-1.5 font-mono"}
              required
              maxLength={100}
              placeholder="Ex.: CAM-PRT-M"
              value={sku}
              onChange={(e) => setSku(e.target.value)}
            />
          </div>

          <div className="sm:col-span-2">
            <label htmlFor="variant-gtin" className="block text-sm font-medium text-[var(--ink-primary)]">
              GTIN / EAN (opcional)
            </label>
            <input
              id="variant-gtin"
              className={INPUT + " mt-1.5 font-mono"}
              maxLength={14}
              pattern="([0-9]{8}|[0-9]{12}|[0-9]{13}|[0-9]{14})"
              title="Informe 8, 12, 13 ou 14 dígitos numéricos"
              placeholder="8, 12, 13 ou 14 dígitos"
              value={gtin}
              onChange={(e) => setGtin(e.target.value)}
            />
          </div>

          <div>
            <label htmlFor="variant-price" className="block text-sm font-medium text-[var(--ink-primary)]">
              Preço (R$)
            </label>
            <input
              id="variant-price"
              className={INPUT + " mt-1.5 tabular-nums"}
              type="number"
              step="0.01"
              min="0"
              placeholder="0.00"
              value={price}
              onChange={(e) => setPrice(e.target.value)}
            />
          </div>

          <div>
            <label htmlFor="variant-compare-price" className="block text-sm font-medium text-[var(--ink-primary)]">
              Preço &quot;de&quot; (opcional)
            </label>
            <input
              id="variant-compare-price"
              className={INPUT + " mt-1.5 tabular-nums"}
              type="number"
              step="0.01"
              min="0"
              placeholder="0.00"
              value={compareAtPrice}
              onChange={(e) => setCompareAtPrice(e.target.value)}
            />
          </div>

          <div>
            <label htmlFor="variant-weight" className="block text-sm font-medium text-[var(--ink-primary)]">
              Peso (g)
            </label>
            <input
              id="variant-weight"
              className={INPUT + " mt-1.5 tabular-nums"}
              type="number"
              min="1"
              step="1"
              placeholder="Ex.: 300"
              value={weightGrams}
              onChange={(e) => setWeightGrams(e.target.value)}
            />
          </div>

          <div>
            <label htmlFor="variant-height" className="block text-sm font-medium text-[var(--ink-primary)]">
              Altura (cm)
            </label>
            <input
              id="variant-height"
              className={INPUT + " mt-1.5 tabular-nums"}
              type="number"
              min="1"
              step="1"
              placeholder="Ex.: 5"
              value={heightCm}
              onChange={(e) => setHeightCm(e.target.value)}
            />
          </div>

          <div>
            <label htmlFor="variant-width" className="block text-sm font-medium text-[var(--ink-primary)]">
              Largura (cm)
            </label>
            <input
              id="variant-width"
              className={INPUT + " mt-1.5 tabular-nums"}
              type="number"
              min="1"
              step="1"
              placeholder="Ex.: 20"
              value={widthCm}
              onChange={(e) => setWidthCm(e.target.value)}
            />
          </div>

          <div>
            <label htmlFor="variant-length" className="block text-sm font-medium text-[var(--ink-primary)]">
              Comprimento (cm)
            </label>
            <input
              id="variant-length"
              className={INPUT + " mt-1.5 tabular-nums"}
              type="number"
              min="1"
              step="1"
              placeholder="Ex.: 30"
              value={lengthCm}
              onChange={(e) => setLengthCm(e.target.value)}
            />
          </div>
        </div>

        <div className="space-y-2">
          <div className="flex items-center justify-between gap-2">
            <span className="text-sm font-medium text-[var(--ink-primary)]">Opções da variação (opcional)</span>
            <button
              type="button"
              className={SECONDARY + " min-h-8 px-3 text-xs"}
              onClick={() => setOptions((current) => [...current, { key: "", value: "" }])}
            >
              <Plus size={14} aria-hidden="true" /> Adicionar opção
            </button>
          </div>
          {options.map((row, index) => (
            <div key={index} className="grid grid-cols-[1fr_1fr_auto] gap-2">
              <input
                className={INPUT}
                aria-label={`Nome da opção ${index + 1}`}
                placeholder="Ex.: Cor"
                maxLength={100}
                value={row.key}
                onChange={(e) => updateOption(index, "key", e.target.value)}
              />
              <input
                className={INPUT}
                aria-label={`Valor da opção ${index + 1}`}
                placeholder="Ex.: Preta"
                maxLength={100}
                value={row.value}
                onChange={(e) => updateOption(index, "value", e.target.value)}
              />
              <button
                type="button"
                className={BUTTON + " px-2.5 text-[var(--ink-secondary)] hover:bg-red-50 hover:text-red-700"}
                aria-label={`Remover opção ${index + 1}`}
                onClick={() => removeOption(index)}
              >
                <Trash2 size={15} aria-hidden="true" />
              </button>
            </div>
          ))}
        </div>

        <label className="inline-flex min-h-6 items-center gap-2.5 text-sm font-medium text-[var(--ink-primary)]">
          <input
            type="checkbox"
            className="size-4 rounded accent-[var(--accent)]"
            checked={active}
            onChange={(e) => setActive(e.target.checked)}
          />
          Variação ativa
        </label>
      </fieldset>

      {error && (
        <div role="alert" className="mt-4 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
          <p>{error}</p>
          {missing.length > 0 && (
            <ul className="mt-1.5 list-disc pl-5 text-xs">
              {missing.map((code) => (
                <li key={code}>{REQUIREMENT_LABELS[code] ?? code}</li>
              ))}
            </ul>
          )}
        </div>
      )}

      <div className="mt-4 flex flex-wrap justify-end gap-2">
        <button type="button" className={SECONDARY} disabled={saving} onClick={() => onCancel(stale)}>
          Cancelar
        </button>
        <button className={PRIMARY} disabled={saving}>
          {saving ? "Salvando…" : "Salvar variação"}
        </button>
      </div>
    </form>
  );
}
