import type { ComponentType } from "react";
import { BrowserRouter, Navigate, Route, Routes, useLocation } from "react-router";
import { AuthProvider, useAuth } from "./auth/AuthProvider";
import { useStoreMeta } from "./hooks/useStoreMeta";
import { safeReturnPath } from "./lib/safeReturnPath";
import { AdminUsersPage } from "./pages/AdminUsersPage";
import { AuditLogPage } from "./pages/AuditLogPage";
import { CategoriesPage } from "./pages/CategoriesPage";
import { LoginPage } from "./pages/LoginPage";
import { ProductsPage } from "./pages/ProductsPage";
import { RedirectsPage } from "./pages/RedirectsPage";
import { SectionPlaceholderPage } from "./pages/SectionPlaceholderPage";
import { SentEmailsPage } from "./pages/emails/SentEmailsPage";
import { TwoFactorSetupPage } from "./pages/TwoFactorSetupPage";
import { TwoFactorVerifyPage } from "./pages/TwoFactorVerifyPage";
import { WorldOverviewPage } from "./pages/WorldOverviewPage";
import { AdminShell } from "./shell/AdminShell";
import { RouteGuard } from "./shell/RouteGuard";
import { UserMenu } from "./shell/UserMenu";
import { DEFAULT_WORLDS, filterWorldForUser, getAllWorldItems, getDefaultWorld } from "./worlds/worlds";
import type { WorldDefinition, WorldId, WorldNavItem } from "./worlds/worlds";

const SECTION_PAGES: Partial<Record<`${WorldId}:${string}`, ComponentType>> = {
  "store:audit": AuditLogPage,
  "store:categories": CategoriesPage,
  "store:emails": SentEmailsPage,
  "store:products": ProductsPage,
  "store:redirects": RedirectsPage,
  "store:users": AdminUsersPage,
};

function sectionElement(world: WorldDefinition, item: WorldNavItem) {
  const Page = SECTION_PAGES[`${world.id}:${item.id}`];
  return Page ? <Page /> : <SectionPlaceholderPage world={world} item={item} />;
}

export interface AdminAppProps {
  worlds?: readonly WorldDefinition[];
}

export function AdminApp(props: AdminAppProps) {
  return (
    <AuthProvider>
      <AdminRoutes {...props} />
    </AuthProvider>
  );
}

function unauthenticatedRedirect(status: "anonymous" | "two_factor_enrollment" | "two_factor_verification"): string {
  if (status === "two_factor_enrollment") return "/2fa/setup";
  if (status === "two_factor_verification") return "/2fa/verify";
  return "/login";
}

function AdminRoutes({ worlds = DEFAULT_WORLDS }: AdminAppProps) {
  const state = useStoreMeta();
  const { state: authState, reload: reloadAuth } = useAuth();
  const location = useLocation();

  if (state.status === "loading" || authState.status === "loading") {
    return (
      <main className="flex min-h-screen items-center justify-center bg-[var(--surface-canvas)] p-6 text-sm text-[var(--ink-secondary)]">
        <p>Carregando…</p>
      </main>
    );
  }

  if (state.status === "error" || authState.status === "error") {
    return (
      <main className="flex min-h-screen flex-col items-start justify-center gap-3 bg-[var(--surface-canvas)] p-6 sm:items-center">
        <p role="alert" className="text-sm font-medium text-red-700">
          Não foi possível carregar a loja.
        </p>
        <button
          type="button"
          onClick={() => {
            if (state.status === "error") state.reload();
            if (authState.status === "error") reloadAuth();
          }}
          className="inline-flex min-h-10 items-center rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3.5 py-2 text-[13px] font-medium text-[var(--ink-primary)] transition-colors hover:bg-[var(--surface-subtle)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]"
        >
          Tentar novamente
        </button>
      </main>
    );
  }

  const visibleWorlds =
    authState.status === "authenticated"
      ? worlds.map((world) => filterWorldForUser(world, authState.user))
      : worlds;
  const defaultWorld = getDefaultWorld(visibleWorlds);
  const enabledWorlds = visibleWorlds.filter((world) => world.enabled);
  const returnTo = safeReturnPath((location.state as { from?: unknown } | null)?.from);

  return (
    <Routes>
      <Route
        path="/login"
        element={
          authState.status === "authenticated" ? (
            <Navigate to={returnTo} replace />
          ) : authState.status === "two_factor_enrollment" ? (
            <Navigate to="/2fa/setup" replace state={location.state} />
          ) : authState.status === "two_factor_verification" ? (
            <Navigate to="/2fa/verify" replace state={location.state} />
          ) : (
            <LoginPage storeName={state.name} />
          )
        }
      />
      <Route
        path="/2fa/setup"
        element={
          authState.status === "two_factor_enrollment" ? (
            <TwoFactorSetupPage storeName={state.name} />
          ) : authState.status === "authenticated" ? (
            <Navigate to={returnTo} replace />
          ) : authState.status === "two_factor_verification" ? (
            <Navigate to="/2fa/verify" replace state={location.state} />
          ) : (
            <Navigate to="/login" replace state={location.state} />
          )
        }
      />
      <Route
        path="/2fa/verify"
        element={
          authState.status === "two_factor_verification" ? (
            <TwoFactorVerifyPage storeName={state.name} />
          ) : authState.status === "authenticated" ? (
            <Navigate to={returnTo} replace />
          ) : authState.status === "two_factor_enrollment" ? (
            <Navigate to="/2fa/setup" replace state={location.state} />
          ) : (
            <Navigate to="/login" replace state={location.state} />
          )
        }
      />
      <Route
        element={
          <RouteGuard
            isAllowed={authState.status === "authenticated"}
            fallback={
              <Navigate
                to={unauthenticatedRedirect(
                  authState.status === "authenticated" ? "anonymous" : authState.status,
                )}
                replace
                state={{ from: location.pathname + location.search }}
              />
            }
          />
        }
      >
        <Route index element={<Navigate to={defaultWorld.basePath} replace />} />

        {enabledWorlds.map((world) => (
          <Route
            key={world.id}
            path={world.basePath}
            element={
              <AdminShell
                storeName={state.name}
                currency={state.currency}
                worlds={visibleWorlds}
                activeWorld={world}
                userSlot={<UserMenu />}
              />
            }
          >
            <Route index element={<WorldOverviewPage world={world} />} />
            {getAllWorldItems(world)
              .filter((item) => item.segment !== "")
              .map((item) => (
                <Route
                  key={item.id}
                  path={item.segment}
                  element={sectionElement(world, item)}
                />
              ))}
          </Route>
        ))}

        <Route path="*" element={<Navigate to={defaultWorld.basePath} replace />} />
      </Route>
    </Routes>
  );
}

export default function App() {
  return (
    <BrowserRouter>
      <AdminApp />
    </BrowserRouter>
  );
}
