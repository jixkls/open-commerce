import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { CategoriesPage } from "./CategoriesPage";

const root = { id: "1", name: "Roupas", slug: "roupas", displayOrder: 0, active: true, version: 0 };
const child = { ...root, id: "2", parentId: "1", name: "Calças", slug: "calcas", version: 0 };

function stubApi(
  save: (request: Request) => Promise<Response>,
  items = [child, root],
  history = [{
    revision: 1,
    kind: "CREATED",
    changedAt: "2026-12-21T10:00:00Z",
    changedBy: "ana@example.com",
    changes: [
      { field: "parentId", before: null, after: "1" },
      { field: "active", before: "false", after: "true" },
    ],
  }],
) {
  const fetch = vi.fn((request: Request) => {
    if (request.method !== "GET") return save(request);
    if (request.url.endsWith("/history")) {
      return Promise.resolve(Response.json(history));
    }
    return Promise.resolve(Response.json(items));
  });
  vi.stubGlobal("fetch", fetch);
  return fetch;
}

describe("CategoriesPage", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("suggests an editable slug, omits version on create and keeps the form open on a duplicate", async () => {
    const save = vi.fn<(request: Request) => Promise<Response>>(async () => Response.json(
      { type: "https://open-commerce.dev/problems/category-slug-duplicate" }, { status: 422 },
    ));
    stubApi(save);
    render(<CategoriesPage />);

    fireEvent.click(await screen.findByRole("button", { name: "Nova categoria" }));
    fireEvent.change(screen.getByLabelText("Nome"), { target: { value: "Calças & Bermudas" } });
    const slug = screen.getByLabelText(/Slug/);
    expect(slug).toHaveValue("calcas-bermudas");
    fireEvent.change(slug, { target: { value: "calcas" } });
    fireEvent.change(screen.getByLabelText("Nome"), { target: { value: "Calças novas" } });
    expect(slug).toHaveValue("calcas");
    fireEvent.click(screen.getByRole("button", { name: "Salvar categoria" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Esse slug já está em uso");
    expect(screen.getByLabelText("Nome")).toHaveValue("Calças novas");
    expect(save).toHaveBeenCalledTimes(1);
    const body = await save.mock.calls[0][0].json();
    expect(body).not.toHaveProperty("version");
  });

  it("orders the tree, excludes descendants, formats history and sends version on update", async () => {
    const save = vi.fn<(request: Request) => Promise<Response>>().mockResolvedValue(Response.json(root));
    stubApi(save);
    render(<CategoriesPage />);

    const buttons = await screen.findAllByRole("button", { name: /Editar/ });
    expect(buttons[0]).toHaveAccessibleName("Editar Roupas");
    fireEvent.click(buttons[0]);
    expect(screen.getAllByRole("option")).toHaveLength(1);
    expect(await screen.findByText("ana@example.com")).toBeInTheDocument();
    const historyTable = screen.getByRole("table");
    expect(within(historyTable).getByText("Roupas")).toBeInTheDocument();
    expect(within(historyTable).queryByText("1")).not.toBeInTheDocument();
    expect(within(historyTable).getByText("Não")).toBeInTheDocument();
    expect(within(historyTable).getByText("Sim")).toBeInTheDocument();
    expect(within(historyTable).queryByText("false")).not.toBeInTheDocument();
    expect(within(historyTable).queryByText("true")).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Nome"), { target: { value: "Vestuário" } });
    fireEvent.click(screen.getByLabelText("Categoria ativa"));
    fireEvent.click(screen.getByRole("button", { name: "Salvar categoria" }));
    await waitFor(() => expect(save).toHaveBeenCalledOnce());
    const request = save.mock.calls[0][0];
    expect(request.method).toBe("PUT");
    expect(request.url).toMatch(/\/api\/admin\/categories\/1$/);
    expect(await request.json()).toMatchObject({ name: "Vestuário", slug: "roupas", active: false, version: 0 });
    expect(await screen.findByRole("button", { name: "Nova categoria" })).toBeInTheDocument();
  });

  it("shows a conflict message and reloads on cancel so the next edit uses the latest version", async () => {
    let listCalls = 0;
    const save = vi.fn<(request: Request) => Promise<Response>>()
      .mockResolvedValueOnce(Response.json(
        { type: "https://open-commerce.dev/problems/category-conflict" }, { status: 422 },
      ))
      .mockResolvedValueOnce(Response.json({ ...root, version: 2 }));
    vi.stubGlobal("fetch", vi.fn((request: Request) => {
      if (request.method !== "GET") return save(request);
      if (request.url.endsWith("/history")) return Promise.resolve(Response.json([]));
      listCalls += 1;
      const version = listCalls === 1 ? 0 : 1;
      return Promise.resolve(Response.json([{ ...root, version }]));
    }));
    render(<CategoriesPage />);

    // Cancelling without a conflict does not trigger an extra reload.
    fireEvent.click(await screen.findByRole("button", { name: "Editar Roupas" }));
    fireEvent.click(screen.getByRole("button", { name: "Cancelar" }));
    expect(await screen.findByRole("button", { name: "Editar Roupas" })).toBeInTheDocument();
    expect(listCalls).toBe(1);

    fireEvent.click(screen.getByRole("button", { name: "Editar Roupas" }));
    fireEvent.click(screen.getByRole("button", { name: "Salvar categoria" }));

    expect(await screen.findByRole("alert"))
      .toHaveTextContent("Outra pessoa alterou a categoria. Atualize a página antes de editar.");

    fireEvent.click(screen.getByRole("button", { name: "Cancelar" }));
    fireEvent.click(await screen.findByRole("button", { name: "Editar Roupas" }));
    expect(listCalls).toBe(2);

    fireEvent.click(screen.getByRole("button", { name: "Salvar categoria" }));
    await waitFor(() => expect(save).toHaveBeenCalledTimes(2));
    expect(await save.mock.calls[1][0].json()).toMatchObject({ version: 1 });
  });

  it("filters by name or slug and shows empty states", async () => {
    stubApi(vi.fn(), [child, root]);
    const { unmount } = render(<CategoriesPage />);

    const search = await screen.findByLabelText("Buscar categorias");
    fireEvent.change(search, { target: { value: "calcas" } });
    expect(screen.getByText("Roupas › Calças")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Editar Roupas" })).not.toBeInTheDocument();

    fireEvent.change(search, { target: { value: "inexistente" } });
    expect(screen.getByRole("status")).toHaveTextContent("Nenhuma categoria encontrada.");
    unmount();

    stubApi(vi.fn(), []);
    render(<CategoriesPage />);
    expect(await screen.findByText("Nenhuma categoria cadastrada.")).toBeInTheDocument();
  });

  it("shows an error on load failure and retries", async () => {
    let calls = 0;
    vi.stubGlobal("fetch", vi.fn(() => {
      calls += 1;
      if (calls === 1) return Promise.resolve(new Response(null, { status: 500 }));
      return Promise.resolve(Response.json([root]));
    }));
    render(<CategoriesPage />);

    expect(await screen.findByRole("alert")).toHaveTextContent("Não foi possível carregar as categorias.");
    fireEvent.click(screen.getByRole("button", { name: "Tentar novamente" }));

    expect(await screen.findByRole("button", { name: "Editar Roupas" })).toBeInTheDocument();
    expect(calls).toBe(2);
  });

  it("restores an automatic slug and updates the Google preview live", async () => {
    stubApi(vi.fn());
    render(<CategoriesPage />);

    fireEvent.click(await screen.findByRole("button", { name: "Nova categoria" }));
    expect(screen.getByText("Automático")).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("Nome"), { target: { value: "Tênis de Corrida" } });
    const slug = screen.getByLabelText(/Slug/);
    expect(slug).toHaveValue("tenis-de-corrida");

    const preview = screen.getByLabelText("Prévia no Google");
    expect(within(preview).getByText("Tênis de Corrida")).toBeInTheDocument();
    expect(within(preview).getByText("sualoja.com.br › categoria › tenis-de-corrida")).toBeInTheDocument();

    fireEvent.change(slug, { target: { value: "corrida" } });
    fireEvent.change(screen.getByLabelText("Título SEO"), { target: { value: "Tênis para correr leve" } });
    fireEvent.change(screen.getByLabelText("Descrição SEO"), { target: { value: "Modelos com amortecimento." } });
    expect(within(preview).getByText("Tênis para correr leve")).toBeInTheDocument();
    expect(within(preview).getByText("Modelos com amortecimento.")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Usar do nome" }));
    expect(slug).toHaveValue("tenis-de-corrida");
    expect(screen.getByText("Automático")).toBeInTheDocument();
  });

  it("filters categories by active status", async () => {
    const inactive = { ...root, id: "3", name: "Outlet", slug: "outlet", active: false };
    stubApi(vi.fn(), [child, root, inactive]);
    render(<CategoriesPage />);

    expect(await screen.findByText("2 de 3 ativas")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Inativas" }));
    expect(screen.getByRole("button", { name: "Editar Outlet" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Editar Roupas" })).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Ativas" }));
    expect(screen.getByRole("button", { name: "Editar Roupas" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Editar Outlet" })).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Todas" }));
    expect(screen.getByRole("button", { name: "Editar Outlet" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Editar Roupas" })).toBeInTheDocument();
  });

  it("shows guidance and keeps the form open without marking it stale when deactivation is blocked by active products", async () => {
    let listCalls = 0;
    const save = vi.fn<(request: Request) => Promise<Response>>(async () => Response.json(
      { type: "https://open-commerce.dev/problems/category-has-active-products" }, { status: 422 },
    ));
    vi.stubGlobal("fetch", vi.fn((request: Request) => {
      if (request.method !== "GET") return save(request);
      if (request.url.endsWith("/history")) return Promise.resolve(Response.json([]));
      listCalls += 1;
      return Promise.resolve(Response.json([root]));
    }));
    render(<CategoriesPage />);

    fireEvent.click(await screen.findByRole("button", { name: "Editar Roupas" }));
    fireEvent.click(screen.getByLabelText("Categoria ativa"));
    fireEvent.click(screen.getByRole("button", { name: "Salvar categoria" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Não é possível inativar esta categoria porque há produtos ativos vinculados a ela ou às suas subcategorias. Mova ou arquive esses produtos antes de inativá-la.",
    );
    expect(screen.getByLabelText("Nome")).toHaveValue("Roupas");
    expect(save).toHaveBeenCalledTimes(1);

    fireEvent.click(screen.getByRole("button", { name: "Cancelar" }));
    expect(await screen.findByRole("button", { name: "Editar Roupas" })).toBeInTheDocument();
    expect(listCalls).toBe(1);
  });
});
