import createClient from "openapi-fetch";
import type { components, paths } from "./schema";

export type { components, paths };

export interface ApiClientOptions {
  fetch?: typeof fetch;
}

function assertAbsoluteUrl(baseUrl: string): void {
  if (!URL.canParse(baseUrl)) {
    throw new Error(
      `createApiClient: baseUrl must be an absolute URL (e.g. "http://localhost:8080"), received "${baseUrl}"`,
    );
  }
}

export function createApiClient(baseUrl: string, options?: ApiClientOptions) {
  assertAbsoluteUrl(baseUrl);
  return createClient<paths>({ baseUrl, fetch: options?.fetch });
}
