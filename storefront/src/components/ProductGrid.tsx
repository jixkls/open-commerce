import type { StoreProductSummary } from "../lib/catalogTypes";
import { ProductCard } from "./ProductCard";

export interface ProductGridProps {
  products: StoreProductSummary[];
  emptyTitle?: string;
  emptyDescription?: string;
}

export function ProductGrid({
  products,
  emptyTitle = "Nenhum produto encontrado",
  emptyDescription = "Tente ajustar os filtros ou buscar por outro termo.",
}: ProductGridProps) {
  if (products.length === 0) {
    return (
      <div className="rounded-lg border border-dashed border-zinc-300 bg-zinc-50 px-6 py-12 text-center">
        <p className="text-base font-medium text-zinc-900">{emptyTitle}</p>
        <p className="mt-1 text-sm text-zinc-600">{emptyDescription}</p>
      </div>
    );
  }

  return (
    <div className="grid grid-cols-1 gap-6 sm:grid-cols-2 lg:grid-cols-4">
      {products.map((product) => (
        <ProductCard key={product.id} product={product} />
      ))}
    </div>
  );
}
