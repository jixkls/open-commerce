import { useCallback, useEffect, useState } from "react";
import { getApi } from "../lib/api";

export type StoreMetaState =
  | { status: "loading" }
  | { status: "error"; reload: () => void }
  | { status: "ready"; name: string; currency: string };

type InternalState =
  | { status: "loading" }
  | { status: "error" }
  | { status: "ready"; name: string; currency: string };

export function useStoreMeta(): StoreMetaState {
  const [state, setState] = useState<InternalState>({ status: "loading" });
  const [attempt, setAttempt] = useState(0);

  const reload = useCallback(() => {
    setState({ status: "loading" });
    setAttempt((current) => current + 1);
  }, []);

  useEffect(() => {
    let cancelled = false;

    getApi()
      .GET("/api/store/meta")
      .then(({ data }) => {
        if (cancelled) return;
        if (data) {
          setState({ status: "ready", name: data.name, currency: data.currency });
        } else {
          setState({ status: "error" });
        }
      })
      .catch(() => {
        if (!cancelled) setState({ status: "error" });
      });

    return () => {
      cancelled = true;
    };
  }, [attempt]);

  if (state.status === "error") {
    return { status: "error", reload };
  }

  return state;
}
