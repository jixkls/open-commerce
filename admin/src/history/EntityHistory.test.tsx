import { act, fireEvent, render, screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { EntityHistory } from "./EntityHistory";
import type { EntityRevision } from "./EntityHistory";

const RECORD_ID = "9b2f3c1e-0000-4000-8000-000000000001";

const REVISIONS: EntityRevision[] = [
  {
    revision: 7,
    changedAt: "2026-12-20T10:15:30Z",
    changedBy: "dono@loja.com",
    kind: "UPDATED",
    changes: [{ field: "price", before: "10.00", after: "12.00" }],
  },
  {
    revision: 3,
    changedAt: "2026-12-19T09:00:00Z",
    changedBy: "system",
    kind: "CREATED",
    changes: [{ field: "name", before: null, after: "Camiseta" }],
  },
];

describe("EntityHistory", () => {
  it("listsRevisionsWithAuthorAndFieldChanges", async () => {
    const load = vi.fn<(id: string) => Promise<EntityRevision[]>>(async () => REVISIONS);

    render(<EntityHistory id={RECORD_ID} load={load} fieldLabels={{ price: "Preço" }} />);

    const items = await screen.findAllByRole("listitem");
    expect(items).toHaveLength(2);
    expect(items[0]).toHaveTextContent("Alterado");
    expect(items[0]).toHaveTextContent("dono@loja.com");
    expect(within(items[0]).getByRole("rowheader", { name: "Preço" })).toBeInTheDocument();
    expect(within(items[0]).getByText("10.00")).toBeInTheDocument();
    expect(within(items[0]).getByText("12.00")).toBeInTheDocument();
    expect(items[1]).toHaveTextContent("Criado");
    expect(within(items[1]).getByText("—")).toBeInTheDocument();
    expect(load).toHaveBeenCalledExactlyOnceWith(RECORD_ID);
  });

  it("showsEmptyState", async () => {
    render(<EntityHistory id={RECORD_ID} load={async () => []} />);

    expect(await screen.findByRole("status")).toHaveTextContent("Nenhuma alteração registrada.");
  });

  it("showsErrorAndRetries", async () => {
    const load = vi.fn<(id: string) => Promise<EntityRevision[]>>()
      .mockRejectedValueOnce(new Error("offline"))
      .mockResolvedValueOnce([]);

    render(<EntityHistory id={RECORD_ID} load={load} />);

    expect(await screen.findByRole("alert")).toHaveTextContent("Não foi possível carregar o histórico.");
    fireEvent.click(screen.getByRole("button", { name: "Tentar novamente" }));

    expect(await screen.findByRole("status")).toHaveTextContent("Nenhuma alteração registrada.");
    expect(load).toHaveBeenCalledTimes(2);
  });

  it("doesNotReloadWhenTheParentPassesANewCallback", async () => {
    const load = vi.fn<(id: string) => Promise<EntityRevision[]>>(async () => REVISIONS);
    const { rerender } = render(<EntityHistory id={RECORD_ID} load={(id) => load(id)} />);
    await screen.findAllByRole("listitem");

    rerender(<EntityHistory id={RECORD_ID} load={(id) => load(id)} />);

    expect(load).toHaveBeenCalledTimes(1);
  });

  it("showsLoadingInsteadOfThePreviousRecordWhenTheIdChanges", async () => {
    const otherId = "9b2f3c1e-0000-4000-8000-000000000002";
    let resolveOther: (revisions: EntityRevision[]) => void = () => {};
    const load = vi.fn<(id: string) => Promise<EntityRevision[]>>((id) =>
      id === RECORD_ID ? Promise.resolve(REVISIONS) : new Promise((resolve) => (resolveOther = resolve)),
    );
    const { rerender } = render(<EntityHistory id={RECORD_ID} load={load} />);
    expect(await screen.findAllByRole("listitem")).toHaveLength(2);

    rerender(<EntityHistory id={otherId} load={load} />);

    expect(screen.getByText("Carregando histórico…")).toBeInTheDocument();
    expect(screen.queryByRole("listitem")).not.toBeInTheDocument();
    expect(load).toHaveBeenLastCalledWith(otherId);

    act(() => resolveOther([]));
    expect(await screen.findByRole("status")).toHaveTextContent("Nenhuma alteração registrada.");
  });

  it("labelsEachSectionWithItsOwnTitle", async () => {
    render(
      <>
        <EntityHistory id={RECORD_ID} load={async () => []} title="Histórico A" />
        <EntityHistory id={RECORD_ID} load={async () => []} title="Histórico B" />
      </>,
    );

    expect(await screen.findByRole("region", { name: "Histórico A" })).toBeInTheDocument();
    expect(screen.getByRole("region", { name: "Histórico B" })).toBeInTheDocument();
  });
});
