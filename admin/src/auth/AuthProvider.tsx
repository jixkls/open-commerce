import { createContext, useCallback, useContext, useEffect, useState } from "react";
import type { ReactNode } from "react";
import { getApi, SESSION_EXPIRED_EVENT } from "../lib/api";
import type { AdminUser } from "./roles";

export type AuthState =
  | { status: "loading" }
  | { status: "error" }
  | { status: "anonymous" }
  | { status: "two_factor_enrollment"; email: string }
  | { status: "two_factor_verification"; email: string }
  | { status: "authenticated"; user: AdminUser };

export type LoginResult =
  | "ok"
  | "enrollment_required"
  | "verification_required"
  | "invalid"
  | "failed"
  | { status: "locked"; retryAfterSeconds: number | undefined };

export type TwoFactorSetupData = {
  secret: string;
  otpauthUri: string;
  issuer: string;
  accountEmail: string;
};

export type TwoFactorSetupResult =
  | { status: "ok"; setup: TwoFactorSetupData }
  | { status: "failed" };

export type TwoFactorEnrollResult =
  | { status: "ok"; user: AdminUser; recoveryCodes: string[] }
  | { status: "invalid" }
  | { status: "setup_required" }
  | { status: "failed" };

export type TwoFactorVerifyResult =
  | "ok"
  | "invalid"
  | "failed"
  | { status: "locked"; retryAfterSeconds: number | undefined };

export interface AuthContextValue {
  state: AuthState;
  reload(): void;
  login(email: string, password: string): Promise<LoginResult>;
  startTwoFactorSetup(): Promise<TwoFactorSetupResult>;
  enrollTwoFactor(code: string): Promise<TwoFactorEnrollResult>;
  completeEnrollment(user: AdminUser): void;
  verifyTwoFactor(code: string): Promise<TwoFactorVerifyResult>;
  logout(): Promise<void>;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

function parseRetryAfter(response: Response): number | undefined {
  const seconds = Number(response.headers.get("Retry-After"));
  return seconds > 0 ? seconds : undefined;
}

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
        } else if (data.status === "AUTHENTICATED" && data.user) {
          setState({ status: "authenticated", user: data.user });
        } else if (data.status === "TWO_FACTOR_ENROLLMENT_REQUIRED") {
          setState({ status: "two_factor_enrollment", email: data.pendingEmail ?? "" });
        } else if (data.status === "TWO_FACTOR_VERIFICATION_REQUIRED") {
          setState({ status: "two_factor_verification", email: data.pendingEmail ?? "" });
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
        if (data.status === "AUTHENTICATED" && data.user) {
          setState({ status: "authenticated", user: data.user });
          return "ok";
        }
        if (data.status === "TWO_FACTOR_ENROLLMENT_REQUIRED") {
          setState({ status: "two_factor_enrollment", email: data.pendingEmail ?? email });
          return "enrollment_required";
        }
        if (data.status === "TWO_FACTOR_VERIFICATION_REQUIRED") {
          setState({ status: "two_factor_verification", email: data.pendingEmail ?? email });
          return "verification_required";
        }
        return "failed";
      }
      if (response.status === 429) {
        return { status: "locked", retryAfterSeconds: parseRetryAfter(response) };
      }
      return response.status === 401 ? "invalid" : "failed";
    } catch {
      return "failed";
    }
  }, []);

  const startTwoFactorSetup = useCallback(async (): Promise<TwoFactorSetupResult> => {
    try {
      const { data } = await getApi().POST("/api/admin/auth/2fa/setup");
      if (!data) return { status: "failed" };
      return { status: "ok", setup: data };
    } catch {
      return { status: "failed" };
    }
  }, []);

  const enrollTwoFactor = useCallback(async (code: string): Promise<TwoFactorEnrollResult> => {
    try {
      const { data, error, response } = await getApi().POST("/api/admin/auth/2fa/enroll", {
        body: { code },
      });
      if (data) {
        return { status: "ok", user: data.user, recoveryCodes: data.recoveryCodes };
      }
      if (response.status === 422) {
        const type = (error as { type?: string } | undefined)?.type ?? "";
        if (type.endsWith("/two-factor-setup-required")) {
          return { status: "setup_required" };
        }
        return { status: "invalid" };
      }
      return { status: "failed" };
    } catch {
      return { status: "failed" };
    }
  }, []);

  const completeEnrollment = useCallback((user: AdminUser) => {
    setState({ status: "authenticated", user });
  }, []);

  const verifyTwoFactor = useCallback(async (code: string): Promise<TwoFactorVerifyResult> => {
    try {
      const { data, response } = await getApi().POST("/api/admin/auth/2fa/verify", {
        body: { code },
      });
      if (data) {
        setState({ status: "authenticated", user: data });
        return "ok";
      }
      if (response.status === 429) {
        return { status: "locked", retryAfterSeconds: parseRetryAfter(response) };
      }
      return response.status === 422 ? "invalid" : "failed";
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

  return (
    <AuthContext
      value={{
        state,
        reload,
        login,
        startTwoFactorSetup,
        enrollTwoFactor,
        completeEnrollment,
        verifyTwoFactor,
        logout,
      }}
    >
      {children}
    </AuthContext>
  );
}

// eslint-disable-next-line react-refresh/only-export-components
export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) throw new Error("useAuth must be used within an AuthProvider");
  return context;
}
