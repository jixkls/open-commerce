import { createApiClient } from "@open-commerce/api-client";
import { fireEvent, render, screen, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { getApi } from "../lib/api";
import { EntityHistory } from "./EntityHistory";
import { ADMIN_USER_FIELD_LABELS } from "./format";

vi.mock("../lib/api");

const USER_ID = "9b2f3c1e-0000-4000-8000-000000000001";

function stubHistory(respond: (request: Request) => Response) {
  const fetchStub = vi.fn(async (input: RequestInfo | URL) => respond(input as Request));
  vi.mocked(getApi).mockImplementation(() => createApiClient("http://test", { fetch: fetchStub }));
  return fetchStub;
}

describe("EntityHistory", () => {
  beforeEach(() => {
    vi.resetAllMocks();
  });

  it("listsRevisionsWithAuthorAndFieldChanges", async () => {
    const fetchStub = stubHistory(() =>
      Response.json([
        {
          revision: 7,
          changedAt: "2026-12-20T10:15:30Z",
          changedBy: "dono@loja.com",
          kind: "UPDATED",
          changes: [{ field: "role", before: "OPERATOR", after: "ADMIN" }],
        },
        {
          revision: 3,
          changedAt: "2026-12-19T09:00:00Z",
          changedBy: "system",
          kind: "CREATED",
          changes: [{ field: "name", before: null, after: "Ana" }],
        },
      ]),
    );

    render(
      <EntityHistory endpoint="/api/admin/users/{id}/history" id={USER_ID} fieldLabels={ADMIN_USER_FIELD_LABELS} />,
    );

    const items = await screen.findAllByRole("listitem");
    expect(items).toHaveLength(2);
    expect(items[0]).toHaveTextContent("Alterado");
    expect(items[0]).toHaveTextContent("dono@loja.com");
    expect(within(items[0]).getByRole("rowheader", { name: "Papel" })).toBeInTheDocument();
    expect(within(items[0]).getByText("OPERATOR")).toBeInTheDocument();
    expect(within(items[0]).getByText("ADMIN")).toBeInTheDocument();
    expect(items[1]).toHaveTextContent("Criado");
    expect(within(items[1]).getByText("—")).toBeInTheDocument();

    const request = fetchStub.mock.calls[0][0] as Request;
    expect(new URL(request.url).pathname).toBe(`/api/admin/users/${USER_ID}/history`);
  });

  it("showsEmptyState", async () => {
    stubHistory(() => Response.json([]));

    render(<EntityHistory endpoint="/api/admin/users/{id}/history" id={USER_ID} />);

    expect(await screen.findByRole("status")).toHaveTextContent("Nenhuma alteração registrada.");
  });

  it("showsErrorAndRetries", async () => {
    let calls = 0;
    stubHistory(() => (++calls === 1 ? new Response(null, { status: 500 }) : Response.json([])));

    render(<EntityHistory endpoint="/api/admin/users/{id}/history" id={USER_ID} />);

    expect(await screen.findByRole("alert")).toHaveTextContent("Não foi possível carregar o histórico.");
    fireEvent.click(screen.getByRole("button", { name: "Tentar novamente" }));

    expect(await screen.findByRole("status")).toHaveTextContent("Nenhuma alteração registrada.");
    expect(calls).toBe(2);
  });
});
