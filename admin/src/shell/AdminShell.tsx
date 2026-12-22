import { Menu, PanelLeftClose, PanelLeftOpen, X } from "lucide-react";
import type { ReactNode } from "react";
import { useEffect, useRef, useState } from "react";
import { NavLink, Outlet, useMatch, useNavigate } from "react-router";
import type { WorldDefinition } from "../worlds/worlds";
import { getWorldItemPath } from "../worlds/worlds";
import { NAV_ICONS } from "./navIcons";
import { WorldSelector } from "./WorldSelector";

export interface AdminShellProps {
  storeName: string;
  currency: string;
  worlds: readonly WorldDefinition[];
  activeWorld: WorldDefinition;
  /** Reserved slot for signed-in user menu and logout (F1-1). */
  userSlot?: ReactNode;
}

export function AdminShell({
  storeName,
  currency,
  worlds,
  activeWorld,
  userSlot,
}: AdminShellProps) {
  const navigate = useNavigate();
  const menuButtonRef = useRef<HTMLButtonElement>(null);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const overview = useMatch(activeWorld.basePath);
  const [menuPreference, setMenuPreference] = useState<boolean>();
  const collapsed = menuPreference ?? Boolean(overview);

  useEffect(() => {
    if (!drawerOpen) return;
    const trigger = menuButtonRef.current;

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        setDrawerOpen(false);
      }
    }

    function closeOnDesktop() {
      if (window.innerWidth >= 1024) {
        setDrawerOpen(false);
      }
    }

    window.addEventListener("keydown", handleKeyDown);
    window.addEventListener("resize", closeOnDesktop);
    return () => {
      window.removeEventListener("keydown", handleKeyDown);
      window.removeEventListener("resize", closeOnDesktop);
      trigger?.focus();
    };
  }, [drawerOpen]);

  function handleSelectWorld(world: WorldDefinition) {
    if (!world.enabled) return;
    setDrawerOpen(false);
    navigate(world.basePath);
  }

  function renderSidebarContent(isCollapsed: boolean, isMobile: boolean) {
    return (
      <div className="flex h-full min-h-0 flex-col bg-[var(--surface-nav)]">
        {isMobile && (
          <div className="flex items-center justify-between border-b border-[var(--border-hairline)] px-4 py-3">
            <span className="text-[13px] font-semibold tracking-tight text-[var(--ink-primary)]">
              Menu
            </span>
            <button
              type="button"
              autoFocus
              aria-label="Fechar menu"
              onClick={() => setDrawerOpen(false)}
              className="inline-flex h-10 w-10 items-center justify-center rounded-lg text-[var(--ink-secondary)] transition-colors hover:bg-[var(--surface-subtle)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]"
            >
              <X className="h-4 w-4" aria-hidden="true" />
            </button>
          </div>
        )}

        <div className="border-b border-[var(--border-hairline)] p-3">
          <WorldSelector
            worlds={worlds}
            activeWorldId={activeWorld.id}
            collapsed={isCollapsed}
            onSelectWorld={handleSelectWorld}
          />
        </div>

        <nav
          aria-label={`Navegação do mundo ${activeWorld.label}`}
          className={[
            "flex-1 overflow-y-auto overscroll-contain py-3",
            isCollapsed ? "px-2" : "px-3",
          ].join(" ")}
        >
          <div className={isCollapsed ? "flex flex-col gap-3" : "flex flex-col gap-4"}>
            {activeWorld.navSections.map((section, sectionIndex) => (
              <div key={section.id} className="flex flex-col gap-0.5">
                {section.id !== "main" &&
                  (isCollapsed ? (
                    sectionIndex > 0 && (
                      <div
                        aria-hidden="true"
                        className="mx-2 my-1 h-px bg-[var(--border-hairline)]"
                      />
                    )
                  ) : (
                    <span className="px-2.5 pb-1 text-xs font-semibold text-[var(--ink-tertiary)]">
                      {section.label}
                    </span>
                  ))}

                {section.items.map((item) => {
                  const Icon = NAV_ICONS[item.icon];
                  const to = getWorldItemPath(activeWorld, item);

                  return (
                    <NavLink
                      key={item.id}
                      to={to}
                      end={item.segment === ""}
                      title={isCollapsed ? item.label : undefined}
                      aria-label={isCollapsed ? item.label : undefined}
                      onClick={() => setDrawerOpen(false)}
                      className={({ isActive }) =>
                        [
                          "flex items-center rounded-md text-sm transition-colors duration-150",
                          "focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]",
                          isCollapsed
                            ? "mx-auto h-10 w-10 justify-center"
                            : "min-h-11 gap-2 lg:min-h-9 px-2.5 py-1.5",
                          isActive
                            ? "bg-[var(--accent)] font-semibold text-[var(--surface-card)]"
                            : "font-normal text-[var(--ink-secondary)] hover:bg-[var(--surface-subtle)] hover:text-[var(--ink-primary)]",
                        ].join(" ")
                      }
                    >
                      <Icon className="size-[17px] shrink-0" aria-hidden="true" />
                      {!isCollapsed && <span>{item.label}</span>}
                    </NavLink>
                  );
                })}
              </div>
            ))}
          </div>
        </nav>
      </div>
    );
  }

  return (
    <div
      data-world={activeWorld.id}
      className="flex min-h-screen bg-[var(--surface-canvas)] text-[var(--ink-primary)]"
    >
      {/* Desktop persistent collapsible sidebar */}
      <aside
        id="admin-desktop-sidebar"
        className={[
          "sticky top-0 z-30 hidden h-dvh shrink-0 border-r border-[var(--border-hairline)] lg:flex lg:flex-col",
          collapsed ? "w-[68px]" : "w-[248px]",
        ].join(" ")}
      >
        {renderSidebarContent(collapsed, false)}
      </aside>

      {/* Mobile slide-over drawer */}
      {drawerOpen && (
        <div
          className="fixed inset-0 z-40 lg:hidden"
          role="dialog"
          aria-modal="true"
          aria-label="Menu de navegação"
        >
          <div
            className="fixed inset-0 bg-slate-900/20 backdrop-blur-[1px]"
            aria-hidden="true"
            onClick={() => setDrawerOpen(false)}
          />
          <aside
            id="admin-sidebar"
            className="fixed inset-y-0 left-0 z-50 flex w-[276px] max-w-[85vw] flex-col border-r border-[var(--border-hairline)] shadow-xl"
          >
            {renderSidebarContent(false, true)}
          </aside>
        </div>
      )}

      {/* Main workspace column */}
      <div inert={drawerOpen} className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-20 flex h-14 shrink-0 items-center justify-between gap-3 border-b border-[var(--border-hairline)] bg-[var(--surface-card)]/90 px-4 backdrop-blur-sm sm:px-6">
          <div className="flex min-w-0 items-center gap-2">
            {/* Mobile menu toggle */}
            <button
              type="button"
              ref={menuButtonRef}
              aria-label="Abrir menu"
              aria-expanded={drawerOpen}
              aria-controls="admin-sidebar"
              onClick={() => setDrawerOpen(true)}
              className="inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-lg text-[var(--ink-secondary)] transition-colors hover:bg-[var(--surface-subtle)] hover:text-[var(--ink-primary)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)] lg:hidden"
            >
              <Menu className="h-5 w-5" aria-hidden="true" />
            </button>

            {/* Desktop sidebar collapse toggle */}
            <button
              type="button"
              aria-label={collapsed ? "Expandir menu" : "Recolher menu"}
              aria-expanded={!collapsed}
              aria-controls="admin-desktop-sidebar"
              onClick={() => setMenuPreference(!collapsed)}
              className="hidden h-9 w-9 shrink-0 items-center justify-center rounded-lg text-[var(--ink-tertiary)] transition-colors hover:bg-[var(--surface-subtle)] hover:text-[var(--ink-primary)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)] lg:inline-flex"
            >
              {collapsed ? (
                <PanelLeftOpen className="h-[18px] w-[18px]" aria-hidden="true" />
              ) : (
                <PanelLeftClose className="h-[18px] w-[18px]" aria-hidden="true" />
              )}
            </button>

            <span
              aria-hidden="true"
              className="hidden h-4 w-px bg-[var(--border-hairline)] lg:block"
            />

            <h1 className="truncate text-base font-semibold tracking-tight text-[var(--ink-primary)]">
              {storeName}
            </h1>
          </div>

          <div className="flex shrink-0 items-center gap-2.5 text-sm">
            <span className="hidden text-[var(--ink-tertiary)] sm:inline">Moeda da loja</span>
            <span className="font-semibold">{currency}</span>
            {userSlot}
          </div>
        </header>

        <main className="flex-1 px-4 py-4 sm:px-8 sm:py-8">
          <div className="mx-auto w-full max-w-5xl">
            <Outlet />
          </div>
        </main>
      </div>
    </div>
  );
}
