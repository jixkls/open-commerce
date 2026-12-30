import { createApiClient } from "@open-commerce/api-client";
import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { AuthProvider } from "../auth/AuthProvider";
import { ALL_ADMIN_MODULES } from "../auth/roles";
import { getApi } from "../lib/api";
import { TwoFactorVerifyPage } from "./TwoFactorVerifyPage";

vi.mock("../lib/api");

function stubVerifyApi(verifyHandler: () => Response | Promise<Response>) {
  const fetchStub = vi.fn(async (input: RequestInfo | URL) => {
    const request = input as Request;
    const { pathname } = new URL(request.url);
    if (pathname === "/api/admin/auth/session") {
      return Response.json({ status: "TWO_FACTOR_VERIFICATION_REQUIRED", pendingEmail: "ana@loja.com" });
    }
    if (pathname === "/api/admin/auth/2fa/verify") {
      return verifyHandler();
    }
    return new Response(null, { status: 404 });
  });
  vi.mocked(getApi).mockImplementation(() => createApiClient("http://test", { fetch: fetchStub }));
}

function renderPage() {
  render(
    <MemoryRouter initialEntries={["/2fa/verify"]}>
      <AuthProvider>
        <Routes>
          <Route path="/2fa/verify" element={<TwoFactorVerifyPage storeName="Loja Teste" />} />
          <Route path="/" element={<p>Painel Loja</p>} />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe("TwoFactorVerifyPage", () => {
  beforeEach(() => {
    vi.resetAllMocks();
  });

  it("switchesToRecoveryCodeModeAndSignsIn", async () => {
    stubVerifyApi(() =>
      Response.json({ id: "1", name: "Ana", email: "ana@loja.com", role: "ADMIN", modules: [...ALL_ADMIN_MODULES] }),
    );

    renderPage();

    fireEvent.click(await screen.findByRole("button", { name: "Usar código de recuperação" }));
    fireEvent.change(screen.getByLabelText("Código de recuperação"), { target: { value: "AAAAA-BBBBB" } });
    fireEvent.click(screen.getByRole("button", { name: "Verificar" }));

    expect(await screen.findByText("Painel Loja")).toBeInTheDocument();
  });

  it("showsInvalidCodeErrorOn422", async () => {
    stubVerifyApi(() =>
      Response.json({ type: "https://open-commerce.dev/problems/invalid-two-factor-code" }, { status: 422 }),
    );

    renderPage();

    fireEvent.change(await screen.findByLabelText("Código de 6 dígitos"), { target: { value: "000000" } });
    fireEvent.click(screen.getByRole("button", { name: "Verificar" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Código inválido ou expirado.");
  });

  it("showsLockoutMinutesOn429", async () => {
    stubVerifyApi(() =>
      Response.json({ title: "Too Many Requests" }, { status: 429, headers: { "Retry-After": "120" } }),
    );

    renderPage();

    fireEvent.change(await screen.findByLabelText("Código de 6 dígitos"), { target: { value: "123456" } });
    fireEvent.click(screen.getByRole("button", { name: "Verificar" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Muitas tentativas. Tente novamente em 2 minutos.");
  });
});
