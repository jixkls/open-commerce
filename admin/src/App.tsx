import { BrowserRouter, Navigate, Route, Routes } from "react-router";
import { useStoreMeta } from "./hooks/useStoreMeta";
import { SectionPlaceholderPage } from "./pages/SectionPlaceholderPage";
import { SECTION_PAGES } from "./pages/sectionPages";
import { WorldOverviewPage } from "./pages/WorldOverviewPage";
import { AdminShell } from "./shell/AdminShell";
import { RouteGuard } from "./shell/RouteGuard";
import { DEFAULT_WORLDS, getAllWorldItems, getDefaultWorld } from "./worlds/worlds";
import type { WorldDefinition } from "./worlds/worlds";

export interface AdminAppProps {
  worlds?: readonly WorldDefinition[];
}

export function AdminApp({ worlds = DEFAULT_WORLDS }: AdminAppProps) {
  const state = useStoreMeta();

  if (state.status === "loading") {
    return (
      <main className="flex min-h-screen items-center justify-center bg-[var(--surface-canvas)] p-6 text-sm text-[var(--ink-secondary)]">
        <p>Carregando…</p>
      </main>
    );
  }

  if (state.status === "error") {
    return (
      <main className="flex min-h-screen flex-col items-start justify-center gap-3 bg-[var(--surface-canvas)] p-6 sm:items-center">
        <p role="alert" className="text-sm font-medium text-red-700">
          Não foi possível carregar a loja.
        </p>
        <button
          type="button"
          onClick={state.reload}
          className="inline-flex min-h-10 items-center rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3.5 py-2 text-[13px] font-medium text-[var(--ink-primary)] transition-colors hover:bg-[var(--surface-subtle)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]"
        >
          Tentar novamente
        </button>
      </main>
    );
  }

  const defaultWorld = getDefaultWorld(worlds);
  const enabledWorlds = worlds.filter((world) => world.enabled);

  return (
    <Routes>
      <Route element={<RouteGuard />}>
        <Route index element={<Navigate to={defaultWorld.basePath} replace />} />

        {enabledWorlds.map((world) => (
          <Route
            key={world.id}
            path={world.basePath}
            element={
              <AdminShell
                storeName={state.name}
                currency={state.currency}
                worlds={worlds}
                activeWorld={world}
              />
            }
          >
            <Route index element={<WorldOverviewPage world={world} />} />
            {getAllWorldItems(world)
              .filter((item) => item.segment !== "")
              .map((item) => {
                const SectionPage = SECTION_PAGES[`${world.id}:${item.id}`];
                return (
                  <Route
                    key={item.id}
                    path={item.segment}
                    element={
                      SectionPage ? <SectionPage /> : <SectionPlaceholderPage world={world} item={item} />
                    }
                  />
                );
              })}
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
