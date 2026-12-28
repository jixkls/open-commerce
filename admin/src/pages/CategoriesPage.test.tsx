import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { CategoriesPage } from "./CategoriesPage";

const root = { id: "1", name: "Roupas", slug: "roupas", displayOrder: 0, active: true };
const child = { ...root, id: "2", parentId: "1", name: "Calças", slug: "calcas" };

function stubApi(save: (request: Request) => Promise<Response>) {
  const fetch = vi.fn((request: Request) => {
    if (request.method !== "GET") return save(request);
    if (request.url.endsWith("/history")) {
      return Promise.resolve(Response.json([{
        revision: 1, kind: "CREATED", changedAt: "2026-12-21T10:00:00Z", changedBy: "ana@example.com", changes: [],
      }]));
    }
    return Promise.resolve(Response.json([child, root]));
  });
  vi.stubGlobal("fetch", fetch);
}

describe("CategoriesPage", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("suggests an editable slug and keeps the form open on a duplicate", async () => {
    const save = vi.fn(async () => Response.json(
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
  });

  it("orders the tree, excludes descendants from the parent options and preserves the slug on rename", async () => {
    const save = vi.fn<(request: Request) => Promise<Response>>().mockResolvedValue(Response.json(root));
    stubApi(save);
    render(<CategoriesPage />);

    const buttons = await screen.findAllByRole("button", { name: /Editar/ });
    expect(buttons[0]).toHaveAccessibleName("Editar Roupas");
    fireEvent.click(buttons[0]);
    expect(screen.getAllByRole("option")).toHaveLength(1);
    expect(await screen.findByText("ana@example.com")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Nome"), { target: { value: "Vestuário" } });
    fireEvent.click(screen.getByLabelText("Categoria ativa"));
    fireEvent.click(screen.getByRole("button", { name: "Salvar categoria" }));
    await waitFor(() => expect(save).toHaveBeenCalledOnce());
    const request = save.mock.calls[0][0];
    expect(request.method).toBe("PUT");
    expect(request.url).toMatch(/\/api\/admin\/categories\/1$/);
    expect(await request.json()).toMatchObject({ name: "Vestuário", slug: "roupas", active: false });
    expect(await screen.findByRole("button", { name: "Nova categoria" })).toBeInTheDocument();
  });
});
