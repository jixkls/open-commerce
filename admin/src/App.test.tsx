import { createApiClient } from "@open-commerce/api-client";
import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router";
import { beforeEach, describe, expect, it, vi } from "vitest";
import App, { AdminApp } from "./App";
import { ALL_ADMIN_MODULES } from "./auth/roles";
import type { AdminModule, AdminRole } from "./auth/roles";
import { getApi, SESSION_EXPIRED_EVENT } from "./lib/api";
import { RouteGuard } from "./shell/RouteGuard";
import { DEFAULT_WORLDS } from "./worlds/worlds";

vi.mock("./lib/api");

const ADMIN = {
  id: "9b2f3c1e-0000-4000-8000-000000000001",
  name: "Ana Admin",
  email: "ana@loja.com",
  role: "ADMIN" as AdminRole,
  modules: [...ALL_ADMIN_MODULES] as AdminModule[],
};

type Responder = (request: Request) => Response;
type Responders = Record<string, Responder>;

// Answers by "METHOD path"; anything not overridden defaults to a signed-in ADMIN.
function stubApiByPath(
  overrides: Responders = {},
  role: AdminRole = ADMIN.role,
  modules: readonly AdminModule[] = ALL_ADMIN_MODULES,
) {
  const responders: Responders = {
    "GET /api/store/meta": () => Response.json({ name: "open-commerce", currency: "BRL" }),
    "GET /api/admin/auth/session": () =>
      Response.json({ status: "AUTHENTICATED", user: { ...ADMIN, role, modules } }),
    ...overrides,
  };
  const fetchStub = vi.fn(async (input: RequestInfo | URL) => {
    const request = input as Request;
    const responder = responders[`${request.method} ${new URL(request.url).pathname}`];
    return responder ? responder(request) : new Response(null, { status: 404 });
  });
  vi.mocked(getApi).mockImplementation(() => createApiClient("http://test", { fetch: fetchStub }));
  return fetchStub;
}

function stubApi(storeMeta: Response) {
  return stubApiByPath({ "GET /api/store/meta": () => storeMeta.clone() });
}

const SIGNED_OUT: Responders = {
  "GET /api/admin/auth/session": () => Response.json({ status: "ANONYMOUS" }),
};

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AdminApp />
    </MemoryRouter>,
  );
}

describe("App", () => {
  beforeEach(() => {
    vi.resetAllMocks();
    window.history.replaceState(null, "", "/");
  });

  it("showsStoreNameFromApi", async () => {
    stubApi(Response.json({ name: "Loja Teste", currency: "BRL" }));

    render(<App />);

    expect(screen.getByText("Carregando…")).toBeInTheDocument();
    expect(await screen.findByRole("heading", { level: 1, name: "Loja Teste" })).toBeInTheDocument();
  });

  it("showsErrorWhenApiFailsAndAllowsRetry", async () => {
    let metaCalls = 0;
    const fetchStub = stubApiByPath({
      "GET /api/store/meta": () =>
        ++metaCalls === 1
          ? Response.json({ error: "boom" }, { status: 500 })
          : Response.json({ name: "Loja Recuperada", currency: "BRL" }),
    });

    render(<App />);

    expect(await screen.findByText("Não foi possível carregar a loja.")).toBeInTheDocument();
    expect(screen.queryByRole("heading", { level: 1 })).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Tentar novamente" }));

    expect(await screen.findByRole("heading", { level: 1, name: "Loja Recuperada" })).toBeInTheDocument();
    expect(metaCalls).toBe(2);
    expect(fetchStub).toHaveBeenCalledTimes(3);
  });

  it("anonymousVisitorIsRedirectedToLogin", async () => {
    stubApiByPath(SIGNED_OUT);

    renderAt("/store");

    expect(await screen.findByRole("button", { name: "Entrar" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { level: 1, name: "open-commerce" })).toBeInTheDocument();
    expect(screen.getByText("Entrar no painel")).toBeInTheDocument();
  });

  it("loginReturnsToRequestedRoute", async () => {
    stubApiByPath({
      ...SIGNED_OUT,
      "POST /api/admin/auth/login": () =>
        Response.json({ status: "TWO_FACTOR_VERIFICATION_REQUIRED", pendingEmail: ADMIN.email }),
      "POST /api/admin/auth/2fa/verify": () => Response.json(ADMIN),
      "GET /api/admin/categories": () => Response.json([]),
      "GET /api/admin/products": () => Response.json({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 }),
    });

    renderAt("/store/products");

    fireEvent.change(await screen.findByLabelText("E-mail"), { target: { value: "ana@loja.com" } });
    fireEvent.change(screen.getByLabelText("Senha"), { target: { value: "segredo" } });
    fireEvent.click(screen.getByRole("button", { name: "Entrar" }));

    fireEvent.change(await screen.findByLabelText("Código de 6 dígitos"), { target: { value: "123456" } });
    fireEvent.click(screen.getByRole("button", { name: "Verificar" }));

    expect(await screen.findByRole("heading", { level: 2, name: "Produtos" })).toBeInTheDocument();
  });

  it("pendingTwoFactorEnrollmentRedirectsStoreBackToSetup", async () => {
    stubApiByPath({
      "GET /api/admin/auth/session": () =>
        Response.json({ status: "TWO_FACTOR_ENROLLMENT_REQUIRED", pendingEmail: ADMIN.email }),
      "POST /api/admin/auth/2fa/setup": () =>
        Response.json({
          secret: "JBSWY3DPEHPK3PXP",
          otpauthUri: "otpauth://totp/Loja:ana%40loja.com?secret=JBSWY3DPEHPK3PXP&issuer=Loja&algorithm=SHA1&digits=6&period=30",
          issuer: "Loja",
          accountEmail: ADMIN.email,
        }),
    });

    renderAt("/store");

    expect(await screen.findByText("Ativar verificação em duas etapas (2FA)")).toBeInTheDocument();
    expect(screen.queryByRole("navigation", { name: "Navegação do mundo Loja" })).not.toBeInTheDocument();
  });

  it("pendingTwoFactorVerificationRedirectsStoreBackToVerify", async () => {
    stubApiByPath({
      "GET /api/admin/auth/session": () =>
        Response.json({ status: "TWO_FACTOR_VERIFICATION_REQUIRED", pendingEmail: ADMIN.email }),
    });

    renderAt("/store");

    expect(await screen.findByText("Verificação em duas etapas")).toBeInTheDocument();
    expect(screen.queryByRole("navigation", { name: "Navegação do mundo Loja" })).not.toBeInTheDocument();
  });

  it("loginFallsBackToHomeWhenReturnPathIsUnsafe", async () => {
    stubApiByPath({
      ...SIGNED_OUT,
      "POST /api/admin/auth/login": () =>
        Response.json({ status: "TWO_FACTOR_VERIFICATION_REQUIRED", pendingEmail: ADMIN.email }),
      "POST /api/admin/auth/2fa/verify": () => Response.json(ADMIN),
    });

    render(
      <MemoryRouter initialEntries={[{ pathname: "/login", state: { from: "//evil.example/x" } }]}>
        <AdminApp />
      </MemoryRouter>,
    );

    fireEvent.change(await screen.findByLabelText("E-mail"), { target: { value: "ana@loja.com" } });
    fireEvent.change(screen.getByLabelText("Senha"), { target: { value: "segredo" } });
    fireEvent.click(screen.getByRole("button", { name: "Entrar" }));

    fireEvent.change(await screen.findByLabelText("Código de 6 dígitos"), { target: { value: "123456" } });
    fireEvent.click(screen.getByRole("button", { name: "Verificar" }));

    expect(await screen.findByRole("heading", { level: 2, name: "Loja" })).toBeInTheDocument();
  });

  it("redirectsAuthenticatedVisitorAwayFromLogin", async () => {
    stubApiByPath();

    renderAt("/login");

    expect(await screen.findByRole("heading", { level: 2, name: "Loja" })).toBeInTheDocument();
  });

  it("userMenuShowsNameRoleAndLogsOut", async () => {
    stubApiByPath({ "POST /api/admin/auth/logout": () => new Response(null, { status: 204 }) });

    renderAt("/store");

    expect(await screen.findByText("Ana Admin")).toBeInTheDocument();
    expect(screen.getByText("Administrador")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Sair" }));

    expect(await screen.findByRole("button", { name: "Entrar" })).toBeInTheDocument();
  });

  it("sessionExpiredEventSendsToLogin", async () => {
    stubApiByPath();

    renderAt("/store");
    expect(await screen.findByText("Ana Admin")).toBeInTheDocument();

    act(() => {
      window.dispatchEvent(new Event(SESSION_EXPIRED_EVENT));
    });

    expect(await screen.findByRole("button", { name: "Entrar" })).toBeInTheDocument();
    expect(screen.queryByText("Ana Admin")).not.toBeInTheDocument();
  });

  it("logoutGoesToLoginEvenWhenApiReturns401", async () => {
    stubApiByPath({
      "POST /api/admin/auth/logout": () => Response.json({ title: "Unauthorized" }, { status: 401 }),
    });

    renderAt("/store");
    fireEvent.click(await screen.findByRole("button", { name: "Sair" }));

    expect(await screen.findByRole("button", { name: "Entrar" })).toBeInTheDocument();
  });

  it("sessionCheckFailureShowsRetryScreen", async () => {
    let sessionCalls = 0;
    stubApiByPath({
      "GET /api/admin/auth/session": () =>
        ++sessionCalls === 1
          ? new Response(null, { status: 500 })
          : Response.json({ status: "AUTHENTICATED", user: ADMIN }),
    });

    renderAt("/store");

    expect(await screen.findByText("Não foi possível carregar a loja.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Tentar novamente" }));

    expect(await screen.findByRole("heading", { level: 2, name: "Loja" })).toBeInTheDocument();
    await waitFor(() => expect(sessionCalls).toBe(2));
  });

  it("showsStoreActiveAndMercadoLivreDisabledInChannelDropdown", async () => {
    stubApi(Response.json({ name: "open-commerce", currency: "BRL" }));

    render(
      <MemoryRouter initialEntries={["/"]}>
        <AdminApp />
      </MemoryRouter>,
    );

    expect(await screen.findByRole("heading", { level: 1, name: "open-commerce" })).toBeInTheDocument();

    const trigger = screen.getByRole("button", { name: "Canal de vendas" });
    expect(trigger).toHaveAttribute("aria-expanded", "false");
    expect(trigger).toHaveAttribute("title", "Canal: Loja");

    fireEvent.click(trigger);
    expect(trigger).toHaveAttribute("aria-expanded", "true");

    const menu = screen.getByRole("menu", { name: "Seletor de mundo" });
    const storeOption = within(menu).getByRole("menuitemradio", { name: /Loja/i });
    const mlOption = within(menu).getByRole("menuitemradio", { name: /Mercado Livre/i });

    expect(storeOption).toBeEnabled();
    expect(storeOption).toHaveAttribute("aria-checked", "true");
    expect(mlOption).toBeDisabled();
    expect(within(mlOption).getByText("Em breve")).toBeInTheDocument();

    fireEvent.click(mlOption);
    expect(screen.getByRole("heading", { level: 2, name: "Loja" })).toBeInTheDocument();
    expect(
      within(screen.getByRole("main")).getByText(/Gerencie catálogo, vendas, conteúdo e operação/i),
    ).toBeInTheDocument();

    fireEvent.keyDown(document, { key: "Escape" });
    expect(screen.queryByRole("menu", { name: "Seletor de mundo" })).not.toBeInTheDocument();
    expect(trigger).toHaveFocus();

    const catalog = within(screen.getByRole("region", { name: "Catálogo" }));
    expect(catalog.getByRole("link", { name: /Produtos/ })).toHaveAttribute("href", "/store/products");
    expect(catalog.getByRole("link", { name: /Produtos/ })).not.toHaveTextContent("Em breve");
    expect(catalog.getByRole("link", { name: /Categorias/ })).toHaveAttribute("href", "/store/categories");
    expect(catalog.getByRole("link", { name: /Categorias/ })).not.toHaveTextContent("Em breve");
    expect(catalog.getByRole("link", { name: /Estoque/ })).toHaveAttribute("href", "/store/stock");
    expect(catalog.getByRole("link", { name: /Estoque/ })).toHaveTextContent("Em breve");
    const content = within(screen.getByRole("region", { name: "Conteúdo" }));
    expect(content.getByRole("link", { name: /Redirecionamentos/ })).toHaveAttribute("href", "/store/redirects");
    expect(content.getByRole("link", { name: /Redirecionamentos/ })).not.toHaveTextContent("Em breve");
    const operations = within(screen.getByRole("region", { name: "Operação" }));
    expect(operations.getByRole("link", { name: /Auditoria/ })).not.toHaveTextContent("Em breve");
    expect(operations.getByRole("link", { name: /E-mails enviados/ })).not.toHaveTextContent("Em breve");
  });

  it("redirectsDisabledWorldRouteBackToDefaultWorld", async () => {
    stubApi(Response.json({ name: "open-commerce", currency: "BRL" }));

    render(
      <MemoryRouter initialEntries={["/mercado-livre"]}>
        <AdminApp />
      </MemoryRouter>,
    );

    expect(await screen.findByRole("heading", { level: 2, name: "Loja" })).toBeInTheDocument();
    expect(screen.getByRole("navigation", { name: "Navegação do mundo Loja" })).toBeInTheDocument();
  });

  it("swapsNavigationAndContentWhenSwitchingEnabledWorldsViaDropdown", async () => {
    stubApi(Response.json({ name: "open-commerce", currency: "BRL" }));
    const bothEnabled = DEFAULT_WORLDS.map((world) => ({
      ...world,
      enabled: true,
      badge: undefined,
    }));

    render(
      <MemoryRouter initialEntries={["/store"]}>
        <AdminApp worlds={bothEnabled} />
      </MemoryRouter>,
    );

    expect(await screen.findByRole("heading", { level: 2, name: "Loja" })).toBeInTheDocument();
    const storeNav = screen.getByRole("navigation", { name: "Navegação do mundo Loja" });
    expect(within(storeNav).getByRole("link", { name: /Produtos/i })).toBeInTheDocument();
    expect(within(storeNav).getByRole("link", { name: /Cupons/i })).toBeInTheDocument();
    expect(within(storeNav).queryByRole("link", { name: /Anúncios/i })).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Canal de vendas" }));
    const menu = screen.getByRole("menu", { name: "Seletor de mundo" });
    fireEvent.click(within(menu).getByRole("menuitemradio", { name: /Mercado Livre/i }));

    expect(await screen.findByRole("heading", { level: 2, name: "Mercado Livre" })).toBeInTheDocument();
    const mlNav = screen.getByRole("navigation", { name: "Navegação do mundo Mercado Livre" });
    expect(within(mlNav).getByRole("link", { name: /Anúncios/i })).toBeInTheDocument();
    expect(within(mlNav).getByRole("link", { name: /Perguntas/i })).toBeInTheDocument();
    expect(within(mlNav).queryByRole("link", { name: /Produtos/i })).not.toBeInTheDocument();
    expect(
      within(screen.getByRole("main")).getByText(/As seções do Mercado Livre ainda estão em preparação/i),
    ).toBeInTheDocument();
  });

  it("collapsesAndExpandsDesktopSidebarWhileKeepingChannelDropdownUsable", async () => {
    stubApi(Response.json({ name: "open-commerce", currency: "BRL" }));

    render(
      <MemoryRouter initialEntries={["/store"]}>
        <AdminApp />
      </MemoryRouter>,
    );

    const expandButton = await screen.findByRole("button", { name: "Expandir menu" });
    expect(expandButton).toHaveAttribute("aria-expanded", "false");

    const trigger = screen.getByRole("button", { name: "Canal de vendas" });
    fireEvent.click(trigger);
    expect(screen.getByRole("menu", { name: "Seletor de mundo" })).toBeInTheDocument();
    fireEvent.keyDown(document, { key: "Escape" });

    fireEvent.click(expandButton);
    const collapseButton = screen.getByRole("button", { name: "Recolher menu" });
    expect(collapseButton).toHaveAttribute("aria-expanded", "true");
    fireEvent.click(collapseButton);
    expect(screen.getByRole("button", { name: "Expandir menu" })).toHaveAttribute("aria-expanded", "false");
  });

  it("filtersSectionsWithoutAccentsAndRecoversFromEmptyResults", async () => {
    stubApi(Response.json({ name: "Loja", currency: "BRL" }));
    render(
      <MemoryRouter>
        <AdminApp />
      </MemoryRouter>,
    );

    const search = await screen.findByRole("searchbox");
    fireEvent.change(search, { target: { value: "catalogo" } });
    expect(screen.getAllByRole("region")).toHaveLength(1);
    expect(screen.getByRole("region", { name: "Catálogo" })).toBeInTheDocument();

    fireEvent.change(search, { target: { value: "xyz" } });
    expect(screen.getByRole("status")).toHaveTextContent("Nenhuma seção encontrada");

    fireEvent.change(search, { target: { value: "" } });
    expect(screen.getByRole("region", { name: "Vendas" })).toBeInTheDocument();
  });

  it("navigatesBetweenSectionsWithinActiveWorld", async () => {
    stubApi(Response.json({ name: "open-commerce", currency: "BRL" }));

    render(
      <MemoryRouter initialEntries={["/store"]}>
        <AdminApp />
      </MemoryRouter>,
    );

    const nav = await screen.findByRole("navigation", { name: "Navegação do mundo Loja" });
    const stockLink = within(nav).getByRole("link", { name: /Estoque/i });

    fireEvent.click(stockLink);

    expect(await screen.findByRole("heading", { level: 2, name: "Estoque" })).toBeInTheDocument();
    expect(stockLink).toHaveAttribute("aria-current", "page");

    fireEvent.click(screen.getByRole("link", { name: /Voltar para Visão geral/i }));
    expect(await screen.findByRole("heading", { level: 2, name: "Loja" })).toBeInTheDocument();
  });

  it("adminOpensTheAuditPage", async () => {
    stubApiByPath({
      "GET /api/admin/audit": () => Response.json({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 }),
    });

    renderAt("/store/audit");

    expect(await screen.findByRole("heading", { level: 2, name: "Auditoria" })).toBeInTheDocument();
    expect(await screen.findByText("Nenhum registro encontrado.")).toBeInTheDocument();
  });

  it("userWithoutAuditModuleDoesNotSeeNorOpenTheAuditPage", async () => {
    const fetchStub = stubApiByPath({}, "MANAGER", ["ORDERS"]);

    renderAt("/store/audit");

    expect(await screen.findByRole("heading", { level: 2, name: "Loja" })).toBeInTheDocument();
    const nav = screen.getByRole("navigation", { name: "Navegação do mundo Loja" });
    expect(within(nav).queryByRole("link", { name: /Auditoria/i })).not.toBeInTheDocument();
    expect(
      fetchStub.mock.calls.some(([input]) => new URL((input as Request).url).pathname === "/api/admin/audit"),
    ).toBe(false);
  });

  it("opensAndClosesMobileDrawerWithButtonAndEscape", async () => {
    stubApi(Response.json({ name: "open-commerce", currency: "BRL" }));

    render(
      <MemoryRouter initialEntries={["/store"]}>
        <AdminApp />
      </MemoryRouter>,
    );

    const openButton = await screen.findByRole("button", { name: "Abrir menu" });
    expect(openButton).toHaveAttribute("aria-expanded", "false");

    fireEvent.click(openButton);
    expect(openButton).toHaveAttribute("aria-expanded", "true");
    expect(screen.getByRole("dialog", { name: "Menu de navegação" })).toBeInTheDocument();

    fireEvent.keyDown(window, { key: "Escape" });
    expect(screen.queryByRole("dialog", { name: "Menu de navegação" })).not.toBeInTheDocument();
    expect(openButton).toHaveAttribute("aria-expanded", "false");
  });

  it("operatorOpeningCouponsUrlLandsOnWorldOverview", async () => {
    stubApiByPath({}, "OPERATOR", ["ORDERS"]);

    renderAt("/store/coupons");

    expect(await screen.findByRole("heading", { level: 2, name: "Loja" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { level: 2, name: "Cupons" })).not.toBeInTheDocument();
  });

  it("categoriesRouteRequiresCatalogModule", async () => {
    stubApiByPath(
      { "GET /api/admin/categories": () => Response.json([]) },
      "OPERATOR",
      ["CATALOG"],
    );

    const { unmount } = renderAt("/store/categories");
    expect(await screen.findByRole("heading", { level: 2, name: "Categorias" })).toBeInTheDocument();
    unmount();

    const fetchStub = stubApiByPath({}, "OPERATOR", ["ORDERS"]);
    renderAt("/store/categories");
    expect(await screen.findByRole("heading", { level: 2, name: "Loja" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { level: 2, name: "Categorias" })).not.toBeInTheDocument();
    expect(
      fetchStub.mock.calls.some(([input]) => new URL((input as Request).url).pathname === "/api/admin/categories"),
    ).toBe(false);
  });

  it("productsRouteRequiresCatalogModule", async () => {
    stubApiByPath(
      {
        "GET /api/admin/categories": () => Response.json([]),
        "GET /api/admin/products": () => Response.json({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 }),
      },
      "OPERATOR",
      ["CATALOG"],
    );

    const { unmount } = renderAt("/store/products");
    expect(await screen.findByRole("heading", { level: 2, name: "Produtos" })).toBeInTheDocument();
    unmount();

    const fetchStub = stubApiByPath({}, "OPERATOR", ["ORDERS"]);
    renderAt("/store/products");
    expect(await screen.findByRole("heading", { level: 2, name: "Loja" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { level: 2, name: "Produtos" })).not.toBeInTheDocument();
    expect(
      fetchStub.mock.calls.some(([input]) => new URL((input as Request).url).pathname === "/api/admin/products"),
    ).toBe(false);
  });

  it("redirectsRouteRequiresContentModule", async () => {
    stubApiByPath(
      { "GET /api/admin/redirects": () => Response.json([]) },
      "OPERATOR",
      ["CONTENT"],
    );

    const { unmount } = renderAt("/store/redirects");
    expect(await screen.findByRole("heading", { level: 2, name: "Redirecionamentos 301" })).toBeInTheDocument();
    unmount();

    stubApiByPath({}, "OPERATOR", ["ORDERS"]);
    renderAt("/store/redirects");
    expect(await screen.findByRole("heading", { level: 2, name: "Loja" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { level: 2, name: "Redirecionamentos 301" })).not.toBeInTheDocument();
  });

  it("operatorNavigationShowsOnlyGrantedModules", async () => {
    stubApiByPath({}, "OPERATOR", ["ORDERS"]);

    renderAt("/store");

    const nav = await screen.findByRole("navigation", { name: "Navegação do mundo Loja" });
    expect(within(nav).getByRole("link", { name: /Pedidos/i })).toBeInTheDocument();
    expect(within(nav).queryByRole("link", { name: /Cupons/i })).not.toBeInTheDocument();
    expect(within(nav).queryByRole("link", { name: /Usuários/i })).not.toBeInTheDocument();
  });

  it("managerSeesGerenteLabelUsersAndGrantedModulesOnly", async () => {
    stubApiByPath({}, "MANAGER", ["CATALOG", "ORDERS"]);

    renderAt("/store");

    expect(await screen.findByText("Gerente")).toBeInTheDocument();
    const nav = screen.getByRole("navigation", { name: "Navegação do mundo Loja" });
    expect(within(nav).getByRole("link", { name: /Produtos/i })).toBeInTheDocument();
    expect(within(nav).getByRole("link", { name: /Pedidos/i })).toBeInTheDocument();
    expect(within(nav).getByRole("link", { name: /Usuários/i })).toBeInTheDocument();
    expect(within(nav).queryByRole("link", { name: /Cupons/i })).not.toBeInTheDocument();
  });

  it("usersRouteAllowsAdminAndManagerAndRedirectsOperator", async () => {
    stubApiByPath(
      { "GET /api/admin/users": () => Response.json({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 }) },
      "MANAGER",
      ["ORDERS"],
    );

    const { unmount } = renderAt("/store/users");
    expect(await screen.findByRole("heading", { level: 2, name: "Usuários" })).toBeInTheDocument();
    unmount();

    const operatorFetch = stubApiByPath({}, "OPERATOR", ["ORDERS"]);
    renderAt("/store/users");
    expect(await screen.findByRole("heading", { level: 2, name: "Loja" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { level: 2, name: "Usuários" })).not.toBeInTheDocument();
    expect(
      operatorFetch.mock.calls.some(([input]) => new URL((input as Request).url).pathname === "/api/admin/users"),
    ).toBe(false);
  });

  it("blocksProtectedRoutesInRouteGuardWhenNotAllowed", () => {
    render(
      <MemoryRouter initialEntries={["/secret"]}>
        <Routes>
          <Route element={<RouteGuard isAllowed={false} fallback={<p>Acesso negado</p>} />}>
            <Route path="/secret" element={<p>Área protegida</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );

    expect(screen.getByText("Acesso negado")).toBeInTheDocument();
    expect(screen.queryByText("Área protegida")).not.toBeInTheDocument();
  });
});
