"use client";

/* eslint-disable @next/next/no-img-element -- Product images come from runtime-configured local /media or S3/R2 CDN URLs. */
import { useState } from "react";
import type { StoreProductImage } from "../lib/catalogTypes";

export interface ProductGalleryProps {
  images: StoreProductImage[];
  productName: string;
}

export function ProductGallery({ images, productName }: ProductGalleryProps) {
  const [selectedIndex, setSelectedIndex] = useState(0);

  if (images.length === 0) {
    return (
      <div className="flex aspect-square w-full items-center justify-center rounded-lg border border-zinc-200 bg-zinc-100 text-sm text-zinc-500">
        Sem imagem
      </div>
    );
  }

  const safeIndex = selectedIndex < images.length ? selectedIndex : 0;
  const activeImage = images[safeIndex];
  const activeAlt = activeImage.altText ?? productName;

  return (
    <div className="flex flex-col gap-4">
      <div className="aspect-square w-full overflow-hidden rounded-lg border border-zinc-200 bg-zinc-100">
        <img
          src={activeImage.urls.zoom}
          alt={activeAlt}
          className="h-full w-full object-cover"
        />
      </div>

      {images.length > 1 && (
        <div className="flex flex-wrap gap-3">
          {images.map((image, index) => {
            const isSelected = index === safeIndex;
            const thumbAlt = image.altText ?? `${productName} — miniatura ${index + 1}`;
            return (
              <button
                key={image.id}
                type="button"
                aria-pressed={isSelected}
                aria-label={`Ver imagem ${index + 1} de ${images.length}`}
                onClick={() => setSelectedIndex(index)}
                className={`h-20 w-20 overflow-hidden rounded-md border-2 ${
                  isSelected ? "border-zinc-900" : "border-zinc-200 hover:border-zinc-400"
                }`}
              >
                <img
                  src={image.urls.thumb}
                  alt={thumbAlt}
                  className="h-full w-full object-cover"
                />
              </button>
            );
          })}
        </div>
      )}
    </div>
  );
}
