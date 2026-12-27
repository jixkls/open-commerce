import { createApiClient } from "@open-commerce/api-client";
import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { AuthProvider } from "../auth/AuthProvider";
import { ALL_ADMIN_MODULES } from "../auth/roles";
import { getApi } from "../lib/api";
import { TwoFactorSetupPage } from "./TwoFactorSetupPage";

vi.mock("../lib/api");

const RECOVERY_CODES = [
  "AAAAA-BBBBB",
  "CCCCC-DDDDD",
  "EEEEE-FFFFF",
  "GGGGG-HHHHH",
  "JJJJJ-KKKKK",
  "LLLLL-MMMMM",
  "NNNNN-PPPPP",
  "QQQQQ-RRRRR",
];

function stubSetupApi(enrollHandler: () => Response | Promise<Response>) {
  const fetchStub = vi.fn(async (input: RequestInfo | URL) => {
    const request = input as Request;
    const { pathname } = new URL(request.url);
    if (pathname === "/api/admin/auth/session") {
      return Response.json({ status: "TWO_FACTOR_ENROLLMENT_REQUIRED", pendingEmail: "ana@loja.com" });
    }
    if (pathname === "/api/admin/auth/2fa/setup") {
      return Response.json({
        secret: "JBSWY3DPEHPK3PXP",
        otpauthUri: "otpauth://totp/Loja:ana%40loja.com?secret=JBSWY3DPEHPK3PXP&issuer=Loja&algorithm=SHA1&digits=6&period=30",
        issuer: "Loja",
        accountEmail: "ana@loja.com",
      });
    }
    if (pathname === "/api/admin/auth/2fa/enroll") {
      return enrollHandler();
    }
    return new Response(null, { status: 404 });
  });
  vi.mocked(getApi).mockImplementation(() => createApiClient("http://test", { fetch: fetchStub }));
}

function renderPage() {
  render(
    <MemoryRouter initialEntries={["/2fa/setup"]}>
      <AuthProvider>
        <Routes>
          <Route path="/2fa/setup" element={<TwoFactorSetupPage storeName="Loja Teste" />} />
          <Route path="/" element={<p>Painel Loja</p>} />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe("TwoFactorSetupPage", () => {
  beforeEach(() => {
    vi.resetAllMocks();
  });

  it("rendersQrAndManualKeyAndShowsRecoveryCodesAfterEnrollment", async () => {
    stubSetupApi(() =>
      Response.json({
        user: { id: "1", name: "Ana", email: "ana@loja.com", role: "ADMIN", modules: [...ALL_ADMIN_MODULES] },
        recoveryCodes: RECOVERY_CODES,
      }),
    );

    renderPage();

    expect(await screen.findByTestId("totp-manual-key")).toHaveAttribute("data-secret", "JBSWY3DPEHPK3PXP");
    expect(screen.getByLabelText("QR code do autenticador")).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("Código de 6 dígitos"), { target: { value: "123456" } });
    fireEvent.click(screen.getByRole("button", { name: "Ativar 2FA" }));

    const list = await screen.findByTestId("recovery-codes");
    expect(list.querySelectorAll("li")).toHaveLength(8);
    expect(screen.getByRole("button", { name: "Continuar para o painel" })).toBeDisabled();

    fireEvent.click(screen.getByLabelText(/Guardei meus códigos/i));
    fireEvent.click(screen.getByRole("button", { name: "Continuar para o painel" }));
    expect(await screen.findByText("Painel Loja")).toBeInTheDocument();
  });

  it("showsErrorWhenVerificationCodeIsInvalid", async () => {
    stubSetupApi(() =>
      Response.json({ type: "https://open-commerce.dev/problems/invalid-two-factor-code" }, { status: 422 }),
    );

    renderPage();

    fireEvent.change(await screen.findByLabelText("Código de 6 dígitos"), { target: { value: "000000" } });
    fireEvent.click(screen.getByRole("button", { name: "Ativar 2FA" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Código inválido ou expirado. Tente novamente.");
  });
});
