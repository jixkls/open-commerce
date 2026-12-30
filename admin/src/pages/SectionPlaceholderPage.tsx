import { ArrowLeft } from "lucide-react";
import { Link } from "react-router";
import { NAV_ICONS } from "../shell/navIcons";
import type { WorldDefinition, WorldNavItem } from "../worlds/worlds";

export interface SectionPlaceholderPageProps {
  world: WorldDefinition;
  item: WorldNavItem;
}

export function SectionPlaceholderPage({ world, item }: SectionPlaceholderPageProps) {
  const Icon = NAV_ICONS[item.icon];

  return (
    <div className="flex max-w-xl flex-col gap-5 rounded-xl bg-[var(--surface-card)] p-6 border border-[var(--border-hairline)] sm:p-8">
      <div className="flex items-center gap-3">
        <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-[var(--accent-soft)] text-[var(--accent)]">
          <Icon className="h-5 w-5" aria-hidden="true" />
        </span>
        <div className="flex flex-col">
          <span className="text-[12px] font-medium text-[var(--ink-tertiary)]">
            {world.label}
          </span>
          <h2 className="text-xl font-semibold tracking-tight text-[var(--ink-primary)]">
            {item.label}
          </h2>
        </div>
      </div>

      <p className="text-sm leading-relaxed text-[var(--ink-secondary)]">
        Esta seção ainda não está disponível em {world.label}.
      </p>

      <div>
        <Link
          to={world.basePath}
          className="inline-flex min-h-11 items-center gap-2 rounded-lg border border-[var(--border-strong)] bg-[var(--surface-card)] px-3.5 py-2 text-sm font-medium text-[var(--accent)] transition-colors hover:bg-[var(--surface-subtle)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--ink-primary)]"
        >
          <ArrowLeft className="h-4 w-4" aria-hidden="true" />
          Voltar para Visão geral
        </Link>
      </div>
    </div>
  );
}
