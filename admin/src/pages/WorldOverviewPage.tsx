import { ChevronRight, Search } from "lucide-react";
import { useState } from "react";
import { Link } from "react-router";
import { NAV_ICONS } from "../shell/navIcons";
import type { WorldDefinition } from "../worlds/worlds";
import { getAllWorldItems, getWorldItemPath } from "../worlds/worlds";
import storefront from "./storefront.svg";

function normalize(value: string) {
  return value.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase().trim();
}

export function WorldOverviewPage({ world }: { world: WorldDefinition }) {
  const [query, setQuery] = useState("");
  const term = normalize(query);
  const allSoon = getAllWorldItems(world).every((item) => !item.segment || item.status === "soon");
  const sections = world.navSections
    .map(({ id, label, items }) => ({
      id,
      label,
      items: items.filter(
        (item) =>
          item.segment &&
          (normalize(label).includes(term) || normalize(item.label).includes(term)),
      ),
    }))
    .filter((section) => section.items.length);

  return (
    <div className="space-y-2 sm:space-y-5">
      <div className="relative isolate overflow-hidden rounded-[10px] bg-[var(--accent)] p-4 text-[var(--surface-card)] sm:px-8 sm:py-6">
        {world.id === "store" && (
          <img
            src={storefront}
            alt=""
            className="absolute right-2 top-0 -z-10 h-[50px] sm:right-3 w-2/5 object-contain object-right-bottom sm:h-full"
          />
        )}
        <div className="max-w-lg sm:w-3/5">
          <h2 className="mb-3 text-2xl font-semibold leading-[1.2] tracking-[-0.02em] sm:mb-1 sm:text-[1.75rem]">{world.label}</h2>
          <p className="text-sm leading-normal">
            {allSoon
              ? world.id === "store"
                ? "As seções da loja ainda estão em preparação."
                : "As seções do Mercado Livre ainda estão em preparação."
              : world.description}
          </p>
        </div>
        <label className="mt-3 flex min-h-11 max-w-[26.25rem] sm:mt-4 items-center gap-3 rounded-md bg-[var(--surface-card)] px-3.5 text-[var(--ink-primary)] focus-within:outline-2 focus-within:outline-offset-4 focus-within:outline-[var(--surface-card)] sm:w-3/5">
          <Search size={18} className="shrink-0 text-[var(--ink-secondary)]" aria-hidden="true" />
          <input
            type="search"
            aria-label="Buscar seções"
            placeholder="Buscar seções"
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            className="min-w-0 flex-1 text-base outline-none placeholder:text-[var(--ink-muted)] sm:text-sm"
          />
        </label>
      </div>

      {sections.length ? (
        <div className="@container divide-y divide-[var(--border-hairline)]">
          {sections.map(({ id, label, items }) => (
            <section
              key={id}
              aria-labelledby={id}
              className="grid gap-1 pt-4 pb-2.5 sm:gap-2 sm:py-5 @2xl:grid-cols-[min(17%,11rem)_minmax(0,1fr)] @2xl:items-center"
            >
              <h3 id={id} className="text-[1.0625rem] font-semibold leading-tight tracking-[-0.01em]">
                {label}
              </h3>
              <ul className="grid sm:grid-cols-3">
                {items.map((item) => {
                  const Icon = NAV_ICONS[item.icon];
                  return (
                    <li key={item.id}>
                      <Link
                        to={getWorldItemPath(world, item)}
                        className="flex min-h-11 items-center gap-2.5 rounded-md py-2 text-[0.9375rem] leading-[1.4] font-medium underline-offset-4 hover:underline sm:min-h-12 transition-colors hover:bg-[var(--accent-soft)] hover:text-[var(--accent)] focus-visible:outline-2 focus-visible:outline-[var(--accent)] sm:px-3"
                      >
                        <Icon size={19} className="shrink-0 text-[var(--accent)]" aria-hidden="true" />
                        <span className="wrap-anywhere">{item.label}</span>
                        {!allSoon && item.status === "soon" && (
                          <span className="text-xs text-[var(--ink-tertiary)]">Em breve</span>
                        )}
                        <ChevronRight size={16} className="ms-auto shrink-0 text-[var(--ink-muted)] sm:hidden" aria-hidden="true" />
                      </Link>
                    </li>
                  );
                })}
              </ul>
            </section>
          ))}
        </div>
      ) : (
        <p role="status" className="py-6 text-[var(--ink-secondary)]">
          Nenhuma seção encontrada. Tente outro termo ou limpe a busca.
        </p>
      )}
    </div>
  );
}
