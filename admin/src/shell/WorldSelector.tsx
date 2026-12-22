import { Check, ChevronsUpDown, ShoppingCart, Store } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import type { WorldDefinition, WorldId } from "../worlds/worlds";

export interface WorldSelectorProps {
  worlds: readonly WorldDefinition[];
  activeWorldId: WorldId;
  collapsed?: boolean;
  onSelectWorld: (world: WorldDefinition) => void;
}

function getWorldAccent(worldId: WorldId) {
  if (worldId === "mercado-livre") {
    return {
      color: "var(--accent-ml)",
      soft: "var(--accent-ml-soft)",
      ring: "var(--accent-ml-ring)",
      Icon: ShoppingCart,
    };
  }
  return {
    color: "var(--accent-store)",
    soft: "var(--accent-store-soft)",
    ring: "var(--accent-store-ring)",
    Icon: Store,
  };
}

export function WorldSelector({
  worlds,
  activeWorldId,
  collapsed = false,
  onSelectWorld,
}: WorldSelectorProps) {
  const [open, setOpen] = useState(false);
  const containerRef = useRef<HTMLDivElement>(null);
  const triggerRef = useRef<HTMLButtonElement>(null);
  const activeWorld = worlds.find((world) => world.id === activeWorldId) ?? worlds[0];
  const activeAccent = getWorldAccent(activeWorld.id);
  const ActiveIcon = activeAccent.Icon;

  useEffect(() => {
    if (!open) return;

    function handlePointerDown(event: PointerEvent) {
      if (!containerRef.current?.contains(event.target as Node)) {
        setOpen(false);
      }
    }

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        event.stopPropagation();
        setOpen(false);
        triggerRef.current?.focus();
      }
    }

    document.addEventListener("pointerdown", handlePointerDown);
    document.addEventListener("keydown", handleKeyDown, true);
    return () => {
      document.removeEventListener("pointerdown", handlePointerDown);
      document.removeEventListener("keydown", handleKeyDown, true);
    };
  }, [open]);

  function handleSelect(world: WorldDefinition) {
    if (!world.enabled) return;
    setOpen(false);
    triggerRef.current?.focus();
    onSelectWorld(world);
  }

  return (
    <div ref={containerRef} className="relative">
      <button
        ref={triggerRef}
        type="button"
        aria-haspopup="menu"
        aria-expanded={open}
        aria-label="Canal de vendas"
        title={collapsed ? `Canal: ${activeWorld.label}` : undefined}
        onClick={() => setOpen((current) => !current)}
        className={[
          "flex items-center rounded-lg text-left transition-[background-color,box-shadow,transform] duration-150 ease-[cubic-bezier(0.23,1,0.32,1)]",
          "focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]",
          "active:scale-[0.985]",
          collapsed
            ? "mx-auto h-10 w-10 justify-center bg-[var(--surface-card)] border border-[var(--border-hairline)] hover:bg-[var(--surface-subtle)]"
            : "min-h-12 w-full justify-between gap-2.5 bg-[var(--surface-card)] px-2.5 py-2 border border-[var(--border-hairline)] hover:border-[var(--accent)]",
        ].join(" ")}
      >
        <span className="flex min-w-0 items-center gap-2.5">
          <span
            aria-hidden="true"
            className="flex h-7 w-7 shrink-0 items-center justify-center rounded-md"
            style={{
              backgroundColor: activeAccent.soft,
              color: activeAccent.color,
              boxShadow: `0 0 0 1px ${activeAccent.ring}`,
            }}
          >
            <ActiveIcon className="h-4 w-4" />
          </span>

          {!collapsed && (
            <span className="flex min-w-0 flex-col">
              <span className="truncate text-sm font-semibold leading-tight text-[var(--ink-primary)]">
                {activeWorld.label}
              </span>
              <span className="text-xs leading-tight text-[var(--ink-tertiary)]">
                {activeWorld.subtitle}
              </span>
            </span>
          )}
        </span>

        {!collapsed && (
          <ChevronsUpDown
            className="h-4 w-4 shrink-0 text-[var(--ink-muted)]"
            aria-hidden="true"
          />
        )}
      </button>

      {open && (
        <div
          role="menu"
          aria-label="Seletor de mundo"
          style={{ transformOrigin: "top left" }}
          className={[
            "absolute z-50 mt-1.5 rounded-xl bg-[var(--surface-card)] p-1.5 shadow-[var(--shadow-popover)]",
            collapsed ? "left-0 w-64" : "inset-x-0",
          ].join(" ")}
        >
          <div className="px-2.5 py-1.5 text-xs font-medium text-[var(--ink-tertiary)]">
            Canais de venda
          </div>
          <div className="flex flex-col gap-0.5">
            {worlds.map((world) => {
              const isActive = world.id === activeWorldId;
              const accent = getWorldAccent(world.id);
              const Icon = accent.Icon;

              return (
                <button
                  key={world.id}
                  type="button"
                  role="menuitemradio"
                  aria-checked={isActive}
                  disabled={!world.enabled}
                  onClick={() => handleSelect(world)}
                  className={[
                    "flex min-h-11 w-full items-center justify-between gap-2 rounded-lg px-2 py-2 text-left transition-colors duration-150",
                    "focus-visible:outline-2 focus-visible:outline-offset-[-2px] focus-visible:outline-[var(--ink-primary)]",
                    world.enabled
                      ? isActive
                        ? "bg-[var(--surface-subtle)] text-[var(--ink-primary)]"
                        : "cursor-pointer text-[var(--ink-secondary)] hover:bg-[var(--surface-subtle)] hover:text-[var(--ink-primary)]"
                      : "cursor-not-allowed text-[var(--ink-muted)]",
                  ].join(" ")}
                >
                  <span className="flex min-w-0 items-center gap-2.5">
                    <span
                      aria-hidden="true"
                      className="flex h-7 w-7 shrink-0 items-center justify-center rounded-md"
                      style={
                        world.enabled
                          ? {
                              backgroundColor: accent.soft,
                              color: accent.color,
                              boxShadow: `0 0 0 1px ${accent.ring}`,
                            }
                          : {
                              backgroundColor: "var(--surface-subtle)",
                              color: "var(--ink-muted)",
                            }
                      }
                    >
                      <Icon className="h-3.5 w-3.5" />
                    </span>
                    <span className="flex min-w-0 flex-col">
                      <span className="text-sm font-medium leading-tight">
                        {world.label}
                      </span>
                      <span className="text-xs leading-tight text-[var(--ink-tertiary)]">
                        {world.badge ?? world.subtitle}
                      </span>
                    </span>
                  </span>

                  {isActive && (
                    <Check
                      className="h-4 w-4 shrink-0"
                      style={{ color: accent.color }}
                      aria-hidden="true"
                    />
                  )}
                </button>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
}
