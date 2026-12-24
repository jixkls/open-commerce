import { createApiClient } from "@open-commerce/api-client";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { getApi } from "../lib/api";
import { RedirectsPage } from "./RedirectsPage";

vi.mock("../lib/api");

const SAMPLE_ITEMS = [
  {
    id: "11111111-1111-7111-8111-111111111111",
    sourcePath: "/camiseta-antiga",
    targetPath: "/produtos/camiseta",
    hitCount: 1240,
    active: true,
    createdAt: "2026-12-20T10:00:00Z",
    updatedAt: "2026-12-20T10:00:00Z",
  },
  {
    id: "22222222-2222-7222-8222-222222222222",
    sourcePath: "/calca-velha",
    targetPath: "/produtos/calca",
    hitCount: 7,
    active: false,
    createdAt: "2026-12-19T10:00:00Z",
    updatedAt: "2026-12-19T10:00:00Z",
  },
];

type Responder = (request: Request) => Response | Promise<Response>;

function stubApi(handlers: Record<string, Responder>) {
  const fetchStub = vi.fn(async (input: RequestInfo | URL) => {
    const request = input as Request;
    const key = `${request.method} ${new URL(request.url).pathname}`;
    const handler = handlers[key];
    return handler ? handler(request) : new Response(null, { status: 404 });
  });
  vi.mocked(getApi).mockImplementation(() => createApiClient("http://test", { fetch: fetchStub }));
  return fetchStub;
}

describe("RedirectsPage", () => {
  beforeEach(() => {
    vi.resetAllMocks();
  });

  it("renders list with formatted hit counts and status filters", async () => {
    stubApi({
      "GET /api/admin/redirects": () => Response.json(SAMPLE_ITEMS),
    });

    render(<RedirectsPage />);

    expect(await screen.findByText("/camiseta-antiga")).toBeInTheDocument();
    expect(screen.getByText("/produtos/camiseta")).toBeInTheDocument();
    expect(screen.getByText("1.240")).toBeInTheDocument();
    expect(screen.getByText("1 ativo de 2")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Inativos" }));
    expect(screen.queryByText("/camiseta-antiga")).not.toBeInTheDocument();
    expect(screen.getByText("/calca-velha")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Ativos" }));
    expect(screen.getByText("/camiseta-antiga")).toBeInTheDocument();
    expect(screen.queryByText("/calca-velha")).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Todos" }));
    fireEvent.change(screen.getByLabelText("Buscar redirecionamentos"), { target: { value: "calca" } });
    expect(screen.getByText("/calca-velha")).toBeInTheDocument();
    expect(screen.queryByText("/camiseta-antiga")).not.toBeInTheDocument();
  });

  it("creates a new redirect from the modal", async () => {
    stubApi({
      "GET /api/admin/redirects": () => Response.json([]),
      "POST /api/admin/redirects": async (request) => {
        const body = await request.json();
        return Response.json(
          {
            id: "33333333-3333-7333-8333-333333333333",
            sourcePath: body.sourcePath,
            targetPath: body.targetPath,
            hitCount: 0,
            active: body.active,
          },
          { status: 201 },
        );
      },
    });

    render(<RedirectsPage />);

    expect(await screen.findByText("Nenhum redirecionamento cadastrado")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Criar primeiro redirecionamento" }));

    const dialog = screen.getByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText(/Caminho antigo/i), { target: { value: "/old" } });
    fireEvent.change(within(dialog).getByLabelText(/Caminho de destino/i), { target: { value: "/new" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Criar redirecionamento" }));

    expect(await screen.findByText("/old")).toBeInTheDocument();
    expect(screen.getByText("/new")).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
  });

  it("edits an existing redirect", async () => {
    stubApi({
      "GET /api/admin/redirects": () => Response.json([SAMPLE_ITEMS[0]]),
      [`PUT /api/admin/redirects/${SAMPLE_ITEMS[0].id}`]: async (request) => {
        const body = await request.json();
        return Response.json({ ...SAMPLE_ITEMS[0], ...body });
      },
    });

    render(<RedirectsPage />);

    fireEvent.click(await screen.findByRole("button", { name: "Editar /camiseta-antiga" }));
    const dialog = screen.getByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText(/Caminho de destino/i), {
      target: { value: "/produtos/camiseta-v2" },
    });
    fireEvent.click(within(dialog).getByRole("button", { name: "Salvar alterações" }));

    expect(await screen.findByText("/produtos/camiseta-v2")).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
  });

  it("shows Portuguese error message when creating a loop, chain, duplicate or invalid path", async () => {
    const cases = [
      { code: "invalid-redirect-path", expected: /Caminho inválido/i },
      { code: "redirect-source-duplicate", expected: /Já existe um redirecionamento/i },
      { code: "redirect-loop", expected: /loop de redirecionamento/i },
      { code: "redirect-chain", expected: /cadeia de redirecionamentos/i },
    ];

    for (const testCase of cases) {
      stubApi({
        "GET /api/admin/redirects": () => Response.json([]),
        "POST /api/admin/redirects": () =>
          Response.json(
            { type: `https://open-commerce.dev/problems/${testCase.code}`, status: 422 },
            { status: 422, headers: { "Content-Type": "application/problem+json" } },
          ),
      });

      const { unmount } = render(<RedirectsPage />);
      fireEvent.click(await screen.findByRole("button", { name: "Novo redirecionamento" }));
      const dialog = screen.getByRole("dialog");
      fireEvent.change(within(dialog).getByLabelText(/Caminho antigo/i), { target: { value: "/a" } });
      fireEvent.change(within(dialog).getByLabelText(/Caminho de destino/i), { target: { value: "/b" } });
      fireEvent.click(within(dialog).getByRole("button", { name: "Criar redirecionamento" }));

      expect(await within(dialog).findByRole("alert")).toHaveTextContent(testCase.expected);
      unmount();
    }
  });

  it("toggles status and surfaces error alert when reactivation fails", async () => {
    let shouldFail = false;
    stubApi({
      "GET /api/admin/redirects": () => Response.json([SAMPLE_ITEMS[0], SAMPLE_ITEMS[1]]),
      [`PATCH /api/admin/redirects/${SAMPLE_ITEMS[0].id}/status`]: () =>
        Response.json({ ...SAMPLE_ITEMS[0], active: false }),
      [`PATCH /api/admin/redirects/${SAMPLE_ITEMS[1].id}/status`]: () =>
        shouldFail
          ? Response.json(
              { type: "https://open-commerce.dev/problems/redirect-chain", status: 422 },
              { status: 422, headers: { "Content-Type": "application/problem+json" } },
            )
          : Response.json({ ...SAMPLE_ITEMS[1], active: true }),
    });

    render(<RedirectsPage />);

    fireEvent.click(await screen.findByRole("button", { name: "Desativar /camiseta-antiga" }));
    expect(await screen.findByRole("button", { name: "Ativar /camiseta-antiga" })).toBeInTheDocument();

    shouldFail = true;
    fireEvent.click(screen.getByRole("button", { name: "Ativar /calca-velha" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(/cadeia de redirecionamentos/i);
  });

  it("shows error state and retries when loading fails", async () => {
    let calls = 0;
    stubApi({
      "GET /api/admin/redirects": () =>
        ++calls === 1 ? new Response(null, { status: 500 }) : Response.json([SAMPLE_ITEMS[0]]),
    });

    render(<RedirectsPage />);

    expect(await screen.findByText("Não foi possível carregar os redirecionamentos.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Tentar novamente" }));
    expect(await screen.findByText("/camiseta-antiga")).toBeInTheDocument();
  });
});
