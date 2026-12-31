import { ArrowDown, ArrowUp, ImagePlus, Trash2 } from "lucide-react";
import { useRef, useState } from "react";
import type { FormEvent } from "react";
import { getApi } from "../../lib/api";
import {
  BUTTON,
  DANGER,
  extractProblem,
  INPUT,
  PANEL,
  PRIMARY,
  PRODUCT_ERRORS,
  REQUIREMENT_LABELS,
  SECONDARY,
} from "./productConstants";
import type { ProductImage } from "./productConstants";

interface ProductImagesSectionProps {
  productId: string;
  images: readonly ProductImage[];
  onChanged: () => void;
}

export function ProductImagesSection({ productId, images, onChanged }: ProductImagesSectionProps) {
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [selectedFile, setSelectedFile] = useState<File>();
  const [altText, setAltText] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [missing, setMissing] = useState<string[]>([]);
  const [altDrafts, setAltDrafts] = useState<Record<string, string>>({});

  async function upload(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selectedFile) {
      setError("Selecione uma imagem para enviar.");
      return;
    }
    setBusy(true);
    setError("");
    setMissing([]);
    try {
      const formData = new FormData();
      formData.append("file", selectedFile);
      const { data, response, error: apiError } = await getApi().POST("/api/admin/products/{productId}/images", {
        params: {
          path: { productId },
          query: altText.trim() ? { altText: altText.trim() } : undefined,
        },
        body: { file: selectedFile as unknown as string },
        bodySerializer: () => formData,
      });
      if (data) {
        setSelectedFile(undefined);
        setAltText("");
        if (fileInputRef.current) fileInputRef.current.value = "";
        onChanged();
        return;
      }
      if (response.status === 413) {
        setError("A imagem excede o tamanho máximo permitido (5 MB).");
        return;
      }
      const problem = extractProblem(apiError);
      setMissing(problem.missingRequirements);
      setError(PRODUCT_ERRORS[problem.code] ?? "Não foi possível enviar a imagem.");
    } catch {
      setError("Não foi possível enviar a imagem. Verifique a conexão e tente novamente.");
    } finally {
      setBusy(false);
    }
  }

  async function move(index: number, direction: -1 | 1) {
    const target = index + direction;
    if (target < 0 || target >= images.length) return;
    const reordered = [...images];
    const [item] = reordered.splice(index, 1);
    reordered.splice(target, 0, item);

    setBusy(true);
    setError("");
    setMissing([]);
    try {
      const { data, error: apiError } = await getApi().PUT("/api/admin/products/{productId}/images/order", {
        params: { path: { productId } },
        body: { imageIds: reordered.map((image) => image.id) },
      });
      if (data) {
        onChanged();
        return;
      }
      const problem = extractProblem(apiError);
      if (problem.code === "image-conflict" || problem.code === "image-not-found" || problem.code === "invalid-image-order") {
        onChanged();
      }
      setError(PRODUCT_ERRORS[problem.code] ?? "Não foi possível reordenar as imagens.");
    } catch {
      setError("Não foi possível reordenar as imagens. Verifique a conexão.");
    } finally {
      setBusy(false);
    }
  }

  async function saveAltText(image: ProductImage) {
    const draft = altDrafts[image.id] ?? image.altText ?? "";
    setBusy(true);
    setError("");
    setMissing([]);
    try {
      const { data, error: apiError } = await getApi().PATCH("/api/admin/products/{productId}/images/{imageId}", {
        params: { path: { productId, imageId: image.id } },
        body: { altText: draft.trim() || undefined, version: image.version },
      });
      if (data) {
        setAltDrafts((current) => {
          const next = { ...current };
          delete next[image.id];
          return next;
        });
        onChanged();
        return;
      }
      const problem = extractProblem(apiError);
      if (problem.code === "image-conflict" || problem.code === "image-not-found" || problem.code === "invalid-image-order") {
        onChanged();
      }
      setError(PRODUCT_ERRORS[problem.code] ?? "Não foi possível atualizar o texto alternativo.");
    } catch {
      setError("Não foi possível atualizar o texto alternativo. Verifique a conexão.");
    } finally {
      setBusy(false);
    }
  }

  async function remove(image: ProductImage) {
    setBusy(true);
    setError("");
    setMissing([]);
    try {
      const { response, error: apiError } = await getApi().DELETE("/api/admin/products/{productId}/images/{imageId}", {
        params: { path: { productId, imageId: image.id } },
      });
      if (response.ok) {
        onChanged();
        return;
      }
      const problem = extractProblem(apiError);
      if (problem.code === "image-conflict" || problem.code === "image-not-found" || problem.code === "invalid-image-order") {
        onChanged();
      }
      setMissing(problem.missingRequirements);
      setError(PRODUCT_ERRORS[problem.code] ?? "Não foi possível remover a imagem.");
    } catch {
      setError("Não foi possível remover a imagem. Verifique a conexão.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <section aria-labelledby="product-images-heading" className={PANEL + " space-y-4"}>
      <div>
        <h3 id="product-images-heading" className="text-base font-semibold text-[var(--ink-primary)]">
          Imagens
        </h3>
        <p className="mt-1 text-xs leading-relaxed text-[var(--ink-secondary)]">
          A primeira imagem aparece como capa na vitrine. As fotos são validadas e re-encodadas automaticamente sem metadados EXIF.
        </p>
      </div>

      <form onSubmit={upload} className="grid gap-3 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] p-4 sm:grid-cols-[1fr_1fr_auto] sm:items-end">
        <div>
          <label htmlFor="product-image-file" className="block text-sm font-medium text-[var(--ink-primary)]">
            Arquivo (JPEG, PNG ou WebP)
          </label>
          <input
            ref={fileInputRef}
            id="product-image-file"
            type="file"
            accept="image/jpeg,image/png,image/webp"
            disabled={busy}
            className="mt-1.5 block w-full text-sm text-[var(--ink-secondary)] file:mr-3 file:rounded-md file:border file:border-[var(--border-strong)] file:bg-[var(--surface-card)] file:px-3 file:py-1.5 file:text-xs file:font-medium file:text-[var(--ink-primary)]"
            onChange={(e) => setSelectedFile(e.target.files?.[0])}
          />
        </div>
        <div>
          <label htmlFor="product-image-alt" className="block text-sm font-medium text-[var(--ink-primary)]">
            Texto alternativo (opcional)
          </label>
          <input
            id="product-image-alt"
            className={INPUT + " mt-1.5"}
            maxLength={255}
            disabled={busy}
            placeholder="Descrição curta para acessibilidade e SEO"
            value={altText}
            onChange={(e) => setAltText(e.target.value)}
          />
        </div>
        <button className={PRIMARY} disabled={busy || !selectedFile}>
          <ImagePlus size={16} aria-hidden="true" />
          Enviar imagem
        </button>
      </form>

      {error && (
        <div role="alert" className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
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

      {images.length === 0 ? (
        <p role="status" className="rounded-lg border border-dashed border-[var(--border-strong)] px-4 py-6 text-center text-sm text-[var(--ink-secondary)]">
          Nenhuma imagem enviada ainda.
        </p>
      ) : (
        <ol className="space-y-3">
          {images.map((image, index) => {
            const altValue = altDrafts[image.id] ?? image.altText ?? "";
            const altChanged = altValue.trim() !== (image.altText ?? "").trim();
            return (
              <li
                key={image.id}
                className="flex flex-col gap-3 rounded-lg border border-[var(--border-hairline)] p-3 sm:flex-row sm:items-center"
              >
                <div className="relative h-20 w-20 shrink-0 overflow-hidden rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)]">
                  <img
                    src={image.urls.card}
                    alt={image.altText ?? `Imagem ${index + 1} do produto`}
                    className="h-full w-full object-cover"
                  />
                  {index === 0 && (
                    <span className="absolute bottom-1 left-1 rounded bg-[var(--ink-primary)]/85 px-1.5 py-0.5 text-[10px] font-medium text-white">
                      Capa
                    </span>
                  )}
                </div>

                <div className="min-w-0 flex-1 space-y-2">
                  <div className="flex items-center gap-2 text-xs text-[var(--ink-tertiary)]">
                    <span className="tabular-nums font-medium text-[var(--ink-primary)]">Posição {index + 1}</span>
                    {index === 0 && <span>· Imagem principal</span>}
                  </div>
                  <div className="flex flex-col gap-2 sm:flex-row">
                    <input
                      aria-label={`Texto alternativo da imagem ${index + 1}`}
                      className={INPUT}
                      maxLength={255}
                      disabled={busy}
                      placeholder="Texto alternativo"
                      value={altValue}
                      onChange={(e) => setAltDrafts((current) => ({ ...current, [image.id]: e.target.value }))}
                    />
                    {altChanged && (
                      <button
                        type="button"
                        className={SECONDARY + " shrink-0"}
                        disabled={busy}
                        onClick={() => saveAltText(image)}
                      >
                        Salvar alt
                      </button>
                    )}
                  </div>
                </div>

                <div className="flex shrink-0 items-center gap-1.5">
                  <button
                    type="button"
                    className={BUTTON + " px-2.5 text-[var(--ink-secondary)] hover:bg-[var(--surface-subtle)]"}
                    aria-label={`Mover imagem ${index + 1} para antes`}
                    disabled={busy || index === 0}
                    onClick={() => move(index, -1)}
                  >
                    <ArrowUp size={15} aria-hidden="true" />
                  </button>
                  <button
                    type="button"
                    className={BUTTON + " px-2.5 text-[var(--ink-secondary)] hover:bg-[var(--surface-subtle)]"}
                    aria-label={`Mover imagem ${index + 1} para depois`}
                    disabled={busy || index === images.length - 1}
                    onClick={() => move(index, 1)}
                  >
                    <ArrowDown size={15} aria-hidden="true" />
                  </button>
                  <button
                    type="button"
                    className={DANGER + " px-2.5"}
                    aria-label={`Remover imagem ${index + 1}`}
                    disabled={busy}
                    onClick={() => remove(image)}
                  >
                    <Trash2 size={15} aria-hidden="true" />
                  </button>
                </div>
              </li>
            );
          })}
        </ol>
      )}
    </section>
  );
}
