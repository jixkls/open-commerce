import { createApiClient } from "@open-commerce/api-client";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { AuthProvider } from "../auth/AuthProvider";
import { getApi } from "../lib/api";
import { LoginPage } from "./LoginPage";

vi.mock("../lib/api");

function stubLogin(respond: () => Promise<Response>) {
  const loginCalls = vi.fn();
  const fetchStub = vi.fn(async (input: RequestInfo | URL) => {
    const request = input as Request;
    if (request.method === "GET") return Response.json({ status: "ANONYMOUS" });
    loginCalls();
    return respond();
  });
  vi.mocked(getApi).mockImplementation(() => createApiClient("http://test", { fetch: fetchStub }));
  return loginCalls;
}

async function submitCredentials() {
  render(
    <MemoryRouter initialEntries={["/login"]}>
      <AuthProvider>
        <Routes>
          <Route path="/login" element={<LoginPage storeName="Loja Teste" />} />
          <Route path="/2fa/setup" element={<p>Setup 2FA</p>} />
          <Route path="/2fa/verify" element={<p>Verify 2FA</p>} />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  );
  fireEvent.change(await screen.findByLabelText("E-mail"), { target: { value: "ana@loja.com" } });
  fireEvent.change(screen.getByLabelText("Senha"), { target: { value: "segredo" } });
  fireEvent.click(screen.getByRole("button", { name: "Entrar" }));
}

describe("LoginPage", () => {
  beforeEach(() => {
    vi.resetAllMocks();
  });

  it("navigatesToTwoFactorSetupWhenEnrollmentRequired", async () => {
    stubLogin(async () =>
      Response.json({ status: "TWO_FACTOR_ENROLLMENT_REQUIRED", pendingEmail: "ana@loja.com" }),
    );

    await submitCredentials();

    expect(await screen.findByText("Setup 2FA")).toBeInTheDocument();
  });

  it("navigatesToTwoFactorVerifyWhenVerificationRequired", async () => {
    stubLogin(async () =>
      Response.json({ status: "TWO_FACTOR_VERIFICATION_REQUIRED", pendingEmail: "ana@loja.com" }),
    );

    await submitCredentials();

    expect(await screen.findByText("Verify 2FA")).toBeInTheDocument();
  });

  it("showsGenericMessageOnInvalidCredentials", async () => {
    stubLogin(async () => Response.json({ title: "Unauthorized" }, { status: 401 }));

    await submitCredentials();

    expect(await screen.findByRole("alert")).toHaveTextContent("E-mail ou senha inválidos.");
    expect(screen.getByRole("button", { name: "Entrar" })).toBeEnabled();
  });

  it.each([403, 400])("showsFailureMessageOnForbiddenOrValidationError (%i)", async (status) => {
    stubLogin(async () => Response.json({ title: "Error" }, { status }));

    await submitCredentials();

    expect(await screen.findByRole("alert")).toHaveTextContent("Não foi possível entrar. Tente novamente.");
  });

  it.each([
    ["60", "Muitas tentativas. Tente novamente em 1 minuto."],
    ["61", "Muitas tentativas. Tente novamente em 2 minutos."],
    ["3600", "Muitas tentativas. Tente novamente em 60 minutos."],
  ])("showsRemainingMinutesWhenLocked (Retry-After %s)", async (retryAfter, message) => {
    stubLogin(async () =>
      Response.json({ title: "Too Many Requests" }, { status: 429, headers: { "Retry-After": retryAfter } }),
    );

    await submitCredentials();

    expect(await screen.findByRole("alert")).toHaveTextContent(message);
    expect(screen.getByRole("button", { name: "Entrar" })).toBeEnabled();
  });

  it("asksToTryLaterWhenLockedWithoutRetryAfter", async () => {
    stubLogin(async () => Response.json({ title: "Too Many Requests" }, { status: 429 }));

    await submitCredentials();

    expect(await screen.findByRole("alert")).toHaveTextContent("Muitas tentativas. Tente novamente mais tarde.");
  });

  it("clearsPreviousMessageOnNewSubmission", async () => {
    let response = Promise.resolve(Response.json({ title: "Too Many Requests" }, { status: 429 }));
    stubLogin(() => response);

    await submitCredentials();
    await screen.findByRole("alert");

    response = new Promise<Response>(() => {});
    fireEvent.click(screen.getByRole("button", { name: "Entrar" }));

    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("disablesButtonWhileSubmitting", async () => {
    let finish: (response: Response) => void = () => {};
    const loginCalls = stubLogin(() => new Promise<Response>((resolve) => (finish = resolve)));

    await submitCredentials();

    const button = await screen.findByRole("button", { name: "Entrando…" });
    expect(button).toBeDisabled();
    await waitFor(() => expect(loginCalls).toHaveBeenCalled());

    finish(Response.json({ title: "Unauthorized" }, { status: 401 }));
    expect(await screen.findByRole("button", { name: "Entrar" })).toBeEnabled();
  });
});
