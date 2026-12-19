import { createApiClient } from "@open-commerce/api-client";

// Created on demand: openapi-fetch captures `fetch` when the client is created.
export function getApi(options?: { fetch?: typeof fetch }) {
  return createApiClient(window.location.origin, options);
}
