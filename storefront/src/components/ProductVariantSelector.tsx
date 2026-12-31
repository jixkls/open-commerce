"use client";

import { useState } from "react";
import type { StoreProductVariant } from "../lib/catalogTypes";
import { formatBrl } from "../lib/format";

export interface ProductVariantSelectorProps {
  variants: StoreProductVariant[];
}

function collectOptionKeys(variants: StoreProductVariant[]): string[] {
  const keys = new Set<string>();
  for (const variant of variants) {
    for (const key of Object.keys(variant.optionValues)) {
      keys.add(key);
    }
  }
  return Array.from(keys);
}

function collectOptionValues(
  variants: StoreProductVariant[],
  optionKey: string,
): string[] {
  const values = new Set<string>();
  for (const variant of variants) {
    const value = variant.optionValues[optionKey];
    if (value !== undefined) {
      values.add(value);
    }
  }
  return Array.from(values);
}

function findMatchingVariant(
  variants: StoreProductVariant[],
  selection: Record<string, string>,
  changedKey: string,
  changedValue: string,
): StoreProductVariant | undefined {
  const nextSelection = { ...selection, [changedKey]: changedValue };
  const exactMatch = variants.find((variant) =>
    Object.entries(nextSelection).every(
      ([key, value]) => variant.optionValues[key] === value,
    ),
  );
  if (exactMatch) {
    return exactMatch;
  }
  return variants.find((variant) => variant.optionValues[changedKey] === changedValue);
}

export function ProductVariantSelector({ variants }: ProductVariantSelectorProps) {
  const [selectedId, setSelectedId] = useState<string | undefined>(variants[0]?.id);

  if (variants.length === 0) {
    return (
      <p className="text-sm text-zinc-600">
        Nenhuma variação disponível no momento.
      </p>
    );
  }

  const selectedVariant =
    variants.find((variant) => variant.id === selectedId) ?? variants[0];
  const optionKeys = collectOptionKeys(variants);
  const showCompareAt =
    selectedVariant.compareAtPrice !== null &&
    selectedVariant.compareAtPrice !== undefined &&
    selectedVariant.compareAtPrice > selectedVariant.price;

  return (
    <div className="flex flex-col gap-6">
      <div>
        {showCompareAt && (
          <p className="text-sm text-zinc-500 line-through">
            {formatBrl(selectedVariant.compareAtPrice!)}
          </p>
        )}
        <p className="text-3xl font-bold text-zinc-900">
          {formatBrl(selectedVariant.price)}
        </p>
        <div className="mt-2 flex flex-wrap items-center gap-3 text-sm">
          <span className="text-zinc-600">SKU: {selectedVariant.sku}</span>
          {/* Prior to F2-7 (Stock), active variants default to available (inStock: true). */}
          <span
            className={`rounded-full px-2.5 py-0.5 text-xs font-medium ${
              selectedVariant.inStock
                ? "bg-emerald-50 text-emerald-700"
                : "bg-zinc-200 text-zinc-700"
            }`}
          >
            {selectedVariant.inStock ? "Em estoque" : "Indisponível"}
          </span>
        </div>
      </div>

      {optionKeys.length > 0 ? (
        <div className="flex flex-col gap-4">
          {optionKeys.map((optionKey) => {
            const values = collectOptionValues(variants, optionKey);
            return (
              <fieldset key={optionKey} className="flex flex-col gap-2">
                <legend className="text-sm font-medium text-zinc-900">
                  {optionKey}
                </legend>
                <div className="flex flex-wrap gap-2">
                  {values.map((value) => {
                    const isSelected =
                      selectedVariant.optionValues[optionKey] === value;
                    return (
                      <button
                        key={value}
                        type="button"
                        aria-pressed={isSelected}
                        onClick={() => {
                          const match = findMatchingVariant(
                            variants,
                            selectedVariant.optionValues,
                            optionKey,
                            value,
                          );
                          if (match) {
                            setSelectedId(match.id);
                          }
                        }}
                        className={`rounded-md border px-3 py-1.5 text-sm font-medium ${
                          isSelected
                            ? "border-zinc-900 bg-zinc-900 text-white"
                            : "border-zinc-300 bg-white text-zinc-900 hover:border-zinc-500"
                        }`}
                      >
                        {value}
                      </button>
                    );
                  })}
                </div>
              </fieldset>
            );
          })}
        </div>
      ) : (
        variants.length > 1 && (
          <fieldset className="flex flex-col gap-2">
            <legend className="text-sm font-medium text-zinc-900">
              Opção
            </legend>
            <div className="flex flex-wrap gap-2">
              {variants.map((variant) => {
                const isSelected = variant.id === selectedVariant.id;
                return (
                  <button
                    key={variant.id}
                    type="button"
                    aria-pressed={isSelected}
                    onClick={() => setSelectedId(variant.id)}
                    className={`rounded-md border px-3 py-1.5 text-sm font-medium ${
                      isSelected
                        ? "border-zinc-900 bg-zinc-900 text-white"
                        : "border-zinc-300 bg-white text-zinc-900 hover:border-zinc-500"
                    }`}
                  >
                    {variant.sku}
                  </button>
                );
              })}
            </div>
          </fieldset>
        )
      )}
    </div>
  );
}
