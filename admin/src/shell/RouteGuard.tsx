import type { ReactNode } from "react";
import { Outlet } from "react-router";

export interface RouteGuardProps {
  /** Whether the current visitor may access the nested routes. */
  isAllowed?: boolean;
  /** Content rendered when access is denied (e.g. redirect to /login). */
  fallback?: ReactNode;
}

/**
 * Extension point for admin authentication (F1-1) and mandatory 2FA (F1-3).
 * In F1-4 this guard passes through so the shell ships without fake auth;
 * F1-1 plugs real session verification here without restructuring routes.
 */
export function RouteGuard({ isAllowed = true, fallback = null }: RouteGuardProps) {
  if (!isAllowed) {
    return <>{fallback}</>;
  }
  return <Outlet />;
}
