/* eslint-disable @next/next/no-img-element -- Product images come from runtime-configured local /media or S3/R2 CDN URLs. */
import Link from "next/link";
import type { StoreProductSummary } from "../lib/catalogTypes";
import { formatBrl, formatPriceRange } from "../lib/format";

export interface ProductCardProps {
  product: StoreProductSummary;
}

export function ProductCard({ product }: ProductCardProps) {
  const imageUrl = product.primaryImage?.urls.card;
  const imageAlt = product.primaryImage?.altText ?? product.name;
  const showCompareAt =
    product.compareAtPrice !== null &&
    product.compareAtPrice !== undefined &&
    product.compareAtPrice > product.minPrice;

  return (
    <article className="group flex flex-col overflow-hidden rounded-lg border border-zinc-200 bg-white transition-shadow hover:shadow-md">
      <Link href={`/produtos/${product.slug}`} className="flex h-full flex-col">
        <div className="relative aspect-square w-full overflow-hidden bg-zinc-100">
          {imageUrl ? (
            <img
              src={imageUrl}
              alt={imageAlt}
              className="h-full w-full object-cover transition-transform duration-300 group-hover:scale-105"
            />
          ) : (
            <div className="flex h-full w-full items-center justify-center text-sm text-zinc-500">
              Sem imagem
            </div>
          )}
          {!product.inStock && (
            <span className="absolute left-3 top-3 rounded bg-zinc-900/90 px-2 py-1 text-xs font-medium text-white">
              Indisponível
            </span>
          )}
        </div>

        <div className="flex flex-1 flex-col p-4">
          <span className="text-xs font-medium uppercase tracking-wide text-zinc-500">
            {product.mainCategory.name}
          </span>
          <h2 className="mt-1 line-clamp-2 text-base font-medium text-zinc-900 group-hover:underline">
            {product.name}
          </h2>
          <div className="mt-auto pt-3">
            {showCompareAt && (
              <p className="text-xs text-zinc-500 line-through">
                {formatBrl(product.compareAtPrice!)}
              </p>
            )}
            <p className="text-lg font-semibold text-zinc-900">
              {formatPriceRange(product.minPrice, product.maxPrice)}
            </p>
          </div>
        </div>
      </Link>
    </article>
  );
}
