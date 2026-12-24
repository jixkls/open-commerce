import { createContext, useCallback, useContext, useEffect, useState } from "react";
import type { ReactNode } from "react";
import { getApi, SESSION_EXPIRED_EVENT } from "../lib/api";
import type { AdminUser } from "./roles";

export type AuthState =
  | { status: "loading" }
  | { status: "error" }
  | { status: "anonymous" }
  | { status: "authenticated"; user: AdminUser };

export type LoginResult =
  | "ok"
  | "invalid"
  | "failed"
  | { status: "locked"; retryAfterSeconds: number | undefined };

export interface AuthContextValue {
  state: AuthState;
  reload(): void;
  login(email: string, password: string): Promise<LoginResult>;
  logout(): Promise<void>;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState>({ status: "loading" });
  const [attempt, setAttempt] = useState(0);

  const reload = useCallback(() => {
    setState({ status: "loading" });
    setAttempt((current) => current + 1);
  }, []);

  useEffect(() => {
    let cancelled = false;

    getApi()
      .GET("/api/admin/auth/session")
      .then(({ data }) => {
        if (cancelled) return;
        if (!data) {
          setState({ status: "error" });
        } else if (data.user) {
          setState({ status: "authenticated", user: data.user });
        } else {
          setState({ status: "anonymous" });
        }
      })
      .catch(() => {
        if (!cancelled) setState({ status: "error" });
      });

    return () => {
      cancelled = true;
    };
  }, [attempt]);

  useEffect(() => {
    function handleSessionExpired() {
      setState({ status: "anonymous" });
    }

    window.addEventListener(SESSION_EXPIRED_EVENT, handleSessionExpired);
    return () => window.removeEventListener(SESSION_EXPIRED_EVENT, handleSessionExpired);
  }, []);

  const login = useCallback(async (email: string, password: string): Promise<LoginResult> => {
    try {
      const { data, response } = await getApi().POST("/api/admin/auth/login", {
        body: { email, password },
      });
      if (data) {
        setState({ status: "authenticated", user: data });
        return "ok";
      }
      if (response.status === 429) {
        const seconds = Number(response.headers.get("Retry-After"));
        return { status: "locked", retryAfterSeconds: seconds > 0 ? seconds : undefined };
      }
      return response.status === 401 ? "invalid" : "failed";
    } catch {
      return "failed";
    }
  }, []);

  const logout = useCallback(async () => {
    try {
      await getApi().POST("/api/admin/auth/logout");
    } catch {
      // The local session ends regardless of the API outcome.
    }
    setState({ status: "anonymous" });
  }, []);

  return <AuthContext value={{ state, reload, login, logout }}>{children}</AuthContext>;
}

// eslint-disable-next-line react-refresh/only-export-components
export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) throw new Error("useAuth must be used within an AuthProvider");
  return context;
}
