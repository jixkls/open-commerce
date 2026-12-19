import type { Page, Response } from "@playwright/test";

export interface ApiResponses {
  /** Every browser response whose URL path starts with /api. */
  all: Response[];
  /** Responses with status >= 500, formatted as "METHOD URL -> STATUS". */
  serverErrors: () => string[];
  /** Status codes seen for the given path. */
  statusesOf: (path: string) => number[];
}

export function collectApiResponses(page: Page): ApiResponses {
  const all: Response[] = [];
  page.on("response", (response) => {
    if (new URL(response.url()).pathname.startsWith("/api")) all.push(response);
  });
  return {
    all,
    serverErrors: () =>
      all
        .filter((response) => response.status() >= 500)
        .map((response) => `${response.request().method()} ${response.url()} -> ${response.status()}`),
    statusesOf: (path) =>
      all.filter((response) => new URL(response.url()).pathname === path).map((response) => response.status()),
  };
}
