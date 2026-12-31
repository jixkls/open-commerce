import { createApiClient } from "@open-commerce/api-client";
import { fireEvent, render, screen, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { getApi } from "../lib/api";
import { AuditLogPage } from "./AuditLogPage";

vi.mock("../lib/api");

const ENTRY = {
  id: "0193f000-0000-7000-8000-000000000001",
  occurredAt: "2026-12-20T10:15:30Z",
  action: "ADMIN_LOGIN",
  entityType: "AdminUser",
  entityId: "9b2f3c1e-0000-4000-8000-000000000001",
  authorId: "9b2f3c1e-0000-4000-8000-000000000001",
  authorName: "Ana Dona",
  authorEmail: "ana@loja.com",
  changes: [],
};

function page(items: unknown[], pageNumber = 0, totalItems = items.length, totalPages = 1) {
  return { items, page: pageNumber, size: 20, totalItems, totalPages };
}

function stubAudit(respond: (url: URL) => Response) {
  const fetchStub = vi.fn(async (input: RequestInfo | URL) => respond(new URL((input as Request).url)));
  vi.mocked(getApi).mockImplementation(() => createApiClient("http://test", { fetch: fetchStub }));
  return fetchStub;
}

describe("AuditLogPage", () => {
  beforeEach(() => {
    vi.resetAllMocks();
  });

  it("listsEntriesWithAuthorActionAndRecord", async () => {
    stubAudit(() =>
      Response.json(
        page([
          {
            ...ENTRY,
            id: "0193f000-0000-7000-8000-000000000002",
            action: "UNKNOWN_ACTION",
            entityType: "UnknownEntity",
            changes: [{ field: "price", before: "10.00", after: "12.00" }],
          },
          ENTRY,
        ]),
      ),
    );

    render(<AuditLogPage />);

    const table = await screen.findByRole("table", { name: "Registros de auditoria" });
    const rows = Array.from(table.querySelectorAll(":scope > tbody > tr"));
    expect(rows).toHaveLength(2);
    expect(rows[0]).toHaveTextContent("UNKNOWN_ACTION");
    expect(rows[0]).toHaveTextContent("UnknownEntity");
    expect(within(rows[0] as HTMLElement).getByRole("rowheader", { name: "price" })).toBeInTheDocument();
    expect(rows[0]).toHaveTextContent("10.00");
    expect(rows[0]).toHaveTextContent("12.00");
    expect(rows[1]).toHaveTextContent("Login no painel");
    expect(rows[1]).toHaveTextContent("Usuário do admin");
    expect(rows[1]).toHaveTextContent("Ana Dona");
    expect(rows[1]).toHaveTextContent("ana@loja.com");
    expect(screen.getByText(/Página 1 de 1 · 2 registros/)).toBeInTheDocument();
  });

  it("sendsFiltersAndGoesBackToFirstPage", async () => {
    const fetchStub = stubAudit((url) =>
      Response.json(url.searchParams.get("page") === "1" ? page([ENTRY], 1, 21, 2) : page([ENTRY], 0, 21, 2)),
    );

    render(<AuditLogPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Próxima" }));
    expect(await screen.findByText(/Página 2 de 2/)).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("Autor (nome ou e-mail)"), { target: { value: " ana " } });
    fireEvent.change(screen.getByLabelText("Ação"), { target: { value: "ADMIN_LOGIN" } });
    fireEvent.change(screen.getByLabelText("Tipo de registro"), { target: { value: "AdminUser" } });
    fireEvent.change(screen.getByLabelText("De"), { target: { value: "2026-12-01T00:00" } });
    fireEvent.click(screen.getByRole("button", { name: "Filtrar" }));
    expect(await screen.findByText(/Página 1 de 2/)).toBeInTheDocument();

    const lastUrl = new URL((fetchStub.mock.calls.at(-1)![0] as Request).url);
    expect(lastUrl.pathname).toBe("/api/admin/audit");
    expect(lastUrl.searchParams.get("author")).toBe("ana");
    expect(lastUrl.searchParams.get("action")).toBe("ADMIN_LOGIN");
    expect(lastUrl.searchParams.get("from")).toBe("2026-12-01T03:00:00.000Z");
    expect(lastUrl.searchParams.get("page")).toBe("0");
    expect(lastUrl.searchParams.get("size")).toBe("20");
    expect(lastUrl.searchParams.get("entityType")).toBe("AdminUser");
    expect(lastUrl.searchParams.has("to")).toBe(false);
  });

  it("coversTheWholeLastMinuteOfTheRange", async () => {
    const fetchStub = stubAudit(() => Response.json(page([ENTRY])));

    render(<AuditLogPage />);
    await screen.findByRole("table", { name: "Registros de auditoria" });
    fireEvent.change(screen.getByLabelText("De"), { target: { value: "2026-12-20T10:15" } });
    fireEvent.change(screen.getByLabelText("Até"), { target: { value: "2026-12-20T10:15" } });
    fireEvent.click(screen.getByRole("button", { name: "Filtrar" }));
    await screen.findByRole("table", { name: "Registros de auditoria" });

    const lastUrl = new URL((fetchStub.mock.calls.at(-1)![0] as Request).url);
    expect(lastUrl.searchParams.get("from")).toBe("2026-12-20T13:15:00.000Z");
    expect(lastUrl.searchParams.get("to")).toBe("2026-12-20T13:16:00.000Z");
  });

  it("rejectsAnInvertedRangeWithoutRequesting", async () => {
    const fetchStub = stubAudit(() => Response.json(page([ENTRY])));

    render(<AuditLogPage />);
    await screen.findByRole("table", { name: "Registros de auditoria" });
    fireEvent.change(screen.getByLabelText("De"), { target: { value: "2026-12-21T00:00" } });
    fireEvent.change(screen.getByLabelText("Até"), { target: { value: "2026-12-20T23:59" } });
    fireEvent.click(screen.getByRole("button", { name: "Filtrar" }));

    expect(screen.getByRole("alert")).toHaveTextContent("A data inicial deve ser anterior ou igual à data final.");
    expect(screen.getByLabelText("Até")).toHaveAttribute("aria-invalid", "true");
    expect(fetchStub).toHaveBeenCalledTimes(1);

    fireEvent.click(screen.getByRole("button", { name: "Limpar filtros" }));
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("rejectsADateOutOfRangeWithoutRequesting", async () => {
    const fetchStub = stubAudit(() => Response.json(page([ENTRY])));

    render(<AuditLogPage />);
    await screen.findByRole("table", { name: "Registros de auditoria" });
    const from = screen.getByLabelText("De");
    expect(from).toHaveAttribute("max", "9999-12-31T23:59");
    expect(screen.getByLabelText("Até")).toHaveAttribute("max", "9999-12-31T23:59");
    fireEvent.change(from, { target: { value: "275760-01-01T00:00" } });
    fireEvent.click(screen.getByRole("button", { name: "Filtrar" }));

    expect(screen.getByRole("alert")).toHaveTextContent("Informe uma data válida, até 31/12/9999 23:59.");
    expect(from).toHaveAttribute("aria-invalid", "true");
    expect(screen.getByLabelText("Até")).not.toHaveAttribute("aria-invalid");
    expect(fetchStub).toHaveBeenCalledTimes(1);
  });

  it("offersKnownRecordTypesAndActionsByLabel", async () => {
    stubAudit(() => Response.json(page([ENTRY])));

    render(<AuditLogPage />);
    await screen.findByRole("table", { name: "Registros de auditoria" });

    const actions = within(screen.getByLabelText("Ação")).getAllByRole("option");
    expect(actions.map((option) => [option.textContent, option.getAttribute("value")])).toEqual([
      ["Todos", ""],
      ["Login no painel", "ADMIN_LOGIN"],
      ["Logout do painel", "ADMIN_LOGOUT"],
      ["Usuário criado", "ADMIN_USER_CREATED"],
      ["Usuário atualizado", "ADMIN_USER_UPDATED"],
      ["Usuário desativado", "ADMIN_USER_DEACTIVATED"],
      ["Usuário reativado", "ADMIN_USER_ACTIVATED"],
      ["2FA redefinido", "ADMIN_USER_2FA_RESET"],
      ["Criação de categoria", "CREATE_CATEGORY"],
      ["Alteração de categoria", "UPDATE_CATEGORY"],
      ["Reenvio de e-mail", "RESEND_EMAIL"],
      ["Envio de e-mail de teste", "SEND_TEST_EMAIL"],
      ["Criação de produto", "CREATE_PRODUCT"],
      ["Alteração de produto", "UPDATE_PRODUCT"],
      ["Alteração de status de produto", "UPDATE_PRODUCT_STATUS"],
      ["Criação de variação", "CREATE_PRODUCT_VARIANT"],
      ["Alteração de variação", "UPDATE_PRODUCT_VARIANT"],
      ["Envio de imagem de produto", "ADD_PRODUCT_IMAGE"],
      ["Alteração de imagem de produto", "UPDATE_PRODUCT_IMAGE"],
      ["Reordenação de imagens de produto", "REORDER_PRODUCT_IMAGES"],
      ["Remoção de imagem de produto", "DELETE_PRODUCT_IMAGE"],
    ]);
    const types = within(screen.getByLabelText("Tipo de registro")).getAllByRole("option");
    expect(types.map((option) => [option.textContent, option.getAttribute("value")])).toEqual([
      ["Todos", ""],
      ["Usuário do admin", "AdminUser"],
      ["Categoria", "Category"],
      ["E-mail enviado", "EmailLog"],
      ["Produto", "Product"],
      ["Variação de produto", "ProductVariant"],
      ["Imagem de produto", "ProductImage"],
    ]);
  });

  it("showsEmptyState", async () => {
    stubAudit(() => Response.json(page([])));

    render(<AuditLogPage />);

    expect(await screen.findByRole("status")).toHaveTextContent("Nenhum registro encontrado.");
  });

  it("showsErrorAndRetries", async () => {
    let calls = 0;
    stubAudit(() => (++calls === 1 ? new Response(null, { status: 500 }) : Response.json(page([ENTRY]))));

    render(<AuditLogPage />);

    expect(await screen.findByRole("alert")).toHaveTextContent("Não foi possível carregar a auditoria.");
    fireEvent.click(screen.getByRole("button", { name: "Tentar novamente" }));

    expect(await screen.findByRole("table", { name: "Registros de auditoria" })).toBeInTheDocument();
    expect(calls).toBe(2);
  });
});
