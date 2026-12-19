import { useEffect, useState } from "react";
import { getApi } from "./lib/api";

type State = { status: "loading" } | { status: "error" } | { status: "ready"; name: string };

export default function App() {
  const [state, setState] = useState<State>({ status: "loading" });

  useEffect(() => {
    let cancelled = false;
    getApi()
      .GET("/api/store/meta")
      .then(({ data }) => {
        if (!cancelled) setState(data ? { status: "ready", name: data.name } : { status: "error" });
      })
      .catch(() => {
        if (!cancelled) setState({ status: "error" });
      });
    return () => {
      cancelled = true;
    };
  }, []);

  return (
    <main className="p-6">
      {state.status === "loading" && <p>Carregando…</p>}
      {state.status === "error" && <p role="alert">Não foi possível carregar a loja.</p>}
      {state.status === "ready" && <h1 className="text-2xl font-bold">{state.name}</h1>}
    </main>
  );
}
