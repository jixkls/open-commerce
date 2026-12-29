import { createApiClient } from "@open-commerce/api-client";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { useAuth } from "../auth/AuthProvider";
import { ALL_ADMIN_MODULES } from "../auth/roles";
import type { AdminModule, AdminRole } from "../auth/roles";
import { getApi } from "../lib/api";
import { AdminUsersPage } from "./AdminUsersPage";

vi.mock("../lib/api");
vi.mock("../auth/AuthProvider");

const ADMIN_ID = "9b2f3c1e-0000-4000-8000-000000000001";
const MANAGER_ID = "9b2f3c1e-0000-4000-8000-000000000002";
const OPERATOR_ID = "9b2f3c1e-0000-4000-8000-000000000003";

const ADMIN_DETAIL = {
  id: ADMIN_ID,
  name: "Ana Admin",
  email: "ana@loja.com",
  role: "ADMIN" as AdminRole,
  modules: [...ALL_ADMIN_MODULES] as AdminModule[],
  active: true,
  twoFactorEnabled: true,
  createdAt: "2026-12-20T10:00:00Z",
};

const OPERATOR_DETAIL = {
  id: OPERATOR_ID,
  name: "Beto Operador",
  email: "beto@loja.com",
  role: "OPERATOR" as AdminRole,
  modules: ["CATALOG", "COUPONS"] as AdminModule[],
  active: true,
  twoFactorEnabled: true,
  createdAt: "2026-12-21T10:00:00Z",
};

function page(items: unknown[]) {
  return { items, page: 0, size: 20, totalItems: items.length, totalPages: items.length === 0 ? 0 : 1 };
}

function mockSignedIn(id: string, role: AdminRole, modules: readonly AdminModule[]) {
  const reload = vi.fn();
  vi.mocked(useAuth).mockReturnValue({
    state: {
      status: "authenticated",
      user: { id, name: "Atual", email: "atual@loja.com", role, modules: [...modules] },
    },
    reload,
    login: vi.fn(),
    startTwoFactorSetup: vi.fn(),
    enrollTwoFactor: vi.fn(),
    completeEnrollment: vi.fn(),
    verifyTwoFactor: vi.fn(),
    logout: vi.fn(),
  });
  return reload;
}

function stubApi(respond: (request: Request, url: URL) => Response | Promise<Response>) {
  const fetchStub = vi.fn(async (input: RequestInfo | URL) => {
    const request = input as Request;
    return respond(request, new URL(request.url));
  });
  vi.mocked(getApi).mockImplementation(() => createApiClient("http://test", { fetch: fetchStub }));
  return fetchStub;
}

describe("AdminUsersPage", () => {
  beforeEach(() => {
    vi.resetAllMocks();
    localStorage.clear();
    sessionStorage.clear();
  });

  it("listsUsersWithRoleModulesStatusAndTwoFactorAndGuardsSelfActions", async () => {
    mockSignedIn(ADMIN_ID, "ADMIN", ALL_ADMIN_MODULES);
    stubApi(() => Response.json(page([ADMIN_DETAIL, OPERATOR_DETAIL])));

    render(<AdminUsersPage />);

    const table = await screen.findByRole("table", { name: "Usuários do painel admin" });
    const rows = Array.from(table.querySelectorAll(":scope > tbody > tr"));
    expect(rows).toHaveLength(2);
    expect(rows[0]).toHaveTextContent("Ana Admin");
    expect(rows[0]).toHaveTextContent("Você");
    expect(rows[0]).toHaveTextContent("Todos (implícito)");
    expect(within(rows[0] as HTMLElement).getByRole("button", { name: "Desativar Ana Admin" })).toBeDisabled();
    expect(within(rows[0] as HTMLElement).getByRole("button", { name: "Resetar 2FA de Ana Admin" })).toBeDisabled();

    expect(rows[1]).toHaveTextContent("Beto Operador");
    expect(rows[1]).toHaveTextContent("Catálogo");
    expect(rows[1]).toHaveTextContent("Cupons");
    expect(within(rows[1] as HTMLElement).getByRole("button", { name: "Desativar Beto Operador" })).toBeEnabled();
    expect(within(rows[1] as HTMLElement).getByRole("button", { name: "Resetar 2FA de Beto Operador" })).toBeEnabled();
  });

  it("managerSeesForeignModulesReadOnlyAndPreservesThemOnSave", async () => {
    mockSignedIn(MANAGER_ID, "MANAGER", ["CATALOG", "ORDERS"]);
    let capturedBody: Record<string, unknown> | undefined;
    stubApi(async (request) => {
      if (request.method === "PUT") {
        capturedBody = (await request.json()) as Record<string, unknown>;
        return Response.json({ ...OPERATOR_DETAIL, name: "Beto Editado", modules: ["CATALOG", "COUPONS", "ORDERS"] });
      }
      return Response.json(page([OPERATOR_DETAIL]));
    });

    render(<AdminUsersPage />);

    fireEvent.click(await screen.findByRole("button", { name: "Editar Beto Operador" }));
    const dialog = screen.getByRole("dialog", { name: "Editar usuário" });
    const couponsCheckbox = within(dialog).getByLabelText(/Cupons/);
    expect(couponsCheckbox).toBeChecked();
    expect(couponsCheckbox).toBeDisabled();
    expect(within(dialog).getByText("(somente leitura)")).toBeInTheDocument();

    fireEvent.change(within(dialog).getByLabelText("Nome"), { target: { value: "Beto Editado" } });
    fireEvent.click(within(dialog).getByLabelText("Pedidos"));
    fireEvent.click(within(dialog).getByRole("button", { name: "Salvar alterações" }));

    await waitFor(() => expect(capturedBody).toBeDefined());
    expect(capturedBody?.role).toBe("OPERATOR");
    expect((capturedBody?.modules as string[]).sort()).toEqual(["CATALOG", "COUPONS", "ORDERS"]);
  });

  it("createsUserWithoutLeakingPasswordAndClearsItOnRejectionOrClose", async () => {
    mockSignedIn(ADMIN_ID, "ADMIN", ALL_ADMIN_MODULES);
    const logSpy = vi.spyOn(console, "log").mockImplementation(() => {});
    const warnSpy = vi.spyOn(console, "warn").mockImplementation(() => {});
    const errorSpy = vi.spyOn(console, "error").mockImplementation(() => {});
    let capturedBody: Record<string, unknown> | undefined;
    let postAttempts = 0;
    stubApi(async (request) => {
      if (request.method === "POST") {
        postAttempts += 1;
        capturedBody = (await request.json()) as Record<string, unknown>;
        if (postAttempts === 1) {
          return Response.json(
            { type: "https://open-commerce.dev/problems/admin-user-email-duplicate" },
            { status: 422 },
          );
        }
        return Response.json({ ...OPERATOR_DETAIL, email: "novo@loja.com" }, { status: 201 });
      }
      return Response.json(page([]));
    });

    try {
      render(<AdminUsersPage />);

      fireEvent.click(await screen.findByRole("button", { name: "Novo usuário" }));
      let dialog = screen.getByRole("dialog", { name: "Novo usuário" });
      fireEvent.change(within(dialog).getByLabelText(/Senha inicial/), { target: { value: "closed-modal-secret" } });
      fireEvent.click(within(dialog).getByRole("button", { name: "Cancelar" }));

      fireEvent.click(screen.getByRole("button", { name: "Novo usuário" }));
      dialog = screen.getByRole("dialog", { name: "Novo usuário" });
      expect(within(dialog).getByLabelText(/Senha inicial/)).toHaveValue("");

      fireEvent.change(within(dialog).getByLabelText("Nome"), { target: { value: "Novo User" } });
      fireEvent.change(within(dialog).getByLabelText("E-mail"), { target: { value: "dup@loja.com" } });
      fireEvent.change(within(dialog).getByLabelText(/Senha inicial/), { target: { value: "rejected-secret-pass" } });
      fireEvent.click(within(dialog).getByRole("button", { name: "Criar usuário" }));

      expect(await within(dialog).findByRole("alert")).toHaveTextContent("Já existe um usuário com esse e-mail.");
      expect(within(dialog).getByLabelText(/Senha inicial/)).toHaveValue("");

      fireEvent.change(within(dialog).getByLabelText("E-mail"), { target: { value: "novo@loja.com" } });
      fireEvent.change(within(dialog).getByLabelText(/Senha inicial/), { target: { value: "initial-strong-pass" } });
      fireEvent.click(within(dialog).getByLabelText("Pedidos"));
      fireEvent.click(within(dialog).getByRole("button", { name: "Criar usuário" }));

      await waitFor(() => expect(postAttempts).toBe(2));
      expect(capturedBody).toEqual({
        name: "Novo User",
        email: "novo@loja.com",
        password: "initial-strong-pass",
        role: "OPERATOR",
        modules: ["ORDERS"],
      });
      expect(localStorage.length).toBe(0);
      expect(sessionStorage.length).toBe(0);
      expect(window.location.href).not.toContain("initial-strong-pass");
      expect(window.location.search).not.toContain("initial-strong-pass");
      for (const spy of [logSpy, warnSpy, errorSpy]) {
        const serialized = JSON.stringify(spy.mock.calls);
        expect(serialized).not.toContain("initial-strong-pass");
        expect(serialized).not.toContain("rejected-secret-pass");
        expect(serialized).not.toContain("closed-modal-secret");
      }
    } finally {
      logSpy.mockRestore();
      warnSpy.mockRestore();
      errorSpy.mockRestore();
    }
  });

  it("ignoresRapidDoubleClickOnActivate", async () => {
    mockSignedIn(ADMIN_ID, "ADMIN", ALL_ADMIN_MODULES);
    const inactiveOperator = { ...OPERATOR_DETAIL, active: false };
    let activateCalls = 0;
    let resolveActivate: ((response: Response) => void) | undefined;
    stubApi((request) => {
      if (request.method === "POST" && request.url.endsWith("/activate")) {
        activateCalls += 1;
        return new Promise<Response>((resolve) => {
          resolveActivate = resolve;
        });
      }
      return Response.json(page([inactiveOperator]));
    });

    render(<AdminUsersPage />);

    const activateButton = await screen.findByRole("button", { name: "Reativar Beto Operador" });
    fireEvent.click(activateButton);
    fireEvent.click(activateButton);

    expect(activateCalls).toBe(1);
    resolveActivate?.(Response.json({ ...inactiveOperator, active: true }));
    await waitFor(() =>
      expect(screen.getByRole("button", { name: "Reativar Beto Operador" })).not.toBeDisabled(),
    );
  });

  it("confirmsDeactivateAndTranslatesLastActiveAdminAndConflictErrors", async () => {
    mockSignedIn(ADMIN_ID, "ADMIN", ALL_ADMIN_MODULES);
    const otherAdmin = { ...ADMIN_DETAIL, id: "9b2f3c1e-0000-4000-8000-000000000099", name: "Outro Admin" };
    let attempt = 0;
    stubApi((request) => {
      if (request.method === "POST" && request.url.endsWith("/deactivate")) {
        attempt += 1;
        if (attempt === 1) {
          return Response.json(
            { type: "https://open-commerce.dev/problems/last-active-admin", detail: "last" },
            { status: 422 },
          );
        }
        return Response.json(
          { type: "https://open-commerce.dev/problems/concurrent-modification", detail: "conflict" },
          { status: 409 },
        );
      }
      return Response.json(page([otherAdmin]));
    });

    render(<AdminUsersPage />);

    fireEvent.click(await screen.findByRole("button", { name: "Desativar Outro Admin" }));
    const alertDialog = screen.getByRole("alertdialog", { name: "Desativar usuário" });
    fireEvent.click(within(alertDialog).getByRole("button", { name: "Confirmar desativação" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "O último administrador ativo não pode ser desativado nem ter o papel alterado.",
    );

    fireEvent.click(within(alertDialog).getByRole("button", { name: "Confirmar desativação" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Este usuário foi alterado por outra ação ao mesmo tempo. Atualize a lista e tente novamente.",
    );
  });

  it("confirmsTwoFactorResetAndCallsEndpoint", async () => {
    mockSignedIn(ADMIN_ID, "ADMIN", ALL_ADMIN_MODULES);
    let resetCalled = false;
    stubApi((request) => {
      if (request.method === "POST" && request.url.endsWith(`/${OPERATOR_ID}/2fa/reset`)) {
        resetCalled = true;
        return Response.json({ ...OPERATOR_DETAIL, twoFactorEnabled: false });
      }
      return Response.json(page([OPERATOR_DETAIL]));
    });

    render(<AdminUsersPage />);

    fireEvent.click(await screen.findByRole("button", { name: "Resetar 2FA de Beto Operador" }));
    const alertDialog = screen.getByRole("alertdialog", { name: "Resetar 2FA" });
    fireEvent.click(within(alertDialog).getByRole("button", { name: "Confirmar reset de 2FA" }));

    await waitFor(() => expect(resetCalled).toBe(true));
  });
});
