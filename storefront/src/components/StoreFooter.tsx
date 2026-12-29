import Link from "next/link";

export interface StoreFooterProps {
  storeName: string;
  year?: number;
}

export function StoreFooter({
  storeName,
  year = new Date().getFullYear(),
}: StoreFooterProps) {
  return (
    <footer className="mt-auto border-t border-zinc-200 bg-zinc-50">
      <div className="mx-auto flex max-w-7xl flex-col gap-3 px-4 py-8 text-sm text-zinc-600 sm:flex-row sm:items-center sm:justify-between sm:px-6 lg:px-8">
        <div>
          <p className="font-semibold text-zinc-900">{storeName}</p>
          <p className="mt-1">
            © {year} {storeName}. Todos os direitos reservados.
          </p>
        </div>
        <nav aria-label="Links do rodapé" className="flex gap-4">
          <Link href="/busca" className="hover:text-zinc-900">
            Catálogo
          </Link>
        </nav>
      </div>
    </footer>
  );
}
