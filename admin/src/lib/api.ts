import { createApiClient } from "@open-commerce/api-client";

export const SESSION_EXPIRED_EVENT = "oc:session-expired";

const ADMIN_PATH_PREFIX = "/api/admin/";
const LOGIN_PATH = "/api/admin/auth/login";

function readCookie(name: string): string | undefined {
  const prefix = `${name}=`;
  const entry = document.cookie.split("; ").find((cookie) => cookie.startsWith(prefix));
  return entry ? decodeURIComponent(entry.slice(prefix.length)) : undefined;
}

// Created on demand: openapi-fetch captures `fetch` when the client is created.
export function getApi(options?: { fetch?: typeof fetch }) {
  const api = createApiClient(window.location.origin, options);
  api.use({
    onRequest({ request }) {
      if (request.method !== "GET" && request.method !== "HEAD") {
        const csrfToken = readCookie("XSRF-TOKEN");
        if (csrfToken) request.headers.set("X-XSRF-TOKEN", csrfToken);
      }
      return request;
    },
    onResponse({ request, response }) {
      const { pathname } = new URL(request.url);
      if (response.status === 401 && pathname.startsWith(ADMIN_PATH_PREFIX) && pathname !== LOGIN_PATH) {
        window.dispatchEvent(new Event(SESSION_EXPIRED_EVENT));
      }
      return response;
    },
  });
  return api;
}
