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
            action: "UPDATE_PRODUCT",
            entityType: "Product",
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
    expect(rows[0]).toHaveTextContent("UPDATE_PRODUCT");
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
    fireEvent.change(screen.getByLabelText("Ação"), { target: { value: "admin_login" } });
    fireEvent.change(screen.getByLabelText("De"), { target: { value: "2026-12-01T00:00" } });
    fireEvent.click(screen.getByRole("button", { name: "Filtrar" }));
    expect(await screen.findByText(/Página 1 de 2/)).toBeInTheDocument();

    const lastUrl = new URL((fetchStub.mock.calls.at(-1)![0] as Request).url);
    expect(lastUrl.pathname).toBe("/api/admin/audit");
    expect(lastUrl.searchParams.get("author")).toBe("ana");
    expect(lastUrl.searchParams.get("action")).toBe("ADMIN_LOGIN");
    expect(lastUrl.searchParams.get("from")).toBe(new Date("2026-12-01T00:00").toISOString());
    expect(lastUrl.searchParams.get("page")).toBe("0");
    expect(lastUrl.searchParams.get("size")).toBe("20");
    expect(lastUrl.searchParams.has("entityType")).toBe(false);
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
    expect(lastUrl.searchParams.get("from")).toBe(new Date("2026-12-20T10:15").toISOString());
    expect(lastUrl.searchParams.get("to")).toBe(new Date("2026-12-20T10:16").toISOString());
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
