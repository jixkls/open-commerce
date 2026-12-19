import { createApiClient } from "@open-commerce/api-client";
import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import App from "./App";
import { getApi } from "./lib/api";

vi.mock("./lib/api");

function stubApi(response: Response) {
  const fetchStub = vi.fn(async () => response);
  vi.mocked(getApi).mockImplementation(() => createApiClient("http://test", { fetch: fetchStub }));
}

describe("App", () => {
  beforeEach(() => {
    vi.resetAllMocks();
  });

  it("showsStoreNameFromApi", async () => {
    stubApi(Response.json({ name: "Loja Teste", currency: "BRL" }));

    render(<App />);

    expect(screen.getByText("Carregando…")).toBeInTheDocument();
    expect(await screen.findByRole("heading", { level: 1, name: "Loja Teste" })).toBeInTheDocument();
  });

  it("showsErrorWhenApiFails", async () => {
    stubApi(Response.json({ error: "boom" }, { status: 500 }));

    render(<App />);

    expect(await screen.findByText("Não foi possível carregar a loja.")).toBeInTheDocument();
    expect(screen.queryByRole("heading", { level: 1 })).not.toBeInTheDocument();
  });
});
