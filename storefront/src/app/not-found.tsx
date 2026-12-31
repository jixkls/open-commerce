import Link from "next/link";

export default function NotFound() {
  return (
    <main className="mx-auto flex min-h-[60vh] max-w-2xl flex-col items-center justify-center px-4 py-16 text-center">
      <p className="text-sm font-semibold uppercase tracking-wide text-zinc-500">
        Erro 404
      </p>
      <h1 className="mt-2 text-3xl font-bold tracking-tight text-zinc-900">
        Página não encontrada
      </h1>
      <p className="mt-3 text-base text-zinc-600">
        O conteúdo que você procurou não existe ou não está mais disponível na loja.
      </p>
      <div className="mt-8 flex flex-wrap justify-center gap-3">
        <Link
          href="/"
          className="rounded-md bg-zinc-900 px-5 py-2.5 text-sm font-medium text-white hover:bg-zinc-800"
        >
          Voltar para a página inicial
        </Link>
        <Link
          href="/busca"
          className="rounded-md border border-zinc-300 bg-white px-5 py-2.5 text-sm font-medium text-zinc-900 hover:bg-zinc-50"
        >
          Ver catálogo
        </Link>
      </div>
    </main>
  );
}
